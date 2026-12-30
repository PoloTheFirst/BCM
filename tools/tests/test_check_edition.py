# SPDX-License-Identifier: GPL-3.0-or-later
import hashlib
import json
import sys
import tempfile
import unittest
from argparse import Namespace
from pathlib import Path
from unittest.mock import patch as mock_patch

TOOLS = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(TOOLS))
sys.path.insert(0, str(TOOLS / "docs"))
from check_edition import (  # noqa: E402  # Import after adding the local tools directory.
    EDITIONS,
    check,
    check_publication,
    check_release,
    publication_commit,
    require_current,
    select,
)
from release_title import check_event, check_payload  # noqa: E402  # Project tools are on the path.


def manifest(edition, *, split=False):
    project, branch, _, pattern, *_ = EDITIONS[edition]
    if split and edition == "plus":
        pattern = "v*-plus"
    return (
        f"project:\n  id: {project}\n  expected_branch: {branch}\n"
        f'  release_tag_pattern: "{pattern}"\n  github: PoloTheFirst/BCM\n'
    )


def preview_notes(pin):
    return f"Verified · [BCM Plus source](https://github.com/PoloTheFirst/BCM/tree/{pin})\n".encode()


class SelectEdition(unittest.TestCase):
    def test_current_requires_both_the_version_and_exact_edition_commit(self):
        for edition in EDITIONS:
            plan = select(edition, manifest(edition), "3.0.0-dev.13")
            with self.assertRaisesRegex(ValueError, "version differs"):
                require_current("3.0.0-dev.12", plan, "a" * 40)
            with mock_patch("check_edition.output", return_value="b" * 40):
                with self.assertRaisesRegex(ValueError, "pinned edition"):
                    require_current(plan["version"], plan, "a" * 40)
                require_current(plan["version"], plan, "b" * 40)

    def test_current_cannot_fall_back_to_a_source_or_previous_receipt_check(self):
        with self.assertRaisesRegex(ValueError, "--current requires"):
            check(Namespace(current=True, published=True, apk=None, receipt=None, release_json=None))

    def test_tracks_are_distinct(self):
        for edition, tag, asset in (
            ("play", "v3.0.0-dev.11", "BCM-v3.0.0-dev.11.apk"),
            ("plus", "v3.0.0-dev.11", "BCM-Plus-v3.0.0-dev.11.apk"),
        ):
            result = select(edition, manifest(edition), "3.0.0-dev.11", tag)
            self.assertEqual(result["asset"], asset)
            self.assertEqual(result["versionCode"], 2999911)
            self.assertEqual(result["channel"], "development")
            self.assertEqual(result["releaseTag"], "v3.0.0-dev.11")

    def test_rejects_swapped_tags_and_stable_latest(self):
        for edition in ("play", "plus"):
            wrong = "v3.0.0-dev.11-plus"
            for tag in (wrong, "v2.7.0", "v3.0.0-dev.9", "v3.0.0-dev.11-extra"):
                with self.assertRaises(ValueError):
                    select(edition, manifest(edition), "3.0.0-dev.11", tag)

    def test_release_names_and_prerelease_status(self):
        for tag, preview in (("v2.7.0", False), ("v3.0.0-dev.11", True)):
            row = {"tag_name": tag, "name": tag, "prerelease": preview}
            check_payload({"release": row})
            for name in (tag + "-plus", tag + " ", "BCM " + tag, tag + "\n", None):
                with self.subTest(name=name), self.assertRaises(ValueError):
                    check_payload({**row, "name": name})
            with self.assertRaises(ValueError):
                check_payload({**row, "prerelease": not preview})
        for tag in ("v3.0.0-dev.11-plus", "3.0.0-dev.11", "v3.0.0-dev.01", "v3.0.0-dev.0"):
            with self.subTest(tag=tag), self.assertRaises(ValueError):
                check_payload({"tag_name": tag, "name": tag, "prerelease": True})

    def test_tag_push_must_match_configured_edition_and_version(self):
        env = {"GITHUB_EVENT_NAME": "push", "GITHUB_REF_TYPE": "tag"}
        for version in ("3.0.0-dev.13", "3.0.0-dev.14"):
            for edition in ("play", "plus"):
                split = version == "3.0.0-dev.14"
                tag = f"v{version}"
                expected, swapped = (
                    (tag + "-plus", tag) if edition == "plus" and split else (tag, tag + "-plus")
                )
                for pushed in (expected, swapped, "v0.0.1-dev.1"):
                    with (
                        self.subTest(version=version, edition=edition, pushed=pushed),
                        mock_patch.dict("os.environ", {**env, "GITHUB_REF_NAME": pushed}),
                        mock_patch.object(
                            Path, "read_text", side_effect=[manifest(edition, split=split), version]
                        ),
                    ):
                        if pushed == expected:
                            check_event()
                        else:
                            with self.assertRaises(ValueError):
                                check_event()

    def test_source_tags_are_distinct_but_release_and_android_identity_are_shared(self):
        version = "3.0.0-dev.14"
        tag = f"v{version}"
        for edition in ("play", "plus"):
            source = tag + "-plus" if edition == "plus" else tag
            plan = select(edition, manifest(edition, split=True), version, source)
            self.assertEqual(plan["releaseTag"], tag)
            self.assertEqual(plan["sourceTag"], source)
            self.assertEqual(plan["versionCode"], 2999914)
            self.assertEqual(plan["asset"], f"{EDITIONS[edition][-1]}-{tag}.apk")
        check_payload({"tag_name": tag, "name": tag, "prerelease": True})
        with self.assertRaises(ValueError):
            check_payload({"tag_name": tag + "-plus", "name": tag + "-plus", "prerelease": True})
        with self.assertRaises(ValueError):
            select("plus", manifest("plus"), version)
        with self.assertRaises(ValueError):
            select("plus", manifest("plus", split=True), version, tag)

    def test_both_editions_require_two_annotated_tags_and_exact_plus_pin(self):
        version = "3.0.0-dev.14"
        pin, play = "a" * 40, "b" * 40
        for edition in ("play", "plus"):
            plan = select(edition, manifest(edition, split=True), version)
            record = {**plan, "commit": pin if edition == "plus" else play}
            responses = [
                play,
                version,
                "tag",
                manifest("play"),
                preview_notes(pin),
                "tag",
                pin,
                "commit",
                version,
            ]
            if edition == "plus":
                responses.append("")
            responses.append(manifest("plus", split=True))
            with mock_patch("check_edition.output", side_effect=responses) as git:
                self.assertEqual(publication_commit(plan, record, plan["sourceTag"]), record["commit"])
                self.assertEqual(git.call_args_list[0].args[0][-1], "refs/tags/v3.0.0-dev.14^{commit}")
                self.assertEqual(git.call_args_list[5].args[0][-1], "refs/tags/v3.0.0-dev.14-plus")
                self.assertEqual(git.call_args_list[6].args[0][-1], "refs/tags/v3.0.0-dev.14-plus^{commit}")
            for index, value in ((2, "commit"), (5, "commit"), (6, play), (-1, manifest("plus"))):
                wrong = responses.copy()
                wrong[index] = value
                with mock_patch("check_edition.output", side_effect=wrong), self.assertRaises(ValueError):
                    publication_commit(plan, record, None)

    def test_plus_commit_must_belong_to_correct_edition_and_version(self):
        version = "3.0.0-dev.11"
        plan = select("plus", manifest("plus"), version)
        pin, tagged = "a" * 40, "b" * 40
        record = {**plan, "commit": pin}
        notes = preview_notes(pin)
        responses = [tagged, version, "tag", manifest("play"), notes, "commit", version, "", manifest("plus")]
        with mock_patch("check_edition.output", side_effect=responses) as git:
            self.assertEqual(publication_commit(plan, record, plan["releaseTag"]), pin)
            self.assertEqual(git.call_args_list[4].args[0], ["cat-file", "blob", tagged + ":CHANGELOG.md"])
            self.assertEqual(git.call_args_list[7].args[0], ["merge-base", "--is-ancestor", pin, "HEAD"])
        for index, value in (
            (1, "3.0.0-dev.8"),
            (2, "commit"),
            (3, manifest("plus")),
            (4, b""),
            (4, notes + notes),
            (4, notes + preview_notes(pin[:8])),
            (4, preview_notes("c" * 40)),
            (4, preview_notes(pin[:10])),
            (4, notes.replace(b"PoloTheFirst", b"Other")),
            (5, "tag"),
            (6, "3.0.0"),
            (8, manifest("play")),
        ):
            wrong = responses.copy()
            wrong[index] = value
            with mock_patch("check_edition.output", side_effect=wrong), self.assertRaises(ValueError):
                publication_commit(plan, record, None)

    def test_play_tag_verifies_the_source_link_into_the_separate_plus_history(self):
        version = "3.0.0-dev.12"
        plan = select("play", manifest("play"), version)
        pin, tagged = "a" * 40, "b" * 40
        responses = [tagged, version, "tag", manifest("play"), preview_notes(pin), "commit", version]
        with mock_patch("check_edition.output", side_effect=[*responses, manifest("plus")]) as git:
            self.assertEqual(publication_commit(plan, {"commit": tagged}, None), tagged)
            self.assertEqual(git.call_args_list[-1].args[0], ["show", pin + ":atelier.yaml"])
        with (
            mock_patch("check_edition.output", side_effect=[*responses, manifest("play")]),
            self.assertRaises(ValueError),
        ):
            publication_commit(plan, {"commit": tagged}, None)

    def test_legacy_plus_receipt_uses_its_historical_tag(self):
        version = "3.0.0-dev.9"
        plan = select("plus", manifest("plus"), version)
        tag = f"v{version}-plus"
        with mock_patch("check_edition.output", side_effect=["a" * 40, version]) as git:
            self.assertEqual(publication_commit(plan, {"sourceTag": tag}, tag), "a" * 40)
            self.assertEqual(git.call_args_list[0].args[0][-1], "refs/tags/" + tag + "^{commit}")
            self.assertEqual(plan["releaseTag"], f"v{version}")

    def test_external_receipt_is_only_used_for_publication_checks(self):
        with tempfile.TemporaryDirectory() as tmp, mock_patch("check_edition.ROOT", Path(tmp)):
            root = Path(tmp)
            (root / "atelier.yaml").write_text(manifest("plus", split=True))
            (root / "gradle").mkdir()
            (root / "gradle/android-version.txt").write_text("3.0.0-dev.14")
            receipt = root / "plus.json"
            args = Namespace(
                edition="plus", receipt=receipt, source_tag=None, published=False, apk=None, release_json=None
            )
            with self.assertRaisesRegex(ValueError, "--published"):
                check(args)
            args.published = True
            with self.assertRaises(ValueError):
                check(args)
            receipt.write_text("[]")
            with self.assertRaises(ValueError):
                check(args)
            version = "3.0.0-dev.12"
            plan = select("plus", manifest("plus"), version)
            pin = "a" * 40
            record = {**plan, "commit": pin, "sha256": "c" * 64}
            receipt.write_text(json.dumps(record))
            with mock_patch("check_edition.publication_commit", return_value=pin):
                self.assertEqual(check(args)["version"], version)
                receipt.write_text(json.dumps({**record, "asset": f"BCM-v{version}.apk"}))
                with self.assertRaises(ValueError):
                    check(args)

    def test_branch_and_selector_cannot_drift(self):
        for wrong in (
            manifest("play"),
            manifest("plus").replace("main", "google_play"),
            manifest("plus").replace("v*[0-9]", "v*-plus"),
            manifest("plus") + "  id: bookcovermatcher\n",
        ):
            with self.assertRaises(ValueError):
                select("plus", wrong, "3.0.0-dev.11")

    def test_release_uses_shared_preview_tag_and_exact_edition_digest(self):
        tag = "v3.0.0-dev.9"
        for edition in ("plus", "play"):
            with self.subTest(edition=edition):
                plan = select(edition, manifest(edition), tag[1:])
                self.assertEqual(tag, plan["releaseTag"])
                publication = {"sha256": "a" * 64}
                apk = {
                    "name": plan["asset"],
                    "state": "uploaded",
                    "digest": "sha256:" + publication["sha256"],
                }
                receipt = {
                    "tag_name": tag,
                    "name": tag,
                    "html_url": f"https://github.com/PoloTheFirst/BCM/releases/tag/{tag}",
                    "published_at": "2026-11-26T01:35:40Z",
                    "draft": False,
                    "prerelease": True,
                    "assets": [apk, {"name": "notes.txt"}],
                }
                check_release(plan, publication, receipt)
                for patch in (
                    {"tag_name": tag + "-plus"},
                    {"name": tag + "-plus"},
                    {"name": "BCM " + tag},
                    {"tag_name": "v2.7.0"},
                    {"tag_name": "v3.0.0-dev.11"},
                    {"html_url": "https://github.com/other/other/releases/tag/" + tag},
                    {"draft": True},
                    {"published_at": None},
                    {"prerelease": False},
                    {"assets": [apk, apk]},
                    {"assets": [{"name": "other.apk"}]},
                    {"assets": [{**apk, "digest": "sha256:" + "b" * 64}]},
                    {"assets": [{**apk, "state": "starter"}]},
                ):
                    with self.subTest(patch=patch), self.assertRaises(ValueError):
                        check_release(plan, publication, {**receipt, **patch})

    def test_shared_preview_requires_exact_tagged_notes_and_both_complete_uploads(self):
        tag = "v3.0.0-dev.14"
        notes = preview_notes("a" * 40)
        play = {"name": f"BCM-{tag}.apk", "digest": "sha256:" + "b" * 64, "state": "uploaded", "size": 10}
        plus = {**play, "name": f"BCM-Plus-{tag}.apk", "digest": "sha256:" + "c" * 64}
        release = {
            "tag_name": tag,
            "name": tag,
            "html_url": f"https://github.com/PoloTheFirst/BCM/releases/tag/{tag}",
            "published_at": "2026-12-26T12:00:00Z",
            "draft": False,
            "prerelease": True,
            "body": notes.decode(),
            "assets": [play, plus, {"name": "SHA256SUMS"}],
        }
        for edition, digest in (("play", "b"), ("plus", "c")):
            plan = select(edition, manifest(edition, split=True), tag[1:])
            record = {"sha256": digest * 64}
            with self.subTest(edition=edition), mock_patch("check_edition.output", return_value=notes) as git:
                check_release(plan, record, release)
                self.assertEqual(git.call_args.args[0], ["cat-file", "blob", f"refs/tags/{tag}:CHANGELOG.md"])
                for patch in (
                    {"body": release["body"].rstrip()},
                    {"body": release["body"].replace("\n", "\r\n")},
                    {"body": None},
                    {"assets": [play]},
                    {"assets": [plus]},
                    {"assets": [play, plus, plus]},
                    {"assets": [play, plus, {**plus, "name": "extra.apk"}]},
                    {"assets": [play, {**plus, "digest": play["digest"]}]},
                    {"assets": [play, {**plus, "digest": "invalid"}]},
                    {"assets": [play, {**plus, "state": "starter"}]},
                    {"assets": [{**play, "size": 0}, plus]},
                ):
                    with self.subTest(patch=patch), self.assertRaises(ValueError):
                        check_release(plan, record, {**release, **patch})

    def test_verifies_pinned_apk_and_commit(self):
        plan = select("play", manifest("play"), "3.0.0-dev.9")
        record = {**plan, "commit": "a" * 40, "sha256": hashlib.sha256(b"sample").hexdigest()}
        with tempfile.TemporaryDirectory() as tmp:
            apk = Path(tmp) / plan["asset"]
            apk.write_bytes(b"sample")
            check_publication(plan, record, record["commit"], apk)
            with self.assertRaises(ValueError):
                check_publication(plan, record, "b" * 40, apk)
            with self.assertRaises(ValueError):
                check_publication(plan, {**record, "channel": "stable"}, record["commit"], apk)
            apk.write_bytes(b"changed")
            with self.assertRaises(ValueError):
                check_publication(plan, record, record["commit"], apk)
