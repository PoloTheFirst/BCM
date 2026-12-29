# SPDX-License-Identifier: GPL-3.0-or-later
"""Verify the exact Pillow archive used for the desktop tooling until fixed wheels ship."""

import json
import sys
from importlib.metadata import PackageNotFoundError, distribution
from pathlib import Path

# The first source fix for CVE-2026-137940 was f1d7ae17507a9131ee5f7599dd045a6ef4d40e08.
# Pin a descendant including subsequent ImageMath fixes. The dev version alone is ambiguous.
SOURCE = "https://github.com/python-pillow/Pillow/archive/22b2bd09fdd6e26b8c40be9145b1f2c755fe2e1b.tar.gz"
DIGEST = "6a4f50e6c7f4bcfa68a6583cab1a78c93c2e1b22a423916deaba0ea4aec9b57a"
VERSION = "13.1.0.dev0"


def verify_archive(version: str, provenance: str | None) -> None:
    """Check the installer-recorded SHA-256, including an identical offline archive."""
    try:
        hashes = json.loads(provenance or "{}")["archive_info"]["hashes"]
        digest = hashes["sha256"]
    except (ValueError, KeyError, TypeError) as exc:
        raise ValueError("Pillow source provenance is missing or invalid") from exc
    if version != VERSION or digest != DIGEST:
        raise ValueError("The installed Pillow build does not match the reviewed source")


def check_specification() -> None:
    path = Path(__file__).with_name("desktop.in")
    lines = [
        s
        for line in path.read_text(encoding="utf-8").splitlines()
        if (s := line.strip()) and not s.startswith("#")
    ]
    if lines != ["-r pypi/requirements.txt", f"Pillow @ {SOURCE}#sha256={DIGEST}"]:
        raise ValueError("Review the desktop source archive, digest and registry pins")


def verify_install() -> None:
    check_specification()
    package = distribution("Pillow")
    verify_archive(package.version, package.read_text("direct_url.json"))


def main() -> int:
    try:
        verify_install()
    except (OSError, PackageNotFoundError, ValueError) as exc:
        print(
            f"{exc}. Run python -m pip install -r tools/desktop.in in a fresh environment.",
            file=sys.stderr,
        )
        return 1
    print(f"Verified Pillow {VERSION} source sha256={DIGEST}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
