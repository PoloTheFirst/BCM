# SPDX-License-Identifier: GPL-3.0-or-later
"""Keep desktop dependencies auditable without importing the model toolchain."""

import ast
import importlib.util
import io
import json
import re
import sys
import unittest
from pathlib import Path
from unittest.mock import patch

TOOLS = Path(__file__).resolve().parents[1]


class DesktopRequirementsTest(unittest.TestCase):
    def test_exact_nonduplicate_direct_pins(self) -> None:
        packages: set[str] = set()
        for line in (TOOLS / "pypi" / "requirements.txt").read_text(encoding="utf-8").splitlines():
            spec = line.partition("#")[0].strip()
            if not spec:
                continue
            self.assertRegex(spec, r"^[\w.-]+==[\w.+!-]+$")
            name = re.sub(r"[-_.]+", "-", spec.partition("==")[0]).lower()
            self.assertNotIn(name, packages)
            packages.add(name)
        self.assertEqual(len(packages), 8)
        self.assertNotIn("pillow", packages)
        with patch.object(sys, "path", [str(TOOLS), *sys.path]):
            from verify_desktop import check_specification

        check_specification()

    def test_fixed_source_requires_exact_provenance(self) -> None:
        with patch.object(sys, "path", [str(TOOLS), *sys.path]):
            from verify_desktop import DIGEST, VERSION, verify_archive

        def provenance(sha: str) -> str:
            return json.dumps({"archive_info": {"hashes": {"sha256": sha}}})

        verify_archive(VERSION, provenance(DIGEST))
        for version, data in [
            ("13.0.0", provenance(DIGEST)),
            (VERSION, provenance("0" * 64)),
            (VERSION, None),
            (VERSION, "{"),
            (VERSION, "{}"),
        ]:
            with self.subTest(version=version, provenance=data), self.assertRaises(ValueError):
                verify_archive(version, data)

    def test_no_direct_imagemath_use(self) -> None:
        # CVE-2026-137940. Keep signed integer arithmetic out of the image
        # tools while awaiting a fixed Pillow wheel. Continue auditing dependencies.
        for path in TOOLS.rglob("*.py"):
            if path == Path(__file__).resolve() or any(
                s.startswith(".") for s in path.relative_to(TOOLS).parts
            ):
                continue
            with self.subTest(path=path.relative_to(TOOLS)):
                tree = ast.parse(path.read_bytes(), filename=str(path))
                for node in ast.walk(tree):
                    if isinstance(node, ast.Import | ast.ImportFrom):
                        names = [alias.name for alias in node.names]
                        if isinstance(node, ast.ImportFrom) and node.module:
                            names.append(node.module)
                        for name in names:
                            self.assertFalse({"ImageMath", "_imagingmath"}.intersection(name.split(".")))
                    elif isinstance(node, ast.Attribute):
                        self.assertNotIn(node.attr, {"ImageMath", "_imagingmath"})
                        if (
                            isinstance(node.value, ast.Name)
                            and node.value.id == "Image"
                            and node.attr == "open"
                        ):
                            self.assertEqual(path, TOOLS / "cover_images.py")


@unittest.skipUnless(importlib.util.find_spec("PIL"), "Install the desktop Pillow dependency")
class CoverReaderTest(unittest.TestCase):
    def test_signed_cover_stops_before_pixel_decode(self) -> None:
        from PIL import Image

        with patch.object(sys, "path", [str(TOOLS), *sys.path]):
            from cover_images import read_cover

        stream = io.BytesIO()
        Image.new("I", (2, 2), 8).save(stream, "TIFF")
        for output in ("RGB", "RGBA"):
            with (
                self.subTest(output=output),
                patch.object(Image.Image, "convert", side_effect=AssertionError("unexpected conversion")),
                self.assertRaisesRegex(ValueError, "Signed integer"),
            ):
                read_cover(io.BytesIO(stream.getvalue()), output)

    def test_ordinary_covers_are_detached_and_keep_alpha(self) -> None:
        from PIL import Image

        with patch.object(sys, "path", [str(TOOLS), *sys.path]):
            from cover_images import read_cover

        data = io.BytesIO()
        Image.new("RGBA", (1, 1), (12, 34, 56, 78)).save(data, "PNG")
        with io.BytesIO(data.getvalue()) as stream:
            rgba = read_cover(stream, "RGBA")
        self.assertEqual(rgba.getpixel((0, 0)), (12, 34, 56, 78))
        self.assertEqual(read_cover(io.BytesIO(data.getvalue()), "RGB").getpixel((0, 0)), (12, 34, 56))
