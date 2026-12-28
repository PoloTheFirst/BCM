# SPDX-License-Identifier: GPL-3.0-or-later
"""Catch mismatched launcher, Play and repository artwork before publishing BCM."""

import hashlib
import json
import struct
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
BRANDING = ROOT / "branding"
RES = ROOT / "app/src/main/res"
ANDROID = "{http://schemas.android.com/apk/res/android}"


def artwork_xml(path):
    return ET.parse(path)  # noqa: S314  # Fixed, reviewed branding resources from this checkout only.


def layers(path):
    return {node.attrib["id"]: node.attrib for node in artwork_xml(path).getroot() if "id" in node.attrib}


class LauncherArtworkTest(unittest.TestCase):
    def test_standard_edition(self):
        source = layers(BRANDING / "source/bookcovermatcher-logo.svg")
        mark = layers(BRANDING / "bookcovermatcher.svg")
        self.assertEqual(set(source), {"tile", "binding", "left-page", "right-page", "match"})
        self.assertEqual(set(mark), set(source))
        self.assertIn("branding/bookcovermatcher.svg", (ROOT / "README.md").read_text(encoding="utf-8"))
        self.assertNotIn("rx", source["tile"])
        self.assertEqual(mark["tile"]["rx"], "17")
        colors = artwork_xml(RES / "values/bcm_logo.xml")
        for mode, fill, filename in (
            ("light", "fill", "ic_launcher_foreground.xml"),
            ("dark", "data-night", "bcm_logo_foreground_dark.xml"),
        ):
            self.assertEqual(source["tile"][fill], "#FFFFFF" if mode == "light" else "#482335")
            self.assertEqual(colors.findtext(f"color[@name='bcm_logo_tile_{mode}']"), source["tile"][fill])
            paths = artwork_xml(RES / "drawable" / filename).findall("path")
            shapes = [shape for name, shape in source.items() if name != "tile"]
            self.assertEqual([p.get(ANDROID + "pathData") for p in paths], [s["d"] for s in shapes])
            self.assertEqual([p.get(ANDROID + "fillColor") for p in paths], [s[fill] for s in shapes])
        white = layers(BRANDING / "bookcovermatcher-white.svg")
        self.assertEqual(set(white), set(mark))
        self.assertIn("branding/bookcovermatcher-white.svg", (ROOT / "README.md").read_text(encoding="utf-8"))
        for name, shape in source.items():
            self.assertEqual(white[name]["fill"], shape["fill"])
            self.assertEqual(white[name].get("stroke"), shape.get("stroke"))
            self.assertEqual(white[name].get("d"), shape.get("d"))
            self.assertEqual(mark[name]["fill"], shape["data-night"])
            self.assertEqual(mark[name].get("d"), shape.get("d"))

    def test_export_manifest(self):
        expected = {
            "branding/bookcovermatcher-feature-1024x500.png": (1024, 500, 8, 2),
            "branding/bookcovermatcher-play-icon-512.png": (512, 512, 8, 6),
            "branding/bookcovermatcher-logo-120.png": (120, 120, 8, 6),
            "branding/source/bookcovermatcher-logo-master.png": (1024, 1024, 8, 6),
            "branding/bookcovermatcher.svg": None,
            "branding/bookcovermatcher-white.svg": None,
        }
        entries = json.loads((BRANDING / "manifest.json").read_text(encoding="utf-8"))
        self.assertCountEqual([e["path"] for e in entries], expected.keys())
        for entry in entries:
            name = entry["path"]
            data = (ROOT / name).read_bytes()
            self.assertEqual(len(data), entry["bytes"], name)
            self.assertEqual(hashlib.sha256(data).hexdigest(), entry["sha256"], name)
            if expected[name]:
                self.assertEqual(data[:8], b"\x89PNG\r\n\x1a\n")
                self.assertEqual(struct.unpack_from(">IIBB", data, 16), expected[name], name)
