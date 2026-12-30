"""Run the Kilt server probe in a fresh world.

First prepare a standalone Fabric test server with the appropriate Kilt build,
Fabric API, Fabric Language Kotlin and the normal dependencies of all five mods.
The launcher must be in the server directory with an already accepted eula.txt.
Use the normal project setup before running this from the repository root:

    ./gradlew --offline -I "$PWD/tests/kilt/kilt.init.gradle" -p mods/platform/forge1201 collectJars
    python3 tests/kilt/smoke.py forge1201 /path/to/fabric-server-launch.jar

Use neoforge1211 for Minecraft 1.21.1. The probe never writes to the input
server. Supply Java 17 or 21 respectively on PATH.

Test dependencies with Fabric Loader 0.20.1 and Fabric Language Kotlin 1.14.4
    1.20.1  Kilt 20.1.23, Fabric API 0.92.13, Forge LDLib2 2.2.46.b,
            Kotlin for Forge 4.13.0 and Create 6.0.8.
    1.21.1  Kilt 21.1.21, Fabric API 0.116.19, NeoForge LDLib2 2.2.44,
            Create 6.0.10 and BOTH Fabric and NeoForge Sable 2.0.6.

This checks server startup and command handling only. The test variants use
Porting Lib NBT fields. Do not use them in a normal world.
"""
import argparse
from pathlib import Path
import shutil
import subprocess
import tempfile
from threading import Timer


def run(target, launcher):
    base = launcher.parent
    if 'eula=true' not in (base / 'eula.txt').read_text().splitlines():
        raise ValueError("Use a test server with an accepted Minecraft EULA")
    jars = list((Path('mods') / target / 'build/kilt/libs').glob('folkways-*.jar'))
    if len(jars) != 6:
        raise ValueError("Build all five test jars and the Starlark runtime first")
    with tempfile.TemporaryDirectory(prefix='folkways-kilt-') as directory:
        work = Path(directory)
        shutil.copy2(launcher, work)
        for item in ("server.jar", "libraries", "versions", ".fabric/server"):
            source = base / item
            if source.is_dir():
                shutil.copytree(source, work / item)
            elif source.is_file():
                shutil.copy2(source, work)
        mods = work / 'mods'
        mods.mkdir()
        for jar in (base / 'mods').glob('*.jar'):
            if not jar.name.startswith('folkways-'):
                shutil.copy2(jar, mods)
        for jar in jars:
            shutil.copy2(jar, mods)
        shutil.copy2(base / 'eula.txt', work)
        (work / 'server.properties').write_text(
            'server-ip=127.0.0.1\nserver-port=0\nlevel-type=minecraft:flat\n'
            'generator-settings={"biome":"minecraft:plains","layers":[{"block":"minecraft:stone","height":4}]}\n'
        )
        heap = '-Xmx3200M' if target == 'neoforge1211' else '-Xmx2500M'
        process = subprocess.Popen(
            ['java', '-XX:ActiveProcessorCount=4', heap, '-jar', launcher.name, 'nogui'],
            cwd=work, stdin=subprocess.PIPE, stdout=subprocess.PIPE,
            stderr=subprocess.STDOUT, text=True,
        )
        timeout = Timer(300, process.kill)
        timeout.start()
        ready = False
        passed = False
        registered = False
        budget_failures = []
        try:
            for line in process.stdout:
                print(line, end='', flush=True)
                if 'Script exceeded its cumulative JVM allocation limit' in line:
                    budget_failures.append(line.strip())
                if 'Done (' in line and 'For help' in line and not ready:
                    ready = True
                    commands = ['forceload add 0 0', 'help folkways']
                    if target == 'forge1201':
                        commands.extend([
                            'folkways found 1 -60 0',
                            'execute positioned 1.5 -60 0.5 run folkways recruit',
                            'execute if entity @e[type=folkways_vanilla:resident] run say resident-present',
                        ])
                    else:
                        commands.append('execute if loaded 0 -60 0 run say spawn-loaded')
                    process.stdin.write('\n'.join([*commands, 'stop', '']))
                    process.stdin.flush()
                if ready and '/folkways library' in line:
                    registered = True
                if '[Server] resident-present' in line or '[Server] spawn-loaded' in line:
                    passed = True
            process.wait(timeout=30)
        finally:
            timeout.cancel()
            if process.poll() is None:
                process.terminate()
            process.wait(timeout=30)
        if budget_failures:
            raise RuntimeError('\n'.join(budget_failures))
        if process.returncode or not ready or not registered or not passed:
            raise RuntimeError(f'{target} Kilt smoke failed, server exit {process.returncode}')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('target', choices=['forge1201', 'neoforge1211'])
    parser.add_argument('launcher', type=Path)
    args = parser.parse_args()
    run(args.target, args.launcher.resolve(strict=True))
