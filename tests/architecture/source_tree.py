"""Production Java sources compiled together for a selected platform."""

import subprocess
from pathlib import Path


# Historical tags used mods/<module> and later two additional top-level roots.
# Stable logical names let the frozen-migration checks compare across both moves.
ROOTS = ("mods", "common", "neoforge1211")
PLATFORMS = ("neoforge1211", "forge1201")


def java_sources(ref=None, platform="neoforge1211"):
    """Map stable module paths to physical files, including in pre-split revisions."""
    roots = ("mods", "common", platform)
    platform_roots = ("mods/common", f"mods/{platform}")
    if ref:
        listing = subprocess.check_output(["git", "ls-tree", "-r", "--name-only", ref, *roots], text=True)
        paths = (Path(line) for line in listing.splitlines() if line.endswith(".java"))
    else:
        paths = (path for root in (*roots, *platform_roots)
                 for path in Path(root).glob("*/src/main/java/**/*.java"))
    sources = {}
    for path in paths:
        start = 2 if "/".join(path.parts[:2]) in platform_roots else 1
        if path.parts[start + 1:start + 4] != ("src", "main", "java"):
            continue
        logical = Path("mods", *path.parts[start:])
        if logical in sources:
            raise SystemExit(f"Duplicate Java source: {sources[logical]} and {path}")
        sources[logical] = path
    return sources
