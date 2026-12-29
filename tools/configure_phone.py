# SPDX-License-Identifier: GPL-3.0-or-later
"""Check a finalized BCM preview against one physical Android phone. Read-only unless --apply is explicit."""

import argparse
import hashlib
import os
import re
import shutil
import subprocess
import sys
import tempfile
import zipfile
from pathlib import Path

from android_version import VERSION_FILE, resolve_version

PACKAGE = "com.bookcovermatcher"
LABELS = {"plus": "BCM Plus", "play": "BCM"}


class SetupError(Exception):
    """Only constant messages are shown. ADB output can include identifiers and paths."""


def run(tool, *args):
    sdk = Path(os.getenv("ANDROID_HOME") or os.getenv("ANDROID_SDK_ROOT") or Path.home() / "Android/Sdk")
    executable = shutil.which(tool)
    if not executable:
        if tool == "adb":
            executable = sdk / "platform-tools" / tool
        else:
            versions = [p for p in (sdk / "build-tools").glob("*") if re.fullmatch(r"\d+\.\d+\.\d+", p.name)]
            executable = max(versions, key=lambda p: tuple(map(int, p.name.split("."))), default=sdk) / tool
    try:
        result = subprocess.run(  # noqa: S603  # Android SDK commands only, no shell interpolation.
            [executable, *args], capture_output=True, check=True, text=True, errors="replace", timeout=180
        )
    except (OSError, subprocess.SubprocessError):
        raise SetupError(f"{tool} failed. Check the Android SDK tools and USB authorization.") from None
    return result.stdout.strip()


def select_phone(serial):
    phones = []
    for line in run("adb", "devices", "-l").splitlines():
        fields = line.split()
        if len(fields) < 2 or fields[1] != "device":
            continue
        device = fields[0]
        if device.startswith("emulator-") or (serial is not None and serial != device):
            continue
        if any(
            run("adb", "-s", device, "shell", "getprop", key) == "1"
            for key in ("ro.kernel.qemu", "ro.boot.qemu")
        ):
            continue
        hardware = run("adb", "-s", device, "shell", "getprop", "ro.hardware")
        if hardware and not hardware.startswith(("ranchu", "goldfish", "cuttlefish", "vbox")):
            phones.append(device)
    if len(phones) != 1:
        raise SetupError(
            "Select exactly one authorized physical Android device. Use --serial for multiple phones."
        )
    return phones[0]


def digest(path):
    with path.open("rb") as source:
        return hashlib.file_digest(source, "sha256").hexdigest()


def inspect_apk(path):
    certs = re.findall(
        r"^Signer #\d+ certificate SHA-256 digest: ([a-fA-F0-9]{64})$",
        run("apksigner", "verify", "--print-certs", path),
        re.MULTILINE,
    )
    manifest = run("aapt", "dump", "badging", path)
    package = re.search(
        r"^package: name='([^']+)' versionCode='(\d+)' versionName='([^']+)'", manifest, re.MULTILINE
    )
    if len(certs) != 1 or not package or package[1] != PACKAGE:
        raise SetupError("Expected one verified signer and the BCM application package.")
    return certs[0].lower(), int(package[2]), package[3], manifest


def preview(path, edition, expected):
    if not re.fullmatch(r"[a-f0-9]{64}", expected) or digest(path) != expected:
        raise SetupError("APK SHA-256 differs from the finalized preview.")
    version, code = resolve_version(VERSION_FILE.read_text(encoding="utf-8").strip())
    signer, actual, name, manifest = inspect_apk(path)
    if "-dev." not in version or (actual, name) != (code, version):
        raise SetupError("APK does not match this preview version.")
    if f"application-label:'{LABELS[edition]}'" not in manifest.splitlines():
        raise SetupError("APK does not match the selected edition.")
    minimum = re.search(r"^sdkVersion:'(\d+)'", manifest, re.MULTILINE)
    native = re.search(r"^native-code: (.+)$", manifest, re.MULTILINE)
    if not minimum or not native:
        raise SetupError("APK is missing the minimum SDK or native ABI list.")
    with zipfile.ZipFile(path) as apk:
        dex = [part for part in apk.infolist() if re.fullmatch(r"classes\d*\.dex", part.filename)]
        if not dex or any(b"drive.readonly" in apk.read(part) for part in dex):
            raise SetupError("Choose the normal preview APK. Legacy Drive backup builds are excluded.")
    return signer, code, version, int(minimum[1]), re.findall(r"'([^']+)'", native[1])


