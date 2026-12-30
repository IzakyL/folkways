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
steps, what you expected and what happened. List Minecraft, loader and UI library versions, every Folkways jar and your
other mods, and attach `logs/latest.log` (plus the `crash-reports/` file after a crash). For resident behaviour, attach
a screenshot of the debug card: turn on **Debug logs** on the **Settings** page and look at a resident or registered block
within 32 blocks. Hold Alt and scroll to page through the card. Work interruptions and failures also appear in chat.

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
build. The root build gathers NeoForge jars in `build/libs/`. Each mod is a Gradle project under `mods/platform/neoforge1211/`.
You can also run `./gradlew --offline -p mods/platform/neoforge1211 check collectJars` to use the same NeoForge build
from its platform directory. This puts all five jars in `mods/platform/neoforge1211/build/libs/`.

CI runs on Linux x64. [Blockwright](https://github.com/IzakyL/blockwright) also supports Windows 11 x64 as a
development candidate, where client tests need a logged-in desktop with an OpenGL-capable GPU. Say which platform you
tested on.

For Forge 1.20.1 install JDK 17 alongside JDK 21. Run `python3 mods/platform/forge1201/setup.py` from the
root with Python 3.11+ and curl, then `./gradlew -p mods/platform/forge1201 check collectJars` once.
Use `./gradlew --offline -p mods/platform/forge1201 check collectJars` for subsequent builds. All five jars
are in `mods/platform/forge1201/build/libs/`. Refresh the dependency catalog whenever
[tests/platforms/forge1201/blockwright.toml](../tests/platforms/forge1201/blockwright.toml) changes. A Forge-enabled Blockwright CLI
can also generate it with `blockwright mods sync --config tests/platforms/forge1201/blockwright.toml`.

Follow the [source layout](ARCHITECTURE.md). Keep common sources compatible with Java 17.
After shared changes, check NeoForge 1.21.1, Forge 1.20.1 and all four Fabric targets.
`npm ci` installs a Blockwright that runs all seven targets. To test against an unreleased Blockwright,
follow “Versioned development agents” in Blockwright's `CONTRIBUTING.md`. In that checkout run `npm run build:native`, `npm run build:agents -- --all`
and `npm run build:dev` in order. Set `BLOCKWRIGHT_ROOT` to that checkout and run `npm run setup:sdk`
in Folkways after each SDK build. This stages the development SDK in this checkout's `tests/node_modules`.

Set `JAVA17_HOME`, `JAVA21_HOME` and `JAVA25_HOME` for Minecraft 1.20.1, 1.21.x and 26.x respectively.
Keep `JAVA_HOME` on JDK 21 for the root wrapper. The Fabric and NeoForge 26 wrappers run on JDK 25.
Omit `--offline` on the first run to fetch dependencies. Repeat the sync for a target after editing its manifest.

[The platform catalog](../gradle/platforms.json) maps each target to its loader, Minecraft version, Gradle wrapper,
build JDK and Blockwright config. The game entry records its runtime Java version and data formats.
NeoForge 1.21.1 uses the root config. Other targets keep their configs under `tests/platforms/<target>/`.
Blockwright writes the dependency catalog beside each config under `.blockwright/`. All targets share the
checkout's `.blockwright-store/`.

```sh
./gradlew --offline -p gradle/stonecutter check
for target in fabric1201 fabric1211 fabric12111 fabric2641 neoforge2612; do
  node tests/shared/blockwright-cli.mjs mods sync --config "tests/platforms/$target/blockwright.toml"
done
for target in fabric1201 fabric1211 fabric12111 fabric2641; do
  JAVA_HOME="$JAVA25_HOME" mods/loader/fabric/gradlew --offline -p "mods/platform/$target" check collectJars
done
JAVA_HOME="$JAVA25_HOME" mods/platform/neoforge2612/gradlew --offline -p mods/platform/neoforge2612 check collectJars
```

A successful build puts five jars in `mods/platform/<target>/build/libs/`. Fabric Core bundles the Taffy layout engine.
`mods sync` downloads Elementa 787, UniversalCraft 555 and Fabric Language Kotlin 1.14.4 from the manifest. Use the
UniversalCraft artifact matching the game, including `1.21` for 1.21.1 and `26.4` for 26.4.1.
Elementa and UniversalCraft load only on clients. Vanilla needs GeckoLib 4 on 1.20.1 and 1.21.1, and GeckoLib 5 on
1.21.11 and 26.4.1. Fabric 1.21.11 and 26.4.1 omit the Lessons page because Ponder has no matching builds.
The `ports` entries in [the integration source list](../gradle/integrations.json) identify which ports compile
each group of sources. Before running an integration test, check the dependencies and profiles in the matching
`tests/platforms/<target>/blockwright.toml` as well.

For a quick check during porting, these tasks cover source selection, preprocessing and resource packaging.
Run `check collectJars` above to compile and test the full source set.

```sh
for target in fabric12111 fabric2641; do
  JAVA_HOME="$JAVA25_HOME" mods/loader/fabric/gradlew --offline -p "mods/platform/$target" checkSourceLayout processResources
done
```

Playwright collects the same specs for all seven projects. Run `npm run test:e2e -- --list` to check discovery.
Without a project flag the run includes all seven targets.
Keep separate worlds. Fabric 26.4.1 needs Vulkan.
Set `JAVA21_HOME` for the Fabric 1.20.1 `storage_createStorage` server test because Refabricated uses Java 21.

After accepting the Minecraft EULA, run `npm run test:e2e -- --project=neoforge1211`. Linux clients
run offscreen and need no display. Use `--project=forge1201` for Forge. When using GeckoLib 5 for resident models on NeoForge 26.1.2,
Fabric 1.21.11 or Fabric 26.4.1, install it on both sides.
Run the timber well and colony founding checks together with this command.

```sh
npm run test:e2e -- --project=fabric1201 --project=fabric1211 --project=neoforge2612 \
  server-integrations.spec.ts colony-charter-blackbox.spec.ts -g "packaged timber well|a player founds"
```

Run the panel smoke test across all seven targets with the command below. It covers founding, switching
and dissolving colonies. Run Stonecutter checks and platform builds in sequence because they share generated sources.

```sh
npm run test:e2e -- colony-charter-blackbox.spec.ts -g "a player founds" --workers=1
```

The Fabric manifests define isolated recipe browser profiles where a compatible artifact exists.
Requesting a missing profile fails at launch.

Group specs by feature under `tests/e2e/`. Write one scenario and one set of assertions for all targets.
Use the shared pair or dedicated-server harness. Keep API differences in `tests/platforms`. Explicitly identify absent features such as VS2 or Forge stock commands
when skipping an inapplicable test. `npm run test:sable` also runs the ship variants of shared scenarios on Sable.
It defaults to NeoForge 1.21.1. Run `FW_PLATFORM=fabric1211 npm run test:sable` for Fabric 1.21.1.

## Validation

Checks that do not launch Minecraft:

```sh
npm run test:unit
npm run typecheck
./gradlew --offline check
./gradlew --offline -p mods/platform/forge1201 check
```

Add or update tests for behavioral changes, preferring a black-box e2e spec for behavior a player can observe. Then
run the GameTests of the mods you touched: `-Psuite` picks a suite (default `core`) and `-Ptests` narrows it by class
name, `Class#method`, registered test name (generated tests included) or `/regex/`:

```sh
./gradlew --offline -Psuite=core -Ptests=PlanLifecycleGameTests runGameTestServer
```

Each mod and each integration has its own suite (`core`, `vanilla`, `create`, `storage-drawers`…);
`tests/gametest/suites.json` lists them with the mods they load, and `save-upgrade` reloads a released save.
Accept the Minecraft EULA in the run directory's `eula.txt` first.
`npm run test:airline:shards` runs the Airline suite in parallel servers.

CI builds and checks every platform, and runs the per-mod GameTests and a real-client smoke test on NeoForge 1.21.1
(`.github/workflows/build.yml`).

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
- `tests/promo/` holds promotional footage takes grouped by subject, with shared helpers in `kit/`. They
  are not maintained or validated with gameplay changes.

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
