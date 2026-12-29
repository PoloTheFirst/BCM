# SPDX-License-Identifier: GPL-3.0-or-later
"""Decode external covers for the benchmark and the model export check."""

from __future__ import annotations

from pathlib import Path
from typing import BinaryIO, Literal

from PIL import Image


def read_cover(source: Path | BinaryIO, mode: Literal["RGB", "RGBA"]) -> Image.Image:
    """Return detached 8-bit pixels. Never pass signed integer images to downstream tools."""
    with Image.open(source) as image:
        # Check the decoded format header, including for renamed files and workbook
        # entries. Pillow CVE-2026-137940 concerns arithmetic on signed mode I.
        if image.mode == "I":
            raise ValueError("Signed integer covers are unsupported. Export an RGB or RGBA image instead.")
        return image.convert(mode)
