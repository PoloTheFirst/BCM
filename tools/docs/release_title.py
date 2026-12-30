# SPDX-License-Identifier: GPL-3.0-or-later
"""Check a proposed release title, a GitHub release event or an API response."""

import argparse
import json
import os
import re
import sys
from pathlib import Path

STABLE = re.compile(r"v(?:0|[1-9][0-9]*)(?:\.(?:0|[1-9][0-9]*)){2}")

DEVELOPMENT = re.compile(STABLE.pattern + r"-dev\.[1-9][0-9]?")


def require_title(tag, title, *, prerelease=False):
    """Compare the raw strings. Even trailing spaces and newlines are significant."""
    pattern = DEVELOPMENT if prerelease else STABLE
    if not isinstance(tag, str) or not pattern.fullmatch(tag) or title != tag:
        expected = "vX.Y.Z-dev.W" if prerelease else "vX.Y.Z"
        raise ValueError(f"Expected {expected} and identical title, got {tag!r} and {title!r}")


def check_payload(data):
    """Drafts and prereleases also require their exact final titles."""
    if isinstance(data, dict) and "release" in data:
        data = data["release"]
    rows = data if isinstance(data, list) else [data]
    if not rows:
        raise ValueError("No releases supplied")
    for row in rows:
        if not isinstance(row, dict):
            raise TypeError("Expected a GitHub release object")
        preview = row.get("prerelease", False)
        if not isinstance(preview, bool):
            raise TypeError("Expected a boolean prerelease flag")
        require_title(row.get("tag_name"), row.get("name"), prerelease=preview)


def check_event():
    if os.environ.get("GITHUB_EVENT_NAME") == "push" and os.environ.get("GITHUB_REF_TYPE") == "tag":
        # A source tag can identify Plus without creating a second release.
        # Only the shared version may appear as a GitHub release title.
        root = Path(__file__).resolve().parents[2]
        from check_edition import select

        manifest = (root / "atelier.yaml").read_text(encoding="utf-8")
        configured = (root / "gradle/android-version.txt").read_text(encoding="utf-8").strip()
        edition = "plus" if "  id: bookcovermatcher\n" in manifest else "play"
        select(edition, manifest, configured, os.environ["GITHUB_REF_NAME"])
    if os.environ.get("GITHUB_EVENT_NAME") == "release":
        check_payload(json.loads(Path(os.environ["GITHUB_EVENT_PATH"]).read_text(encoding="utf-8")))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--tag")
    parser.add_argument("--title")
    parser.add_argument("--json", action="store_true", help="Read GitHub release JSON from stdin")
    args = parser.parse_args()
    try:
        if args.json:
            if args.title is not None or args.tag is not None:
                parser.error("Use either --json or --tag and --title")
            check_payload(json.load(sys.stdin))
        else:
            require_title(args.tag, args.title, prerelease="-dev." in (args.tag or ""))
    except (TypeError, ValueError) as error:
        parser.error(str(error))


if __name__ == "__main__":
    main()
