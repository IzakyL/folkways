"""Resolve the Forge build classpath without a local Blockwright development bundle."""

import hashlib
import json
import os
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
import subprocess
import tempfile
import tomllib
from urllib.parse import urlsplit


ROOT = Path(__file__).resolve().parents[3]
STORE = Path(os.environ.get("BLOCKWRIGHT_STORE", ROOT / ".blockwright-store")).absolute()
PLATFORMS = json.loads((ROOT / "gradle/platforms.json").read_text())
CONFIG = ROOT / PLATFORMS["targets"]["forge1201"]["config"]
CATALOG = CONFIG.parent / ".blockwright/forge/mods.json"


def matches(path, expected):
    if not path.is_file():
        return False
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha512").hexdigest() == expected


def resolve(entry):
    name, mod = entry
    digest = mod["sha512"]
    url = mod["url"]
    jar = Path(urlsplit(url).path).name
    if len(digest) != 128 or not all(c in "0123456789abcdef" for c in digest) or not jar.endswith(".jar"):
        raise ValueError(f"Invalid Forge dependency for {name}")
    target = STORE / "cache" / f"sha512-{digest}" / jar
    if not matches(target, digest):
        target.parent.mkdir(parents=True, exist_ok=True)
        with tempfile.TemporaryDirectory(dir=target.parent) as folder:
            download = Path(folder) / jar
            subprocess.run([
                "curl", "--fail", "--silent", "--show-error", "--location", "--retry", "3",
                "--proto", "=https", "--output", str(download), url,
            ], check=True)
            if not matches(download, digest):
                raise ValueError(f"SHA-512 mismatch for {name}")
            download.replace(target)
    return name, [str(target)]


def main():
    with CONFIG.open("rb") as source:
        mods = tomllib.load(source)["mods"]
    # Local Folkways jars are produced by this build. Only the remote inputs belong in the catalog.
    with ThreadPoolExecutor(max_workers=4) as workers:
        catalog = dict(workers.map(resolve, ((key, mod) for key, mod in mods.items() if "url" in mod)))
    CATALOG.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.NamedTemporaryFile("w", dir=CATALOG.parent, delete=False) as output:
        json.dump(catalog, output, indent=2, sort_keys=True)
        output.write("\n")
    Path(output.name).replace(CATALOG)
    print(f"Verified {len(catalog)} Forge dependencies in {STORE}")


if __name__ == "__main__":
    main()
