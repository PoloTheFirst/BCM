# SPDX-License-Identifier: GPL-3.0-or-later
"""Generate offline authentication notices and check the actual GitHub preview package."""

import argparse
import hashlib
import json
import re
import xml.etree.ElementTree as ET
from pathlib import Path
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
NOTICES = "AUTH_NOTICES.md"

# Resolved Android release artifacts, not the requested versions of transitive dependencies.
# A change needs an inspection of the publisher's new terms, notices and packaged bytes.
REVIEWED = {
    "appauth-0.11.1.aar": "d9ff43b14f7ee8e81bc802148190ad808beb5389953e6e6ffa53cd5575ea611e",
    "play-services-auth-22.0.0.aar": "0897c1ad398cae3f7a743a24d66373cc7440e63d11e7429ed9a17a77a61c96dc",
    "play-services-auth-api-phone-18.0.2.aar": "bfdf380e7400a9d950cba4dedc152b1bce614a87353009e851087428927cc240",
    "play-services-auth-base-18.0.10.aar": "d8bff2c98d239633fb550229e527779425bfb51ff04b96ac0f12d3acba0b1f42",
    "play-services-base-18.5.0.aar": "59a5c0c2da12311d75d965ce1f419498536b1a167fb28ff7dfc2dfd9cefa4157",
    "play-services-basement-18.9.0.aar": "c6ed7236b1b3ce0296b508a5c0a09108fd52d83559d35cad2639505cd04ab255",
    "play-services-fido-20.0.1.aar": "b3526f0caedaa96c526cc4c9ba94b229dad5afe31f32f46f6cd668a03624fd42",
    "play-services-tasks-18.2.0.aar": "7f2aaa8f502068eaf54356ca92aec04271d6e7c416c52c45c0d23440fcbd1654",
}
APACHE_2 = "cfc7749b96f63bd31c3c42b5c471bf756814053e847c10f3eb003417bc523d30"

REQUIRED = {
    "PolicyPackagingTest": {"packagedPoliciesMatchCanonicalSourcesAndRenderAsDocuments"},
    "LicensingPolicyTest": {
        "genuineGplText",
        "readerListsPackagedNotices",
    },
    "data.auth.OneDriveWriteConsentTest": {
        "signOutBeforeOrDuringIdentityLookupInvalidatesExchange",
        "sameLabelOrUnavailableIdentityCannotAuthorize",
        "missingWriteOrIdentityScopeRejectedBeforeProfileLookup",
    },
    "core.remote.OneDriveUpdateSessionTest": {
        "anExpiredSignInIsReportedAsSuch",
        "aCancelledDownloadKeepsTheOldCopy",
    },
    "core.remote.OneDriveIntegrationInvariantsTest": {
        "theTokenIsRedactedWhereverItCouldBePrinted",
        "anUntrustedUrlIsRefusedBeforeAnyTokenIsAttached",
    },
    "data.CloudRecordSyncTest": {
        "rejectChangedBindingRevocationProviderErrorsAndMismatchedReceipts",
        "simultaneousSubmissionsForTheSameItemAreNotQueuedOrRepeated",
    },
}


