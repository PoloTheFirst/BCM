# SPDX-License-Identifier: GPL-3.0-or-later
"""Read-only edition check. A preview never selects a GitHub stable release."""

import argparse
import hashlib
import json
import re
import subprocess
import sys
from pathlib import Path

from android_version import resolve_version, separate_plus_source
from git_runner import output

ROOT = Path(__file__).resolve().parents[1]
FIRST_SHARED_PREVIEW = resolve_version("3.0.0-dev.11")[1]
# id, branch, flavor, tag pattern, published asset prefix
EDITIONS = {
    "plus": ("bookcovermatcher", "main", "github", "v*[0-9]", "BCM-Plus"),
    "play": ("bookcovermatcher-play", "google_play", "play", "v*[0-9]", "BCM"),
}


def select(
    edition: str, manifest: str, version: str, tag: str | None = None, *, manifest_version: str | None = None
) -> dict:
    """Read the four scalar fields from this repository's reviewed manifest layout."""
    project, branch, flavor, pattern, prefix = EDITIONS[edition]
    # A current checkout may be verifying an older archive receipt. Validate the
    # manifest at its own version and the receipt against its original tagging scheme.
    if edition == "plus" and separate_plus_source(manifest_version or version):
        pattern = "v*-plus"
    matches = re.findall(r"^project:\n((?:  [^\n]+\n)+)", manifest, re.M)
    if len(matches) != 1:
        raise ValueError("Expected one project section")
    for key, expected in {
        "id": project,
        "github": "PoloTheFirst/BCM",
        "expected_branch": branch,
        "release_tag_pattern": pattern,
    }.items():
        values = re.findall(rf"^  {key}: (.+)$", matches[0], re.M)
        if values not in ([expected], [json.dumps(expected)]):
            raise ValueError(f"Review {key} for {edition}")
    name, code = resolve_version(version)
    if name != version:
        raise ValueError("Use the configured Android version name without a tag prefix")
    source_tag = f"v{name}-plus" if edition == "plus" and separate_plus_source(name) else f"v{name}"
    if tag is not None and tag != source_tag:
        raise ValueError(f"Expected the edition source tag {source_tag}")
    return {
        "project": project,
        "branch": branch,
        "flavor": flavor,
        "version": name,
        "versionCode": code,
        "channel": "development" if "-dev." in name else "stable",
        "sourceTag": source_tag,
        "releaseTag": f"v{name}",
        "asset": f"{prefix}-v{name}.apk",
    }


def check_publication(plan: dict, publication: dict, commit: str, apk: Path | None) -> None:
    for key in ("sourceTag", "releaseTag", "asset", "versionCode", "channel"):
        if publication.get(key) != plan[key]:
            raise ValueError(f"Wrong edition or version in {key}")
    if publication["commit"] != commit or not re.fullmatch("[0-9a-f]{40}", commit):
        raise ValueError("Source tag targets a different commit")
    if not re.fullmatch("[0-9a-f]{64}", publication["sha256"]):
        raise ValueError("Missing expected APK digest")
    if apk is not None:
        if not apk.is_file() or apk.is_symlink() or apk.name != plan["asset"]:
            raise ValueError("Use the matching published APK filename")
        with apk.open("rb") as stream:
            if hashlib.file_digest(stream, "sha256").hexdigest() != publication["sha256"]:
                raise ValueError("APK digest mismatch")


def shared_preview(plan: dict) -> bool:
    return plan["channel"] == "development" and plan["versionCode"] >= FIRST_SHARED_PREVIEW


def check_preview_assets(tag: str, assets: list[dict]) -> None:
    """Verify both uploads. Each edition receipt independently pins its own digest."""
    expected = {f"{prefix}-{tag}.apk" for *_, prefix in EDITIONS.values()}
    digests = set()
    for asset in assets:
        name = asset.get("name")
        if not isinstance(name, str) or not name:
            raise ValueError("Missing release asset name")
        if not name.lower().endswith(".apk"):
            continue
        digest = asset.get("digest")
        size = asset.get("size")
        if (
            name not in expected
            or asset.get("state") != "uploaded"
            or type(size) is not int
            or size <= 0
            or not isinstance(digest, str)
            or not re.fullmatch(r"sha256:[a-f0-9]{64}", digest)
            or digest in digests
        ):
            raise ValueError("Expected two distinct, complete BCM and BCM Plus APK uploads")
        expected.remove(name)
        digests.add(digest)
    if expected:
        raise ValueError(f"Missing preview APK: {', '.join(sorted(expected))}")


