"""Production Java sources compiled together by the root NeoForge build."""

import subprocess
from pathlib import Path


ROOTS = ("common", "mods", "neoforge1211")


def java_sources(ref=None):
    """Map stable module paths to physical files, including in pre-split revisions."""
    if ref:
        listing = subprocess.check_output(["git", "ls-tree", "-r", "--name-only", ref, *ROOTS], text=True)
        paths = (Path(line) for line in listing.splitlines() if line.endswith(".java")
                 and line.split("/")[2:5] == ["src", "main", "java"])
    else:
        paths = (path for root in ROOTS for path in Path(root).glob("*/src/main/java/**/*.java"))
    sources = {}
    for path in paths:
        logical = Path("mods", *path.parts[1:])
        if logical in sources:
            raise SystemExit(f"Duplicate Java source: {sources[logical]} and {path}")
        sources[logical] = path
    return sources
