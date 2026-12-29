# SPDX-License-Identifier: GPL-3.0-or-later
"""Synthetic regressions for preview evidence. No credentials or Android SDK needed."""

import sys
import tempfile
import unittest
from pathlib import Path
from zipfile import ZipFile

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from preview_auth import NOTICES, REQUIRED, REVIEWED, check_reports, notices, verify_package


class PreviewChecks(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name)
        self.assets = self.root / "app" / "src" / "main" / "assets" / "licenses"
        self.assets.mkdir(parents=True)
        self.apk = self.root / "sample.apk"

    def test_dependency_changes_require_new_review(self):
        paths = [self.root / name for name in REVIEWED]
        for path in paths:
            path.write_bytes(b"wrong archive")
        with self.assertRaisesRegex(ValueError, "Unreviewed"):
            notices(paths)
        for changed in (paths[1:], [*paths, paths[0]], [*paths, self.root / "extra.aar"]):
            with self.assertRaisesRegex(ValueError, "Unexpected"):
                notices(changed)

    def test_incomplete_or_skipped_reports_cannot_pass(self):
        for suite, methods in REQUIRED.items():
            name = f"com.bookcovermatcher.{suite}"
            cases = "".join(f'<testcase classname="{name}" name="{method}"/>' for method in methods)
            xml = f'<testsuite name="{name}" errors="0" failures="0" skipped="0">{cases}</testsuite>'
            (self.root / f"TEST-{name}.xml").write_text(xml)
        check_reports(self.root)
        report = self.root / "TEST-com.bookcovermatcher.data.auth.OneDriveWriteConsentTest.xml"
        original = report.read_text()
        for changed in (
            original.replace('skipped="0"', 'skipped="1"'),
            original.replace("/>", "><skipped/></testcase>", 1),
            original.replace("/>", "><failure/></testcase>", 1),
            original.replace("signOutBefore", "unrelated"),
        ):
            report.write_text(changed)
            with self.assertRaisesRegex(ValueError, "Incomplete"):
                check_reports(self.root)
        report.unlink()
        with self.assertRaises(FileNotFoundError):
            check_reports(self.root)

    def package(self, mismatch: str | None = None):
        canonical = {
            "PRIVACY_POLICY.md": b"drive.file Files.ReadWrite User.Read AppAuth",
            "TERMS_AND_CONDITIONS.md": b"Terms",
            "THIRD_PARTY_NOTICES.md": b"Notices",
            "LICENSE": b"Licence",
        }
        with ZipFile(self.apk, "w") as apk:
            for name, content in canonical.items():
                (self.root / name).write_bytes(content)
                dest = "GPL-3.0.txt" if name == "LICENSE" else name
                (self.assets / dest).write_bytes(content)
                apk.writestr("assets/licenses/" + dest, b"stale" if name == mismatch else content)
            (self.assets / NOTICES).write_bytes(b"Current")
            apk.writestr("assets/licenses/" + NOTICES, b"Current")

    def test_stale_documents_or_notice_text_fail_closed(self):
        self.package()
        verify_package(self.root, self.apk, b"Current")
        with self.assertRaisesRegex(ValueError, "APK document"):
            verify_package(self.root, self.apk, b"Modified")
        (self.assets / "GPL-3.0.txt").write_bytes(b"changed after build")
        with self.assertRaisesRegex(ValueError, "GPL"):
            verify_package(self.root, self.apk, b"Current")
        self.package("PRIVACY_POLICY.md")
        with self.assertRaisesRegex(ValueError, "PRIVACY_POLICY"):
            verify_package(self.root, self.apk, b"Current")