def notices(artifacts: list[Path]) -> bytes:
    """Retain distinct third-party licence texts even when two versions use the same label."""
    if sorted(p.name for p in artifacts) != sorted(REVIEWED):
        raise ValueError(
            f"Review authentication dependencies. Unexpected release graph {sorted(p.name for p in artifacts)}"
        )
    texts: dict[bytes, set[str]] = {}
    for path in sorted(artifacts):
        if hashlib.sha256(path.read_bytes()).hexdigest() != REVIEWED[path.name]:
            raise ValueError(f"Unreviewed authentication library {path.name}")
        if path.name.startswith("appauth-"):
            continue
        with ZipFile(path) as archive:
            index = json.loads(archive.read("third_party_licenses.json"))
            contents = archive.read("third_party_licenses.txt")
        for name, span in index.items():
            start, length = span["start"], span["length"]
            if start < 0 or length <= 0 or start + length > len(contents):
                raise ValueError(f"Invalid notice in {path.name}")
            texts.setdefault(contents[start : start + length], set()).add(name)
    # This is the full Apache 2.0 text already supplied by the SDK. Also display it for AppAuth.
    apache = next((text for text in texts if hashlib.sha256(text).hexdigest() == APACHE_2), None)
    if not apache:
        raise ValueError("Full Apache License 2.0 text is missing")
    texts[apache].add("AppAuth for Android 0.11.1 (OpenID Foundation)")
    result = bytearray(
        b"# Sign-in libraries\n\nAppAuth for Android and open-source notices from Google Play services.\n"
    )
    for text, names in sorted(texts.items(), key=lambda pair: (pair[0] != apache, sorted(pair[1]))):
        result.extend(("\n## " + ", ".join(sorted(names)) + "\n\n").encode())
        result.extend(text)
        result.extend(b"\n")
    result.decode("utf-8")
    return bytes(result)


def check_reports(directory: Path) -> None:
    for suite, required in REQUIRED.items():
        qualified = "com.bookcovermatcher." + suite
        report = directory / f"TEST-{qualified}.xml"
        # Only locally generated JUnit XML is accepted. No DTD or custom entities are needed.
        data = report.read_bytes()
        if len(data) > 8 * 1024 * 1024 or b"<!DOCTYPE" in data.upper() or b"\x00" in data:
            raise ValueError("Unexpected test report format")
        parser = ET.XMLParser()  # noqa: S314  # Local bounded JUnit report with DTDs rejected above.
        parser.feed(data)
        root = parser.close()
        tests = root.findall("testcase")
        passed = {case.get("name") for case in tests if case.get("classname") == qualified}
        if (
            root.get("name") != qualified
            or any(root.get(key) != "0" for key in ("errors", "failures", "skipped"))
            or any(case.find(tag) is not None for case in tests for tag in ("failure", "error", "skipped"))
            or not required.issubset(passed)
        ):
            raise ValueError(f"Incomplete or failing preview evidence for {suite}")


def verify_package(root: Path, apk: Path, generated: bytes) -> None:
    documents = {
        name: (root / name).read_bytes()
        for name in ("PRIVACY_POLICY.md", "TERMS_AND_CONDITIONS.md", "THIRD_PARTY_NOTICES.md")
    }
    documents["GPL-3.0.txt"] = (root / "LICENSE").read_bytes()
    documents[NOTICES] = generated
    privacy = documents["PRIVACY_POLICY.md"].split(b"## Published dev.9 policy", 1)[0]
    if any(term not in privacy for term in (b"drive.file", b"Files.ReadWrite", b"User.Read", b"AppAuth")):
        raise ValueError("Missing current Google or Microsoft disclosure")
    with ZipFile(apk) as archive:
        for name, data in documents.items():
            entry = "assets/licenses/" + name
            if (
                not data
                or archive.namelist().count(entry) != 1
                or archive.read(entry) != data
                or (root / "app/src/main" / entry).read_bytes() != data
            ):
                raise ValueError(f"Missing, duplicate or stale APK document {name}")


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("mode", choices=("generate", "verify"))
    parser.add_argument("target", type=Path)
    parser.add_argument("artifacts", nargs="+", type=Path)
    parser.add_argument("--reports", type=Path)
    args = parser.parse_args()
    content = notices(args.artifacts)
    if args.mode == "generate":
        args.target.parent.mkdir(parents=True, exist_ok=True)
        args.target.write_bytes(content)
        return
    version = (ROOT / "gradle/android-version.txt").read_text().strip()
    if not re.fullmatch(r"\d+\.\d+\.\d+-dev\.[1-9]\d?", version) or not args.reports:
        raise ValueError("Only Android development previews with test reports are supported")
    check_reports(args.reports)
    verify_package(ROOT, args.target, content)
    print(f"Checked {len(REQUIRED)} suites and packaged policies and notices for {args.target.name}.")


if __name__ == "__main__":
    main()
