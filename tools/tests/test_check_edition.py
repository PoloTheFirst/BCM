# SPDX-License-Identifier: GPL-3.0-or-later
import hashlib
import sys
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch as mock_patch

TOOLS = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(TOOLS))
sys.path.insert(0, str(TOOLS / "docs"))
from check_edition import EDITIONS, check_publication, check_release, publication_commit, select  # noqa: E402  # Import after adding the local tools directory.
from release_title import check_event, check_payload  # noqa: E402  # Project tools are on the path.


def manifest(edition):
    project, branch, _, pattern, *_ = EDITIONS[edition]
    return (
        f"project:\n  id: {project}\n  expected_branch: {branch}\n"
        f'  release_tag_pattern: "{pattern}"\n  github: PoloTheFirst/BCM\n'
    )


class SelectEdition(unittest.TestCase):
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

    def test_tag_push_must_match_configured_version(self):
        tag = "v" + (TOOLS.parent / "gradle/android-version.txt").read_text().strip()
        env = {"GITHUB_EVENT_NAME": "push", "GITHUB_REF_TYPE": "tag"}
        with mock_patch.dict("os.environ", {**env, "GITHUB_REF_NAME": tag}):
            check_event()
        for wrong in (tag + "-plus", "v0.0.1-dev.1"):
            with (
                mock_patch.dict("os.environ", {**env, "GITHUB_REF_NAME": wrong}),
                self.assertRaises(ValueError),
            ):
                check_event()

    def test_plus_commit_must_belong_to_correct_edition_and_version(self):
        version = "3.0.0-dev.11"
        plan = select("plus", manifest("plus"), version)
        pin, tagged = "a" * 40, "b" * 40
        record = {**plan, "commit": pin}
        responses = [tagged, version, "tag", manifest("play"), version, "", manifest("plus")]
        with mock_patch("check_edition.output", side_effect=responses) as git:
            self.assertEqual(publication_commit(plan, record, plan["releaseTag"]), pin)
            self.assertEqual(git.call_args_list[5].args[0], ["merge-base", "--is-ancestor", pin, "HEAD"])
        for index, value in (
            (1, "3.0.0-dev.8"),
            (2, "commit"),
            (3, manifest("plus")),
            (4, "3.0.0"),
            (6, manifest("play")),
        ):
            wrong = responses.copy()
            wrong[index] = value
            with mock_patch("check_edition.output", side_effect=wrong), self.assertRaises(ValueError):
                publication_commit(plan, record, None)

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
