# SPDX-License-Identifier: GPL-3.0-or-later
"""Keep desktop dependencies auditable without importing the model toolchain."""

import ast
import re
import unittest
from pathlib import Path

TOOLS = Path(__file__).resolve().parents[1]


class DesktopRequirementsTest(unittest.TestCase):
    def test_exact_nonduplicate_direct_pins(self) -> None:
        packages: set[str] = set()
        for line in (TOOLS / "requirements.txt").read_text(encoding="utf-8").splitlines():
            spec = line.partition("#")[0].strip()
            if not spec:
                continue
            self.assertRegex(spec, r"^[\w.-]+==[\w.+!-]+$")
            name = re.sub(r"[-_.]+", "-", spec.partition("==")[0]).lower()
            self.assertNotIn(name, packages)
            packages.add(name)
        self.assertIn("pillow", packages)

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
                            self.assertNotIn("ImageMath", name.split("."))
                    elif isinstance(node, ast.Attribute):
                        self.assertNotEqual(node.attr, "ImageMath")
