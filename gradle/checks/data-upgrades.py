#!/usr/bin/env python3
"""Keep save migrations independent and Vn source files on releases and master immutable."""

import re
import runpy
import subprocess
from pathlib import Path

from source_tree import java_sources


# Use the same comment/literal stripping as the existing architecture check.
NON_CODE = runpy.run_path("gradle/checks/core-packages.py")["NON_CODE"]
FRAMEWORK = "io.github.izakyl.folkways.core.base.persist.upgrade"
CODEC_ADAPTER = "io.github.izakyl.folkways.core.upgrade.ComponentCodecs"
# Only Folkways packages can hold save migrations; third-party "upgrade" packages are ordinary dependencies.
OWN = "io.github.izakyl.folkways."
VALUE_CODEC = "com.mojang.serialization.Codec"
VERSION_PATH = Path("mods/core/src/main/java/io/github/izakyl/folkways/core/base/persist/upgrade/DataVersion.java")
STEP = re.compile(r"(?:^|/)V(\d+)_[^/]+\.java$")
# Package moves since a release, applied to its paths and sources; already-relocated text is left unchanged.
RELOCATIONS = [
    (re.compile(r"mods/create/src/main/java/io/github/izakyl/folkways/create/upgrade/"),
     "mods/core/src/main/java/io/github/izakyl/folkways/core/shell/create/upgrade/"),
    (re.compile(r"\bio\.github\.izakyl\.folkways\.create\.upgrade\b"),
     "io.github.izakyl.folkways.core.shell.create.upgrade"),
    (re.compile(r"mods/cookery/src/main/java/io/github/izakyl/folkways/cookery/upgrade/"),
     "mods/core/src/main/java/io/github/izakyl/folkways/core/shell/cookery/upgrade/"),
    (re.compile(r"\bio\.github\.izakyl\.folkways\.cookery\.upgrade\b"),
     "io.github.izakyl.folkways.core.shell.cookery.upgrade"),
    (re.compile(r"mods/firearms/src/main/java/io/github/izakyl/folkways/firearms/upgrade/"),
     "mods/core/src/main/java/io/github/izakyl/folkways/core/shell/warfare/upgrade/"),
    (re.compile(r"\bio\.github\.izakyl\.folkways\.firearms\.upgrade\b"),
     "io.github.izakyl.folkways.core.shell.warfare.upgrade"),
    (re.compile(r"mods/carts/src/main/java/io/github/izakyl/folkways/carts/upgrade/"),
     "mods/core/src/main/java/io/github/izakyl/folkways/core/shell/carts/upgrade/"),
    (re.compile(r"\bio\.github\.izakyl\.folkways\.carts\.upgrade\b"),
     "io.github.izakyl.folkways.core.shell.carts.upgrade"),
    (re.compile(r"(io[./]github[./]izakyl[./]folkways)([./])(base|library|effect|front|upgrade"
                r"|FolkwaysMod|FolkwaysConfig|FolkwaysClientConfig|ExtensionGameTests)\b"), r"\1\2core\2\3"),
    (re.compile(r"(io[./]github[./]izakyl[./]folkways)([./])plugins\b"), r"\1\2vanilla"),
    (re.compile(r"(io[./]github[./]izakyl[./]folkways)([./])rts\b"), r"\1\2vanilla\2rts"),
    (re.compile(r"(io[./]github[./]izakyl[./]folkways)([./])firefighting\b"), r"\1\2create\2firefighting"),
    (re.compile(r"(io[./]github[./]izakyl[./]folkways)([./])(warfare|tacz)\b"), r"\1\2firearms\2\3"),
    (re.compile(r"mods/golems/src/main/java/io/github/izakyl/folkways/golems/upgrade/"),
     "mods/core/src/main/java/io/github/izakyl/folkways/core/shell/golems/upgrade/"),
    (re.compile(r"mods/carving/src/main/java/io/github/izakyl/folkways/carving/upgrade/"),
     "mods/core/src/main/java/io/github/izakyl/folkways/core/shell/chiselsandbits/upgrade/"),
    (re.compile(r"\bio\.github\.izakyl\.folkways\.golems\.upgrade\b"),
     "io.github.izakyl.folkways.core.shell.golems.upgrade"),
    (re.compile(r"\bio\.github\.izakyl\.folkways\.carving\.upgrade\b"),
     "io.github.izakyl.folkways.core.shell.chiselsandbits.upgrade"),
    (re.compile(r"\btests/architecture/v5-namespaces\.py"), "gradle/checks/v5-namespaces.py"),
    (re.compile(r"\bFolkwaysMod\b"), "FolkwaysCoreMod"),
    (re.compile(r"\bFolkwaysEpicFight\b"), "FolkwaysEpicFightMod"),
]