def check_release(plan: dict, publication: dict, receipt: dict) -> None:
    """Check a saved GitHub API response for the shared preview, never a stable Latest."""
    url = f"https://github.com/PoloTheFirst/BCM/releases/tag/{plan['releaseTag']}"
    if (
        not isinstance(receipt, dict)
        or plan["channel"] != "development"
        or receipt.get("tag_name") != plan["releaseTag"]
        or receipt.get("name") != plan["releaseTag"]
        or receipt.get("html_url") != url
        or receipt.get("draft") is not False
        or receipt.get("prerelease") is not True
        or not receipt.get("published_at")
    ):
        raise ValueError("Expected the published BCM preview")
    assets = receipt.get("assets")
    if not isinstance(assets, list) or not all(isinstance(a, dict) for a in assets):
        raise ValueError("Missing GitHub release assets")
    if shared_preview(plan):
        notes = output(["cat-file", "blob", f"refs/tags/{plan['releaseTag']}:CHANGELOG.md"], cwd=ROOT)
        body = receipt.get("body")
        if not isinstance(body, str) or body.encode("utf-8") != notes:
            raise ValueError("GitHub release notes differ from the tagged CHANGELOG.md")
        check_preview_assets(plan["releaseTag"], assets)
    matches = [a for a in assets if a.get("name") == plan["asset"]]
    if (
        len(matches) != 1
        or matches[0].get("state") != "uploaded"
        or matches[0].get("digest") != f"sha256:{publication['sha256']}"
    ):
        raise ValueError("Expected one uploaded edition APK with the recorded digest")


def publication_commit(plan: dict, record: dict, requested: str | None) -> str:
    """The shared tag pins Play. Pin the separate Plus build by its exact main commit."""
    legacy = (
        plan["flavor"] == "github"
        and plan["version"] == "3.0.0-dev.9"
        and record.get("sourceTag") == "v3.0.0-dev.9-plus"
    )
    if legacy:
        # Last published dual-tag receipt. Older pairs use the immutable rebuild index.
        plan["sourceTag"] = record["sourceTag"]
    if requested is not None and requested != plan["sourceTag"]:
        raise ValueError("Unexpected source tag for recorded release")
    ref = "refs/tags/" + (plan["sourceTag"] if legacy else plan["releaseTag"])
    tagged = output(["rev-parse", "--verify", ref + "^{commit}"], cwd=ROOT, text=True).strip()
    version_file = ":gradle/android-version.txt"
    if output(["show", tagged + version_file], cwd=ROOT, text=True).strip() != plan["version"]:
        raise ValueError("Shared tag version disagrees with the recorded APK")
    if legacy or (plan["version"] == "3.0.0-dev.9" and plan["flavor"] == "play"):
        return tagged
    if output(["cat-file", "-t", ref], cwd=ROOT, text=True).strip() != "tag":
        raise ValueError("Expected an annotated shared release tag")
    play_manifest = output(["show", tagged + ":atelier.yaml"], cwd=ROOT, text=True)
    select("play", play_manifest, plan["version"], plan["releaseTag"])
    pin = record.get("commit")
    if shared_preview(plan):
        notes = output(["cat-file", "blob", tagged + ":CHANGELOG.md"], cwd=ROOT)
        pins = re.findall(
            rb"\[BCM Plus source\]\(https://github\.com/PoloTheFirst/BCM/tree/([a-f0-9]{40})\)", notes
        )
        if len(pins) != 1 or notes.count(b"[BCM Plus source](") != 1:
            raise ValueError("Expected one exact BCM Plus source link in the tagged CHANGELOG.md")
        pin = pins[0].decode("ascii")
        if separate_plus_source(plan["version"]):
            plus_ref = ref + "-plus"
            if output(["cat-file", "-t", plus_ref], cwd=ROOT, text=True).strip() != "tag":
                raise ValueError("Expected an annotated Plus source tag")
            plus = output(["rev-parse", "--verify", plus_ref + "^{commit}"], cwd=ROOT, text=True).strip()
            if plus != pin:
                raise ValueError("Plus source tag disagrees with the tagged source link")
        if plan["flavor"] == "github" and record.get("commit") != pin:
            raise ValueError("BCM Plus receipt disagrees with the tagged source link")
        if output(["cat-file", "-t", pin], cwd=ROOT, text=True).strip() != "commit":
            raise ValueError("BCM Plus source must link directly to a commit")
    elif plan["flavor"] == "play":
        return tagged
    if not isinstance(pin, str) or not re.fullmatch("[0-9a-f]{40}", pin):
        raise ValueError("Expected the full Plus build commit")
    if output(["show", pin + version_file], cwd=ROOT, text=True).strip() != plan["version"]:
        raise ValueError("Plus commit version disagrees with the shared tag")
    if plan["flavor"] == "github":
        output(["merge-base", "--is-ancestor", pin, "HEAD"], cwd=ROOT, text=True)
    manifest = output(["show", pin + ":atelier.yaml"], cwd=ROOT, text=True)
    select("plus", manifest, plan["version"])
    return pin if plan["flavor"] == "github" else tagged


