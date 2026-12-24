# SPDX-License-Identifier: GPL-3.0-or-later
"""Run the local Git executable with argument lists, never through a shell."""

import shutil
import subprocess
from pathlib import Path


def command(args):
    binary = shutil.which("git")
    if not binary or not Path(binary).is_absolute():
        raise FileNotFoundError("Expected Git on an absolute PATH entry")
    return [binary, *args]


def run(args, **options):
    return subprocess.run(  # noqa: S603  # Absolute local Git executable and separate arguments.
        command(args), shell=False, executable=None, **options
    )


def output(args, **options):
    return run(args, stdout=subprocess.PIPE, check=True, **options).stdout


def open_pipe(args, *, stdout):
    return subprocess.Popen(command(args), stdout=stdout)  # noqa: S603  # Absolute local Git path, no shell.
