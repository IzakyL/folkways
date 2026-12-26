"""Production Java sources compiled together for a selected platform."""

import json
import subprocess
from pathlib import Path


PLATFORMS = {
    "neoforge1211": ("1.21.1", "neoforge"),
    "forge1201": ("1.20.1", "forge"),
    "fabric1201": ("1.20.1", "fabric"),
    "fabric1211": ("1.21.1", "fabric"),
    "fabric12111": ("1.21.11", "fabric"),
    "fabric2641": ("26.4.1", "fabric"),
    "neoforge2612": ("26.1.2", "neoforge"),
}


def source_roots(platform):
    version, loader = PLATFORMS[platform]
    # Historical tags used mods/<module> and later two additional top-level roots.
    inherited = ("mods/minecraft/1.21.1",) if platform == "neoforge2612" else ()
    if platform in ("fabric12111", "fabric2641"):
        inherited = ("mods/minecraft/1.21.1", "mods/fabric1211", "mods/minecraft/26.1.2")
    if version.startswith("26."):
        inherited += ("mods/minecraft/26",)
    return ("mods", "common", platform, "mods/common", *inherited, f"mods/minecraft/{version}",
            f"mods/loader/{loader}", f"mods/{platform}")


def module_root(path):
    """The directory containing the module, or None for a non-source path."""
    if "src" not in path.parts:
        return None
    index = path.parts.index("src")
    return Path(*path.parts[:index - 1]).as_posix() if index > 0 else None


def java_sources(ref=None, platform="neoforge1211"):
    """Map stable module paths to physical files, including in pre-split revisions."""
    roots = source_roots(platform)
    if ref:
        listing = subprocess.check_output(["git", "ls-tree", "-r", "--name-only", ref, *roots], text=True)
        paths = (Path(line) for line in listing.splitlines() if line.endswith(".java"))
    else:
        paths = (path for root in roots for path in Path(root).glob("*/src/main/java/**/*.java"))
    omitted = ()
    if not ref and platform not in ("neoforge1211", "forge1201"):
        integrations = json.loads(Path("gradle/integrations.json").read_text())
        omitted = tuple("io/github/izakyl/folkways/" + path for integration in integrations.values()
                        if platform not in integration["ports"] for path in integration["paths"])
    sources = {}
    for path in paths:
        root = module_root(path)
        if root not in roots:
            continue
        relative = path.relative_to(root)
        if relative.parts[1:4] != ("src", "main", "java"):
            continue
        package = Path(*relative.parts[4:]).as_posix()
        if package.startswith(omitted) and "/upgrade/" not in package:
            continue
        logical = Path("mods", relative)
        if logical in sources:
            previous = module_root(sources[logical])
            # Gradle validates the platformOverrides declaration. Resolve the same
            # winner here even for historical trees, which Git lists alphabetically.
            if platform not in ("neoforge1211", "forge1201") and previous != root:
                if roots.index(root) > roots.index(previous):
                    sources[logical] = path
                continue
            raise SystemExit(f"Duplicate Java source: {sources[logical]} and {path}")
        sources[logical] = path
    return sources