def require_current(current: str, plan: dict, commit: str) -> None:
    """An archived receipt may be authentic and still describe a different checkout."""
    if current != plan["version"]:
        raise ValueError("Receipt version differs from the current Android version")
    head = output(["rev-parse", "--verify", "HEAD^{commit}"], cwd=ROOT, text=True).strip()
    if commit != head:
        raise ValueError("Checkout differs from the pinned edition source")
    output(["diff", "--quiet", "HEAD", "--"], cwd=ROOT)


def check(args: argparse.Namespace) -> dict:
    manifest = (ROOT / "atelier.yaml").read_text(encoding="utf-8")
    current = (ROOT / "gradle/android-version.txt").read_text(encoding="utf-8").strip()
    verify_current = getattr(args, "current", False)
    if verify_current and not (args.published and args.apk and args.release_json and args.receipt):
        raise ValueError("--current requires --published, --receipt, --apk and --release-json")
    if not args.published:
        if args.apk or args.release_json or args.receipt:
            raise ValueError("Use --published to check an edition receipt, APK or GitHub release")
        return {**select(args.edition, manifest, current, args.source_tag), "evidence": "source-only"}
    receipt = args.receipt or ROOT / "tools/edition-release.json"
    if not receipt.is_file() or receipt.is_symlink():
        raise ValueError("Use a regular edition receipt file")
    record = json.loads(receipt.read_text(encoding="utf-8"))
    if not isinstance(record, dict) or not isinstance(record.get("version"), str):
        raise ValueError("Expected an edition receipt with a version")
    plan = select(args.edition, manifest, record["version"], manifest_version=current)
    commit = publication_commit(plan, record, args.source_tag)
    check_publication(plan, record, commit, args.apk)
    result = {**plan, "commit": commit, "evidence": "apk-verified" if args.apk else "tag-and-record"}
    if args.release_json:
        check_release(plan, record, json.loads(args.release_json.read_text(encoding="utf-8")))
        result["releaseEvidence"] = "saved-preview"
    if verify_current:
        require_current(current, plan, commit)
        result["checkout"] = "exact-edition-source"
    return result


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--edition", choices=EDITIONS, required=True)
    parser.add_argument("--source-tag", help="Require the recorded edition source tag")
    parser.add_argument("--published", action="store_true", help="Check the recorded development release")
    parser.add_argument(
        "--receipt",
        type=Path,
        help="With --published, use an archived receipt instead of tools/edition-release.json",
    )
    parser.add_argument(
        "--apk", type=Path, help="Also check a local signed download against its pinned SHA-256"
    )
    parser.add_argument(
        "--release-json", type=Path, help="Compare a saved GitHub Releases API response with --published"
    )
    parser.add_argument(
        "--current", action="store_true", help="Require the exact shipped checkout, receipt, release and APK"
    )
    args = parser.parse_args()
    try:
        print(json.dumps(check(args), sort_keys=True))
    except (OSError, KeyError, TypeError, ValueError, subprocess.CalledProcessError) as exc:
        print(f"Cannot confirm edition: {exc}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
