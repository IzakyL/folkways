"""Production Java sources compiled together by the root NeoForge build."""

import subprocess
from pathlib import Path


# Historical tags used mods/<module> and later two additional top-level roots.
# Stable logical names let the frozen-migration checks compare across both moves.
ROOTS = ("mods", "common", "neoforge1211")
PLATFORM_ROOTS = ("mods/common", "mods/neoforge1211")


def java_sources(ref=None):
    """Map stable module paths to physical files, including in pre-split revisions."""
    if ref:
        listing = subprocess.check_output(["git", "ls-tree", "-r", "--name-only", ref, *ROOTS], text=True)
        paths = (Path(line) for line in listing.splitlines() if line.endswith(".java"))
    else:
        paths = (path for root in (*ROOTS, *PLATFORM_ROOTS)
                 for path in Path(root).glob("*/src/main/java/**/*.java"))
    sources = {}
    for path in paths:
        start = 2 if "/".join(path.parts[:2]) in PLATFORM_ROOTS else 1
        if path.parts[start + 1:start + 4] != ("src", "main", "java"):
            continue
        logical = Path("mods", *path.parts[start:])
        if logical in sources:
            raise SystemExit(f"Duplicate Java source: {sources[logical]} and {path}")
        sources[logical] = path
    return sources