def relocate(text):
    for pattern, replacement in RELOCATIONS:
        text = pattern.sub(replacement, text)
    return text


def git(*args):
    return subprocess.check_output(["git", *args], text=True)


def frozen_refs():
    """Every release tag, plus the point where this branch left origin/master when that ref exists."""
    refs = git("tag", "--list", "v*").splitlines()
    base = subprocess.run(["git", "merge-base", "HEAD", "origin/master"], capture_output=True, text=True)
    if base.returncode == 0:
        refs.append(base.stdout.strip())
    return refs


def main():
    errors = []
    sources = java_sources()
    version_source = NON_CODE.sub(" ", sources[VERSION_PATH].read_text())
    baseline = int(re.search(r"\bBASELINE\s*=\s*(\d+)", version_source)[1])
    current = int(re.search(r"\bCURRENT\s*=\s*(\d+)", version_source)[1])
    for path in sorted(sources.values()):
        code = NON_CODE.sub(" ", path.read_text())
        package = re.search(r"\bpackage\s+([\w.]+)\s*;", code).group(1)
        migration = "upgrade" in package.split(".") and not package.startswith(FRAMEWORK)
        component_codecs = package == "io.github.izakyl.folkways.core.upgrade" and path.name == "ComponentCodecs.java"
        component_registry = str(path).endswith("/front/engine/registry/FolkwaysDataComponents.java")
        main_mod = bool(re.search(r"@Mod\s*\(", code))
        imports = re.findall(r"\bimport\s+(?:static\s+)?([\w.*]+)\s*;", code)
        for imported in imports:
            codec_import = component_codecs and imported == VALUE_CODEC
            adapter_import = component_registry and imported == CODEC_ADAPTER
            if migration and not codec_import and not imported.startswith(
                    ("java.", "net.minecraft.nbt.", FRAMEWORK + ".")):
                errors.append(f"{path}: migration imports business/platform code: {imported}")
            if (not migration and not main_mod and not adapter_import and ".upgrade." in imported
                    and imported.startswith(OWN) and not imported.startswith(FRAMEWORK + ".")):
                errors.append(f"{path}: business code imports a migration: {imported}")
        # Fully-qualified references must not bypass the import boundary.
        references = re.findall(r"\b(?:io|net|com|org)\.[\w.]+", code)
        for reference in references:
            if reference == package:
                continue
            codec_reference = component_codecs and reference == VALUE_CODEC
            adapter_reference = component_registry and reference == CODEC_ADAPTER
            if migration and not codec_reference and not reference.startswith(("net.minecraft.nbt.", FRAMEWORK + ".")):
                errors.append(f"{path}: migration references forbidden type: {reference}")
            if (not migration and not main_mod and not adapter_reference and ".upgrade." in reference
                    and reference.startswith(OWN) and not reference.startswith(FRAMEWORK + ".")):
                errors.append(f"{path}: business code references a migration: {reference}")
        if migration and "implements Step" in code and not STEP.search(str(path)):
            errors.append(f"{path}: step filenames must contain target: V3_Description.java")
        match = STEP.search(str(path))
        if migration and match and not baseline < int(match[1]) <= current:
            errors.append(f"{path}: migration target outside ({baseline}, {current}]")
        target = re.search(r"int\s+target\s*\(\s*\)\s*\{\s*return\s+(\d+)\s*;", code)
        bag_target = re.search(r'KeepSteps\.bag\s*\(\s*[^,]+,\s*(\d+)\s*,', code)
        if migration and match and not any(candidate and candidate[1] == match[1]
                                          for candidate in (target, bag_target)):
            errors.append(f"{path}: filename target must match literal target() or KeepSteps.bag target")

    # Compare every release and master, not just the latest: deleted or renamed shipped steps must also fail.
    for tag in frozen_refs():
        version_path = str(VERSION_PATH)
        released = {relocate(str(name)): path for name, path in java_sources(tag).items()}
        if version_path not in released:
            continue
        version_source = git("show", f"{tag}:{released[version_path]}")
        current = int(re.search(r"\bCURRENT\s*=\s*(\d+)", version_source)[1])
        current_paths = [str(name) for name in sources if STEP.search(str(name))]
        for name in sorted(set(released) | set(current_paths)):
            match = STEP.search(name)
            if "/upgrade/" in name and match and int(match[1]) <= current:
                path = sources.get(Path(name))
                if (name not in released or path is None
                        or path.read_text() != relocate(git("show", f"{tag}:{released[name]}"))):
                    errors.append(f"{name}: migration frozen by {tag if tag.startswith('v') else 'origin/master'}")
    if errors:
        raise SystemExit("\n".join(sorted(set(errors))))
    print("Save upgrade boundaries and released steps: OK")


if __name__ == "__main__":
    main()
