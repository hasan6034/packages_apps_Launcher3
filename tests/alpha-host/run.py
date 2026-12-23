#!/usr/bin/env python3
# SPDX-FileCopyrightText: 2026 AlphaDroid
# SPDX-License-Identifier: Apache-2.0
"""Compile pure AlphaDroid Launcher3 helpers with their host tests, outside the ROM tree.

Usage: python3 tests/alpha-host/run.py /path/to/android /path/to/outside-tree-scratch
"""
from pathlib import Path
import shutil, subprocess, sys, tempfile

root = Path(sys.argv[1]).resolve()
scratch = Path(sys.argv[2]).resolve()
if scratch == root or root in scratch.parents:
    raise SystemExit("Host output must be outside the ROM tree")
scratch.mkdir(parents=True, exist_ok=True)
module = Path(__file__).resolve().parents[2]
here = Path(__file__).resolve().parent
jdk = root / "prebuilts/jdk/jdk21/linux-x86/bin"
SOURCES = [
    module / "quickstep/src/com/android/quickstep/views/MemInfoMath.java",
    module / "quickstep/src/com/android/quickstep/util/IslandLandingMath.java",
]
TESTS = sorted(here.glob("*Test.java"))
with tempfile.TemporaryDirectory(prefix="alpha-launcher-host-", dir=scratch) as directory:
    out = Path(directory)
    files = []
    for source in SOURCES:
        target = out / "src" / source.name
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(source, target)
        files.append(target)
    files += TESTS
    subprocess.run([str(jdk / "javac"), "-d", str(out / "classes"), *map(str, files)], check=True)
    for test in TESTS:
        subprocess.run([str(jdk / "java"), "-cp", str(out / "classes"), test.stem], check=True)
