# SPDX-License-Identifier: GPL-3.0-or-later
import hashlib
import sys
import tempfile
import unittest
from pathlib import Path

TOOLS = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(TOOLS))
from check_edition import EDITIONS, check_publication, check_release, select  # noqa: E402  # Import after adding the local tools directory.


def manifest(edition):
    project, branch, _, pattern, *_ = EDITIONS[edition]
    return (
        f"project:\n  id: {project}\n  expected_branch: {branch}\n"
        f'  release_tag_pattern: "{pattern}"\n  github: PoloTheFirst/BookCoverMatcher\n'
    )


class SelectEdition(unittest.TestCase):
    def test_tracks_are_distinct(self):
        for edition, tag, asset in (
            ("play", "v3.0.0-dev.10", "BCM-v3.0.0-dev.10.apk"),
            ("plus", "v3.0.0-dev.10-plus", "BCM-Plus-v3.0.0-dev.10.apk"),
        ):
            result = select(edition, manifest(edition), "3.0.0-dev.10", tag)
            self.assertEqual(result["asset"], asset)
            self.assertEqual(result["versionCode"], 2999910)
            self.assertEqual(result["channel"], "development")
            self.assertEqual(result["releaseTag"], "v3.0.0-dev.10")

    def test_rejects_swapped_tags_and_stable_latest(self):
        for edition, wrong in (("play", "v3.0.0-dev.10-plus"), ("plus", "v3.0.0-dev.10")):
            for tag in (wrong, "v2.7.0", "v3.0.0-dev.9", "v3.0.0-dev.10-extra"):
                with self.assertRaises(ValueError):
                    select(edition, manifest(edition), "3.0.0-dev.10", tag)

    def test_branch_and_selector_cannot_drift(self):
        for wrong in (
            manifest("play"),
            manifest("plus").replace("main", "google_play"),
            manifest("plus").replace("v*-plus", "v*"),
            manifest("plus") + "  id: bookcovermatcher\n",
        ):
            with self.assertRaises(ValueError):
                select("plus", wrong, "3.0.0-dev.10")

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
                    "html_url": f"https://github.com/PoloTheFirst/BookCoverMatcher/releases/tag/{tag}",
                    "published_at": "2026-11-26T01:35:40Z",
                    "draft": False,
                    "prerelease": True,
                    "assets": [apk, {"name": "notes.txt"}],
                }
                check_release(plan, publication, receipt)
                for patch in (
                    {"tag_name": tag + "-plus"},
                    {"tag_name": "v2.7.0"},
                    {"tag_name": "v3.0.0-dev.10"},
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
