# Contributing to Folkways

English · [简体中文](CONTRIBUTING.zh-CN.md)

Bug reports, documentation, translations, building patterns and code contributions
are welcome at [IzakyL/folkways](https://github.com/IzakyL/folkways).
For installing and playing the mod, start with the [README](../README.md); for how the code fits together, see
[Architecture](ARCHITECTURE.md).

[Report a bug](#reporting-bugs) · [Set up](#development-setup) ·
[Run checks](#validation) · [Open a pull request](#pull-requests) ·
[Save compatibility](#save-compatibility) · [Conventions](#conventions)

## Reporting bugs

Use the [bug report form](https://github.com/IzakyL/folkways/issues/new?template=bug_report.yml)
and include what you did, what you expected, what happened, and reproduction steps.
List Minecraft, NeoForge and LDLib2 versions, every installed Folkways jar and
its version, and your other mods. Attach `logs/latest.log` and the crash report
from `crash-reports/` if the game crashed.
For resident behaviour problems, turn on **Debug logs**, look at the resident or block
involved and attach a screenshot of its debug card; see [Investigating residents](../README.md#investigating-residents).

For new capabilities, use the
[feature request form](https://github.com/IzakyL/folkways/issues/new?template=feature_request.yml)
and explain the expected behavior, use case and alternatives you considered.

## Development setup

You need JDK 21 and Node.js 22.14 or newer; Gradle comes as the checked-in wrapper (`gradlew.bat` on Windows).
From the repository root:

```sh
npm ci           # locked test dependencies, including the Blockwright SDK
npm run setup    # downloads the fixtures pinned in blockwright.toml
./gradlew build  # the first build resolves dependencies online
```

Run setup before the first Gradle invocation and again after changing [`blockwright.toml`](../blockwright.toml).
After the first build, keep Gradle `--offline`. The build gathers the mod jars in `build/libs/`; each mod is a Gradle
project under `mods/` (see [Mods](../README.md#mods)).

CI runs on Linux x64. [Blockwright](https://github.com/IzakyL/blockwright) also supports Windows 11 x64 as a
development candidate; client tests there need a logged-in desktop with an OpenGL-capable GPU. Say which platform
you tested on.

## Validation

Start with checks that do not launch Minecraft:

```sh
npm run test:unit
npm run typecheck
./gradlew check
```

Add or update tests for behavioral changes, preferring a black-box e2e spec for behavior a player can observe.
Then run the GameTests of the mods you touched. Choose a suite with `-Psuite` (default `core`) and narrow it with
`-Ptests`, which takes class names, `Class#method` or `/regex/`:

```sh
./gradlew --offline -Psuite=core -Ptests=PlanLifecycleGameTests runGameTestServer
```

There is a suite for each mod (`core`, `vanilla`, `assistant`, `airline`) and one or more for each
integration, named after it (`create`, `cookery`, `tacz`, `ae2`, `storage-drawers`…); `tests/gametest/suites.json`
lists them all with the mods they load. Use `-Psuite=vanilla-no-create -Ptests=VanillaDropPodGameTests` to
check drop pods without Create; the regular `vanilla` suite also loads Create for railway tests.
`save-upgrade` reloads a released save (see
[Save compatibility](#save-compatibility)). Run suites one at a time to bound memory, and accept the Minecraft EULA
in the run directory's `eula.txt` first. `npm run test:airline:shards` runs the Airline suite in parallel servers.

CI runs the build checks, the per-mod GameTests and a real-client smoke test, not every client suite; see
`.github/workflows/build.yml`.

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

### How migration works

Core's `base.persist.upgrade` upgrades raw NBT before any reader sees it. Each module with world data registers
steps from its own `upgrade` package:

```java
interface Step {                 // e.g. core/upgrade/V5_Facilities
    int target();                // the DataVersion it upgrades to
    Surface surface();           // COLONY_REGISTRY | CROP_CARE | ENTITY | BLOCK_ENTITY
    void apply(CompoundTag raw); // raw NBT, literal keys
}
```

Renamed registry ids use NeoForge aliases, and item components are normalized by their codecs. Data without a version
stamp is treated as current, so commands and templates are never migrated by accident.

### Changing persisted formats

Compare only against the format on `origin/master`. Because pull requests are squash-merged, a format written and
changed again within a branch, or a module not yet on master, goes straight to its final shape: no migration step,
fallback, version check or old-format test.

1. Update the writer and reader. Fields that can legitimately be missing stay optional.
2. Increment `DataVersion.CURRENT` once per pull request and add a `Vn_Description` step in the owning module's
   `upgrade` package.
3. Load a save written by the current `origin/master` and save it again. Do not commit sample saves or migration
   tests; the `save-upgrade` suite's released fixture is the only exception.
4. Run `./gradlew --offline check` and the affected GameTests.

Steps on master are frozen: fix a mistake with a new version and step; `checkDataUpgrades`, part of `check`, enforces
this. Nothing checks that a format change came with a version bump, so reviews rely on step 3.

## Conventions

### Mod layout

- **Core holds the engine**: every mechanism in [Architecture](ARCHITECTURE.md), plus every third-party adapter under
  `core.shell.<mod>`. Adapters answer *how* (ports, controls, how a weapon fires) and never register trades, zones or
  work.
- **Vanilla holds resident gameplay**: trades, work, prefab facilities, built-in patterns and district kinds, and the
  gameplay half of each integration under `vanilla.<mod>`, loaded only when the target mod is.
- An adapter lives on the layer of the thing it adapts. Core cannot depend on Vanilla, so adapters for human
  residents stay in Vanilla; golems have no needs and live in Core. AE2 and RS2 are an exception and live entirely
  in Core.
- Only independent gameplay gets its own mod (Airline, Assistant). Integrations are optional dependencies; Core checks
  their versions at startup and disables an unsupported one.

### Facilities

- New gameplay is a facility: it reads and writes the world through controls, gets work done by submitting nodes and
  affects other systems through contributions (see [Architecture](ARCHITECTURE.md#facilities)).
- Facility state is the world. A failed routine is resubmitted and replans from fresh readings; contributions are
  rebuilt, never saved.
- Lanes come only from facilities, never from block layout, and control writes belong to routine runs.
- A player-defined facility's gameplay decisions live in its Starlark script. Keep arithmetic too slow for Starlark
  in Java builtins, and pass world data to scripts as readings taken on the main thread.

### Code and tests

- Match the surrounding naming, comment density and idiom. No tabs or trailing whitespace.
- GameTests and their resources go in `tests/gametest/<suite>/`, shared fixtures in `tests/gametest/fixtures/`.
- Shared TypeScript helpers go in `tests/shared/`; a suite may import from there and `tests/ldlib2/`, but not from
  another suite.
- `tests/promo/` holds promotional footage takes. They are not maintained or validated with gameplay changes.

### Translations and patterns

- Add mod-owned player-facing strings to all four catalogs under `mods/<dir>/src/main/resources/assets/<namespace>/lang/`:
  `en_us`, `zh_cn`, `zh_hk` and `zh_tw`, using each region's Minecraft terms rather than converting characters.
- Keep text as a `Component` until it reaches the client; `getString()` on the server loses the player's language.
- A pattern's own words (titles, controls, materials, refusals) go in its `lang` dictionary; built-in patterns and
  shared libraries provide all four locales. Missing words fall back to another Chinese locale, then `en_us`.
- In a pattern, expected refusals use `reject("error.key", ...)`, translated arguments use `translated("key")`, and
  script diagnostics use `fail(...)`.

### Documentation

Update English and Chinese pages together, section by section. Use the game's locale catalogs for UI names and keep
commands, paths and Java symbols literal. Where a concept is one type, show it as simplified code.

Documentation stays at the overview level: the READMEs, architecture overview, this guide, integrations page and
data pack guide. Do not add detailed reference pages or per-module READMEs. Pages other than the root `README.md`
live in `docs/`. `docs/THIRD_PARTY.md` is a license inventory and `AGENTS.md` an index for coding agents; both stay
in English only.