def installed(adb, destination):
    listing = adb("shell", "pm", "list", "packages", "-u", PACKAGE)
    if not listing:
        return None
    if f"package:{PACKAGE}" not in listing.splitlines():
        if all(line.startswith("package:") for line in listing.splitlines()):
            return None
        raise SetupError("Could not determine whether BCM is installed.")
    paths = adb("shell", "pm", "path", PACKAGE)
    bases = re.findall(r"^package:(/[^\r\n]+/base\.apk)$", paths, re.MULTILINE)
    if len(bases) != 1:
        raise SetupError("Cannot verify the installed BCM package. Existing data was left in place.")
    adb("pull", bases[0], destination)
    signer, code, _, _ = inspect_apk(destination)
    return signer, code, digest(destination)


def configure(args):
    if args.grant_camera and not args.apply:
        raise SetupError("--grant-camera requires --apply.")
    if not args.apk.is_file() or args.apk.suffix.lower() != ".apk":
        raise SetupError("Choose a local preview APK.")
    expected = args.sha256.lower()
    with tempfile.TemporaryDirectory(prefix="bcm-phone-") as workspace:
        # Pin the exact bytes for an approved installation even if a later build replaces the original.
        candidate = args.apk.resolve()
        if args.apply:
            candidate = Path(shutil.copyfile(candidate, Path(workspace) / "preview.apk"))
        signer, code, name, minimum, abis = preview(candidate, args.edition, expected)
        device = select_phone(args.serial)

        def adb(*command):
            return run("adb", "-s", device, *command)

        sdk = adb("shell", "getprop", "ro.build.version.sdk")
        supported = adb("shell", "getprop", "ro.product.cpu.abilist").split(",")
        if not sdk.isdecimal() or int(sdk) < minimum or not set(supported).intersection(abis):
            raise SetupError("The phone SDK or processor ABI is incompatible.")
        old = installed(adb, Path(workspace) / "installed.apk")
        if old and old[0] != signer:
            raise SetupError("Installed signing certificate differs. Obtain a matching build.")
        if old and old[1] > code:
            raise SetupError("Downgrades are refused. Keep the newer installed version.")
        same = old and old[2] == expected
        label = f"{LABELS[args.edition]} {name}"
        action = "keep" if same else "update" if old else "install"
        if not args.apply:
            print(
                f"Dry run. Verified {label} for one compatible phone. Would {action} BCM. No device changes."
            )
            return
        if not same and "Success" not in adb("install", "-r", candidate).splitlines():
            raise SetupError("Android did not confirm installation. No recovery actions were attempted.")
        if installed(adb, Path(workspace) / "readback.apk") != (signer, code, expected):
            raise SetupError(
                "Installed APK verification failed. Stopped before granting permissions or launching."
            )
        if args.grant_camera:
            adb("shell", "pm", "grant", PACKAGE, "android.permission.CAMERA")
        launch = adb("shell", "am", "start", "-W", "-n", f"{PACKAGE}/.MainActivity")
        if "Status: ok" not in launch.splitlines() or not adb("shell", "pidof", PACKAGE).strip():
            raise SetupError("Installed APK verified. Launch could not be confirmed.")
        print(f"Verified and launched {label}. Complete any Google consent and file selection on the phone.")


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__, allow_abbrev=False)
    parser.add_argument("--edition", required=True, choices=LABELS)
    parser.add_argument("--apk", type=Path, required=True)
    parser.add_argument("--sha256", required=True, help="Expected digest from the finalized preview")
    parser.add_argument("--serial", help="Optional target among multiple authorized devices")
    parser.add_argument(
        "--apply",
        action="store_true",
        help="Only after finalization and approval, install or update and launch BCM",
    )
    parser.add_argument("--grant-camera", action="store_true", help="Also grant CAMERA with --apply")
    args = parser.parse_args(argv)
    try:
        configure(args)
    except SetupError as error:
        print(error, file=sys.stderr)
        return 1
    except (OSError, ValueError, zipfile.BadZipFile, RuntimeError):
        print("Could not verify the local preview or package read-back.", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
