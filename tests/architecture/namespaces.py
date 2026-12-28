#!/usr/bin/env python3
"""Check module resource namespaces and the translation keys referenced by production code."""

import argparse
import json
import re
from pathlib import Path

from source_tree import PLATFORMS, java_sources


def check(platform):
    errors = []
    catalogs = {}
    resource_roots = [*Path("mods/common").glob("*/src/main/resources"),
                      *Path("tests/gametest").glob("*/resources"),
                      *Path("tests/gametest").glob("fixtures/*/resources")]
    vanilla_resources = Path("mods/common/vanilla/src/main/resources")
    for path in vanilla_resources.rglob("folkways_core"):
        if path.is_dir() and path.parent.name in {"assets", "data"}:
            errors.append(f"{path}: Vanilla resources must use folkways_vanilla")
    for locale in ("en_us", "zh_cn", "zh_hk", "zh_tw"):
        words = {}
        for path in Path("mods/common").glob(f"*/src/main/resources/assets/*/lang/{locale}.json"):
            for key, value in json.loads(path.read_text()).items():
                if key in words:
                    errors.append(f"{path}: duplicate translation {key}")
                derived = re.search(r"\.(folkways_\w+)\.", key)
                ponder = re.match(r"(folkways_\w+)\.ponder\.", key)
                owner = derived[1] if derived else ponder[1] if ponder else None
                if owner is not None and owner != path.parts[-3]:
                    errors.append(f"{path}: translation subject belongs to {owner}: {key}")
                words[key] = value
        catalogs[locale] = words
    for locale, words in catalogs.items():
        for key in catalogs["en_us"].keys() ^ words.keys():
            errors.append(f"{locale}: translation key set differs: {key}")
    sources = {path: path.read_text() for path in java_sources(platform=platform).values()}
    constants = {}
    for path, source in sources.items():
        for name, value in re.findall(r'String\s+(\w+)\s*=\s*"([a-z0-9_]+)"', source):
            constants[path.stem + "." + name] = value
    for path, source in sources.items():
        if "upgrade" in path.parts:
            continue
        # Recognize both the platform factory and direct game calls in registry declarations.
        source = source.replace("new ResourceLocation(", "ResourceLocation.fromNamespaceAndPath(")
        source = source.replace("PlatformIds.of(", "ResourceLocation.fromNamespaceAndPath(")
        # Shared trait and immigration registries deliberately use the folkways data-pack library paths.
        namespace_source = source.replace('ResourceLocation.fromNamespaceAndPath("folkways", "trait")', "") \
            if path.name == "Traits.java" else source
        if path.name == "ImmigrationTier.java":
            namespace_source = source.replace('ResourceLocation.fromNamespaceAndPath("folkways", "immigration")', "")
        if re.search(r'fromNamespaceAndPath\(\s*"folkways"|"folkways:', namespace_source):
            errors.append(f"{path}: old content namespace outside migrations")
        refusal = re.search(r'enum\s+(\w+)\s+implements\s+RefusalKind(?:\.Named)?\s*\{(.*?);', source, re.S)
        if refusal:
            prefix = re.search(r'"(folkways\.refusal\.[a-z_]+\.)"', source)
            prefix = prefix[1] if prefix else "folkways.refusal." + refusal[1].removesuffix("Refusal").lower() + "."
            for name in re.findall(r'(?:^|,)\s*([A-Z][A-Z0-9_]+)', refusal[2]):
                if prefix + name.lower() not in catalogs["en_us"]:
                    errors.append(f"{path}: missing refusal translation {prefix + name.lower()}")
        for expression in re.findall(r'new Perk\(\s*("[^"]+"|[\w.]+)', source):
            perk = expression.strip('"') if expression.startswith('"') else constants.get(
                expression, constants.get(path.stem + "." + expression))
            if perk is not None:
                for suffix in ("", ".desc"):
                    if "folkways.perk." + perk + suffix not in catalogs["en_us"]:
                        errors.append(f"{path}: missing perk translation {perk + suffix}")
        # Custom options can use fallbacks; owned literal keys and finite enum/perk subjects must exist.
        literals = re.findall(r'(?:translatable|new Notice|Notice\.of|Notice\.text)\(\s*"([\w.]+)"\s*[,)]', source)
        for key in literals:
            if key.startswith("folkways.") and key not in catalogs["en_us"]:
                errors.append(f"{path}: missing translation {key}")
        for registry in re.findall(r'createRegistryKey\(\s*ResourceLocation.fromNamespaceAndPath\(\s*"(folkways_\w+)"\s*,\s*"([^"]+)"', source):
            namespace, kind = registry
            for root in resource_roots:
                for obsolete in root.glob(f"data/*/folkways/{kind}"):
                    errors.append(f"{obsolete}: registry directory must use {namespace}/{kind}")
    for root in resource_roots:
        for path in root.glob("*/folkways"):
            errors.append(f"{path}: legacy namespace directory")
    if errors:
        raise SystemExit("\n".join(sorted(set(errors))))
    print(f"{platform} content namespaces and four translation catalogs: OK ({len(catalogs['en_us'])} keys each)")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--platform", choices=PLATFORMS)
    selected = parser.parse_args().platform
    for platform in ([selected] if selected else PLATFORMS):
        check(platform)
