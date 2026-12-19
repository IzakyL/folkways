# Contributing to Folkways

English · [简体中文](CONTRIBUTING.zh-CN.md)

Bug reports, documentation, translations, building patterns and code are welcome at
[IzakyL/folkways](https://github.com/IzakyL/folkways). For playing the mod see the [README](../README.md); for how the
code fits together see [Architecture](ARCHITECTURE.md).

[Report a bug](#reporting-bugs) · [Set up](#development-setup) ·
[Run checks](#validation) · [Open a pull request](#pull-requests) ·
[Save compatibility](#save-compatibility) · [Conventions](#conventions)

## Reporting bugs

Use the [bug report form](https://github.com/IzakyL/folkways/issues/new?template=bug_report.yml) with reproduction
steps, what you expected and what happened. List Minecraft, NeoForge and LDLib2 versions, every Folkways jar and your
other mods, and attach `logs/latest.log` (plus the `crash-reports/` file after a crash). For resident behaviour, attach
a screenshot of the debug card; see [Investigating residents](../README.md#investigating-residents).

Suggest new capabilities with the
[feature request form](https://github.com/IzakyL/folkways/issues/new?template=feature_request.yml).

## Development setup

You need JDK 21 and Node.js 22.14 or newer; Gradle is the checked-in wrapper. From the repository root:

```sh
npm ci           # locked test dependencies, including the Blockwright SDK
npm run setup    # downloads the fixtures pinned in blockwright.toml
./gradlew build  # the first build resolves dependencies online
```

Rerun setup after changing [`blockwright.toml`](../blockwright.toml), and keep Gradle `--offline` after the first
build. The root build gathers NeoForge jars in `build/libs/`. Each mod is a Gradle project under `mods/neoforge1211/`.
You can also run `./gradlew --offline -p mods/neoforge1211 check collectJars` to use the same NeoForge build
from its platform directory. This puts all five jars in `mods/neoforge1211/build/libs/`.

CI runs on Linux x64. [Blockwright](https://github.com/IzakyL/blockwright) also supports Windows 11 x64 as a
development candidate, where client tests need a logged-in desktop with an OpenGL-capable GPU. Say which platform you
tested on.

For Forge 1.20.1 install JDK 17 alongside JDK 21. Run `python3 mods/forge1201/setup.py` from the
root with Python 3.11+ and curl, then `./gradlew -p mods/forge1201 check collectJars` once.
Use `./gradlew --offline -p mods/forge1201 check collectJars` for subsequent builds. All five jars
are in `mods/forge1201/build/libs/`. Refresh the dependency catalog whenever
[blockwright-forge.toml](../blockwright-forge.toml) changes. A Forge-enabled Blockwright CLI
can also generate it with `blockwright mods sync --config blockwright-forge.toml`.

Put shared code in `mods/common/<module>/src/main/java`. Use Java 17 language and library features and any
Minecraft APIs available on both versions. Isolate version and loader differences in
`mods/neoforge1211/<module>/src/main/java` and `mods/forge1201/<module>/src/main/java`.
Each platform compiles the shared sources directly. Run both Gradle checks below after shared changes.

For both versions, build the Forge-enabled Blockwright development bundle as described in its CONTRIBUTING.md.
Set `BLOCKWRIGHT_ROOT` to that checkout and run `npm run setup:sdk` after each SDK rebuild. This stages the SDK in
`tests/node_modules` in this checkout only. Set `JAVA17_HOME` and `JAVA21_HOME` to the game JDKs. After accepting
the Minecraft EULA, use `xvfb-run -a npm run test:e2e` on headless Linux. Playwright launches one game pair at a
time. Select one platform with `-- --project=forge1201` or `-- --project=neoforge1211`. Pass a spec filename
after `--` to exercise the same case on both. Keep separate worlds.

Write one scenario and one set of assertions in `tests/e2e`. Use the shared pair or dedicated-server harness.
Keep API differences in `tests/platforms`. Explicitly identify absent features such as VS2 or Forge stock commands
when skipping an inapplicable test. `npm run test:sable` also runs the ship variants of shared scenarios on Sable.

### Development previews

Fabric 1.20.1 and 1.21.1 and NeoForge 26.1.2 have separate preview builds in
`mods/<platform>/build/libs/`. Use a new world for each. They share the stock and hauling
scenario, with one colony per dimension and a 64-block registration radius. These builds
do not include the full five-module gameplay or support upgrading an existing colony.
Fabric requires Fabric API. NeoForge 26 uses its own Gradle 9 wrapper and mod ID.

```sh
# JDK 21
./gradlew -p mods/fabric1201 check collectJars
./gradlew -p mods/fabric1211 check collectJars
# JDK 25
JAVA_HOME="$JAVA25_HOME" mods/neoforge2612/gradlew -p mods/neoforge2612 check jar
```

Use `--offline` on subsequent builds. For live checks, build Blockwright with
`npm run build:agents -- --all` in its development bundle workflow, set `BLOCKWRIGHT_ROOT`,
`JAVA17_HOME`, `JAVA21_HOME` and `JAVA25_HOME`, and accept the Minecraft EULA before launching.
Run from the Folkways root. The scenario starts a server twice, verifies exact item identity
and saved orders, recruits a resident and checks both the delivered quantity and the reserve.

```sh
npm run setup:sdk
for platform in fabric1201 fabric1211 neoforge2612; do
    node tests/shared/blockwright-cli.mjs mods sync --config "blockwright-$platform.toml" || exit 1
    npm run test:preview -- "$platform" || exit 1
done
```

Use the Colony Book in the air to found a colony. The founder or an operator can use
it again to view up to 100 pages of inventory snapshots. Left-click a chest or barrel
to register it, or sneak and left-click to remove it. Right-click with a sample stack
in the off hand to set a stock target. Sneak and right-click with an empty off hand to
clear it. Right-click a bed to recruit a resident once per bed head position.

Left-click a crafting table with the book or use `/folkways workshop <pos>`.
Place registered input stores against the table and set a target on the output store.
Residents deliver existing stock first. When supplies run short, they can craft one
batch at a time from unreserved items. Only ordinary shaped and shapeless recipes
without remaining items are eligible. A full batch can exceed the requested count.
Sneak and left-click the table to remove it.

Run `xvfb-run -a node tests/platforms/fabric-book.mjs fabric1201` to exercise the book
in a real client and server. Substitute `fabric1211` or `neoforge2612` for the other builds.
The separate [Kilt server probe](../tests/kilt/smoke.py) uses modified test jars of all
five modules. It only checks startup and commands in a temporary world.

## Validation

Checks that do not launch Minecraft:

```sh
npm run test:unit
npm run typecheck
./gradlew --offline check
./gradlew --offline -p mods/forge1201 check
```

Add or update tests for behavioral changes, preferring a black-box e2e spec for behavior a player can observe. Then
run the GameTests of the mods you touched: `-Psuite` picks a suite (default `core`) and `-Ptests` narrows it by class
name, `Class#method`, registered test name (generated tests included) or `/regex/`:

```sh
./gradlew --offline -Psuite=core -Ptests=PlanLifecycleGameTests runGameTestServer
```

Each mod and each integration has its own suite (`core`, `vanilla`, `create`, `storage-drawers`…);
`tests/gametest/suites.json` lists them with the mods they load, and `save-upgrade` reloads a released save. Run suites
one at a time to bound memory, after accepting the Minecraft EULA in the run directory's `eula.txt`.
`npm run test:airline:shards` runs the Airline suite in parallel servers.

CI runs the build checks, the per-mod GameTests and a real-client smoke test (`.github/workflows/build.yml`).

## Pull requests

1. Make the change in your fork on a focused branch.
2. Follow the conventions below and update the relevant tests and documentation.
3. Run the checks and game suites appropriate to the change.
4. Open a pull request against [IzakyL/folkways](https://github.com/IzakyL/folkways/pulls).
   Explain the problem, resulting behavior and verification. List checks you
   could not run and any remaining limitations.

Pull requests are squash-merged into master. Commit messages follow `type(scope): summary`, for example:

```text
fix(plan): keep rations out of cargo
feat(draft): add a dock pattern
```

## Save compatibility

### Versions

All modules release together as `0.MINOR.PATCH`: PATCH for fixes and small changes, MINOR for new features or
gameplay. There is no extension API stability before 1.0.0, and clients and servers must run the same build.

Save formats are tracked separately by `DataVersion`, one increasing number shared by every module. A pull request
that changes a persisted format bumps it once when it merges.

### Compatibility promise

- Every release and master commit, nightlies included, opens saves from every earlier release and master commit and
  migrates them forward. Unmerged branches and local builds carry no promise, and downgrades are unsupported.
- Keep every data-owning module installed while upgrading: a missing module cannot migrate its data.
- Migration rewrites world NBT only. Commands, data packs, resource packs, config files and patterns must use current
  ids; exported blueprints are normalized when imported.

### Changing persisted formats

Compare only against the format on `origin/master`. Because pull requests are squash-merged, a format written and
changed again within a branch, or a module not yet on master, goes straight to its final shape: no migration step,
fallback, version check or old-format test.

1. Update the writer and reader. Fields that can legitimately be missing stay optional.
2. Increment `DataVersion.CURRENT` once per pull request and add a `Vn_Description` step in the owning module's
   `upgrade` package (see [Persistence](ARCHITECTURE.md#persistence) for how steps run).
3. Load a save written by the current `origin/master` and save it again. Do not commit sample saves or migration
   tests; the `save-upgrade` suite's released fixture is the only exception.
4. Run `./gradlew --offline check` and the affected GameTests.

Steps on master are frozen: fix a mistake with a new version and step; `checkDataUpgrades`, part of `check`, enforces
this. Nothing checks that a format change came with a version bump, so reviews rely on step 3.

## Conventions

### Code and tests

- Match the surrounding naming, comment density and idiom. No tabs or trailing whitespace.
- GameTests and their resources go in `tests/gametest/<suite>/`, shared fixtures in `tests/gametest/fixtures/`.
- Shared TypeScript helpers go in `tests/shared/`; a suite may import from there and `tests/ldlib2/`, but not from
  another suite.
- `tests/promo/` holds promotional footage takes. They are not maintained or validated with gameplay changes.

### Translations and patterns

- Add mod-owned player-facing strings to all four catalogs under `mods/common/<module>/src/main/resources/assets/<namespace>/lang/`:
  `en_us`, `zh_cn`, `zh_hk` and `zh_tw`, using each region's Minecraft terms rather than converting characters.
- Keep text as a `Component` until it reaches the client; `getString()` on the server loses the player's language.
- A pattern's own words (titles, controls, materials, refusals) go in its `lang` dictionary; built-in patterns and
  shared libraries provide all four locales. Missing words fall back to another Chinese locale, then `en_us`.
- In a pattern, expected refusals use `reject("error.key", ...)`, translated arguments use `translated("key")`, and
  script diagnostics use `fail(...)`.

### Documentation

Update English and Chinese pages together, section by section. Use the game's locale catalogs for UI names and keep
commands, paths and Java symbols literal. Where a concept is one type, show it as simplified code.

Documentation stays at the overview level, and each topic is covered on one page that the others link to: the READMEs,
architecture overview, this guide, integrations page and data pack guide. Do not add detailed reference pages or
per-module READMEs. Pages other than the root `README.md`, including the Chinese README, live in `docs/`.
`docs/THIRD_PARTY.md` is a license inventory and `AGENTS.md` an index for coding agents; both stay in English only.
