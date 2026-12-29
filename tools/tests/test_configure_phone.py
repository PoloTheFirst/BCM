# SPDX-License-Identifier: GPL-3.0-or-later
"""Synthetic SDK/phone responses only. No device or real SDK tools are invoked."""

import contextlib
import io
import sys
import tempfile
import unittest
import zipfile
from pathlib import Path
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import configure_phone as setup


class PhoneTest(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.apk = Path(temp.name) / "candidate.apk"
        with zipfile.ZipFile(self.apk, "w") as archive:
            archive.writestr("classes.dex", b"drive.file")
        version = Path(temp.name) / "android-version.txt"
        version.write_text("3.0.0-dev.11", encoding="utf-8")
        self.label = "BCM Plus"
        self.package = setup.PACKAGE
        self.code = 2999911
        self.old_code = 2999910
        self.old_cert = "a" * 64
        self.old = b"previous"
        self.devices = "emulator-5554 device\nSIMULATED device\nREDACT device\nLOCKED unauthorized"
        self.props = {
            "ro.build.version.sdk": "37",
            "ro.product.cpu.abilist": "arm64-v8a",
            "ro.hardware": "phone",
        }
        self.bad_readback = False
        self.commands = []
        self.mutations = []
        self.enterContext(patch.object(setup, "VERSION_FILE", version))
        self.enterContext(patch.object(setup, "run", side_effect=self.fake_sdk))
        self.enterContext(
            patch.object(setup.subprocess, "run", side_effect=AssertionError("real command attempted"))
        )

    def fake_sdk(self, tool, *args):
        if tool in ("aapt", "apksigner"):
            old = Path(args[-1]).read_bytes() == b"previous"
            if tool == "apksigner":
                return "Signer #1 certificate SHA-256 digest: " + (self.old_cert if old else "a" * 64)
            return (
                f"package: name='{self.package}' versionCode='{self.old_code if old else self.code}' "
                f"versionName='3.0.0-dev.11'\nsdkVersion:'26'\napplication-label:'{self.label}'\nnative-code: 'arm64-v8a'"
            )
        self.assertEqual("adb", tool)
        self.commands.append(args)
        if args == ("devices", "-l"):
            return self.devices
        self.assertEqual("-s", args[0])
        self.assertIn(args[1], ("SIMULATED", "REDACT", "OTHER"))
        command = args[2:]
        if command[:2] == ("shell", "getprop"):
            return "1" if args[1] == "SIMULATED" else self.props.get(command[2], "")
        self.assertEqual("REDACT", args[1])
        if command == ("shell", "pm", "list", "packages", "-u", setup.PACKAGE):
            return "package:" + setup.PACKAGE if self.old else ""
        if command == ("shell", "pm", "path", setup.PACKAGE):
            return "package:/data/app/example/base.apk\npackage:/data/app/example/split.apk"
        if command[0] == "pull":
            Path(command[2]).write_bytes(self.old)
            return ""
        self.mutations.append(command)
        if command[:2] == ("install", "-r") and len(command) == 3:
            self.old = b"wrong" if self.bad_readback else Path(command[2]).read_bytes()
            return "Success"
        if command == ("shell", "pm", "grant", setup.PACKAGE, "android.permission.CAMERA"):
            return ""
        if command == ("shell", "am", "start", "-W", "-n", setup.PACKAGE + "/.MainActivity"):
            return "Status: ok"
        if command == ("shell", "pidof", setup.PACKAGE):
            return "123"
        self.fail("Unexpected command")

    def invoke(self, *flags, expected=0, edition="plus", digest=None):
        output = io.StringIO()
        argv = [
            "--apk",
            str(self.apk),
            "--edition",
            edition,
            "--sha256",
            digest or setup.digest(self.apk),
            *flags,
        ]
        with contextlib.redirect_stdout(output), contextlib.redirect_stderr(output):
            result = setup.main(argv)
        self.assertEqual(expected, result, output.getvalue())
        self.assertNotIn("REDACT", output.getvalue())
        self.assertNotIn(self.old_cert, output.getvalue())
        return output.getvalue()

    def test_dry_run_checks_signer_never_writes_or_launches(self):
        self.assertIn("Dry run", self.invoke())
        self.assertTrue(any(args[2:3] == ("pull",) for args in self.commands))
        self.invoke("--grant-camera", expected=1)
        self.assertEqual([], self.mutations)

    def test_one_authorized_physical_phone_required(self):
        self.devices += "\nOTHER device"
        self.invoke("--apply", expected=1)
        self.invoke("--serial", "REDACT")
        self.devices = "SIMULATED device\nemulator-5554 device\nLOCKED unauthorized"
        self.invoke("--apply", expected=1)
        self.assertEqual([], self.mutations)

    def test_bad_apk_or_backup_rejected_before_device_discovery(self):
        self.invoke("--apply", expected=1, digest="0" * 64)
        self.invoke("--apply", expected=1, edition="play")
        self.package = "another.package"
        self.invoke("--apply", expected=1)
        self.package = setup.PACKAGE
        self.code -= 1
        self.invoke("--apply", expected=1)
        self.code += 1
        with zipfile.ZipFile(self.apk, "a") as archive:
            archive.writestr("classes12.dex", b"https://www.googleapis.com/auth/drive.readonly")
        self.invoke("--apply", expected=1)
        self.assertEqual([], self.commands)

    def test_incompatible_phones_signers_and_downgrades_are_blocked(self):
        for field, value in (("ro.build.version.sdk", "25"), ("ro.product.cpu.abilist", "armeabi-v7a")):
            with patch.dict(self.props, {field: value}):
                self.invoke("--apply", expected=1)
        self.old_code = self.code + 1
        self.invoke("--apply", expected=1)
        self.old_code = self.code
        self.old_cert = "b" * 64
        self.invoke("--apply", expected=1)
        self.assertEqual([], self.mutations)

    def test_apply_preserves_data_and_only_grants_camera_when_requested(self):
        self.invoke("--apply")
        self.assertEqual(["install", "shell", "shell"], [cmd[0] for cmd in self.mutations])
        self.assertEqual("-r", self.mutations[0][1])
        self.mutations.clear()
        self.invoke("--apply", "--grant-camera")
        self.assertEqual(
            ("shell", "pm", "grant", setup.PACKAGE, "android.permission.CAMERA"), self.mutations[0]
        )
        self.assertFalse(any(cmd[0] == "install" for cmd in self.mutations))

    def test_fresh_play_install_bad_readback_stops_before_launch_or_grant(self):
        self.label = "BCM"
        self.old = b""
        self.bad_readback = True
        self.invoke("--apply", "--grant-camera", edition="play", expected=1)
        self.assertEqual(["install"], [cmd[0] for cmd in self.mutations])


if __name__ == "__main__":
    unittest.main()
