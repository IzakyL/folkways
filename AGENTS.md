# Agent guide

An index of this repository's documentation for coding agents. Read the linked page before acting;
this file does not repeat their content.

## Layout

Keep gameplay in `mods/common/<module>/` and compatible with Java 17. Put Minecraft-specific code in
`mods/minecraft/<version>/<module>/`, loader APIs in `mods/loader/<loader>/<module>/`, and only combination-specific
code in `mods/platform/<platform>/<module>/`. All targets use the same five modules and Starlark runtime.
Do not edit Stonecutter outputs under `gradle/stonecutter/build/`. Declare each source replacement explicitly in
`platformOverrides`. See the [architecture](docs/ARCHITECTURE.md) and [build checks](docs/CONTRIBUTING.md).
The root build targets NeoForge 1.21.1. Check shared changes with `./gradlew --offline check` and
`./gradlew --offline -p mods/platform/forge1201 check`. Follow the [setup commands](docs/CONTRIBUTING.md#development-setup)
to sync the four Fabric targets and NeoForge 26.1.2. Run `check collectJars` with JDK 25 and the
loader wrapper (`mods/loader/fabric/gradlew` or `mods/platform/neoforge2612/gradlew`). Fabric clients
load Elementa, UniversalCraft and Fabric Language Kotlin from their versioned manifests.
Forge and NeoForge use LDLib2 for rendering. Keep panel state and authorization independent of both toolkits.

Use `gradle/platforms.json` for platform metadata shared by Gradle, CI, source checks and Playwright.
All seven Playwright projects collect the same specs grouped by feature in `tests/e2e`. Keep platform-specific probes
and non-default Blockwright manifests in `tests/platforms`. Select a working target with `npm run test:e2e -- --project=neoforge1211` or
`--project=forge1201`. Missing integration profiles must fail visibly.

GameTests and their resources live in `tests/gametest/<suite>/`, with shared fixtures in `tests/gametest/fixtures/`.
Locale catalogs live in `mods/common/*/src/main/resources/assets/*/lang/`. The root `README.md` is the only
documentation page outside `docs/`. Its Chinese counterpart is `docs/README.zh-CN.md`.

## Environment

Worktrees share the heavy dependencies of the main checkout. The reference setup is
[`.codex/environments/environment.toml`](.codex/environments/environment.toml); follow it by hand in other tools.

1. In the main checkout, run `npm ci` and `npm run setup` once, so `node_modules/` and `.blockwright-store/` exist.
   Keep secrets such as live provider keys in the main checkout's `.env` (see `.env.example`).
2. In each new worktree, symlink `node_modules`, `.blockwright-store` and, when it exists, `.env` to the main
   checkout's, keeping any that already exist, then run `npm run setup` to write that worktree's
   `.blockwright/mods.json`. Removing a worktree deletes its git-ignored `tests/out/`, recorded takes included;
   move what you want to keep out first.
3. Never copy `.blockwright/mods.json` between checkouts: it holds absolute paths into the store of the
   checkout that wrote it and breaks once that checkout is removed. Rerun `npm run setup` instead.
4. If the worktree's `package-lock.json` differs from the main checkout's, replace the `node_modules` link with
   a local `npm ci`. Run `npm run setup` for the root manifest. For other manifests, sync the affected
   target as described in [Development setup](docs/CONTRIBUTING.md#development-setup).
5. After setup, keep Gradle `--offline`. The Blockwright MCP server is declared in both `.codex/config.toml` and
   `.mcp.json`; keep them in sync and let them inherit the current worktree rather than pinning the main checkout.

## Where to look

- [README.md](README.md): what the mods do, the mods table and installation.
  Consult for player-facing behavior and which mod owns a feature.
- [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md): the core mechanisms (nodes, controls, facilities), the systems built on
  them, the migration engine and which module owns what. Consult before adding a mechanism or gameplay, or deciding
  which mechanism or module owns a behavior.
- [docs/INTEGRATIONS.md](docs/INTEGRATIONS.md): each third-party integration from the player's side, with supported
  versions and limits. Consult when changing an integration's behavior or version range.
- [docs/CONTRIBUTING.md](docs/CONTRIBUTING.md): bug reports, setup, checks, pull requests, save compatibility and
  conventions.
  - Running checks or GameTests, choosing suites and selecting tests: [Validation](docs/CONTRIBUTING.md#validation).
  - Code style, test placement, translations, patterns and documentation: [Conventions](docs/CONTRIBUTING.md#conventions).
  - Versioning, the upgrade promise and the steps for changing a persisted format:
    [Save compatibility](docs/CONTRIBUTING.md#save-compatibility); how migration steps run is in
    [Persistence](docs/ARCHITECTURE.md#persistence). Consult both before changing anything persisted (NBT, keeps bags,
    attachments, block entities, components).
- [docs/DATAPACKS.md](docs/DATAPACKS.md): the `folkways/` library folder, data-pack registries, tags and config files.
  Consult when changing data-pack formats, shipped tags or config file names.
- [docs/THIRD_PARTY.md](docs/THIRD_PARTY.md): license inventory for bundled code and assets.

Each page except this one and `docs/THIRD_PARTY.md` has a `.zh-CN.md` counterpart.

## Rules

- PRs are squash-merged, so judge migrations and compatibility only against `origin/master`; a format
  changed within a branch or not yet merged gets no migration or legacy code
  ([details](docs/CONTRIBUTING.md#changing-persisted-formats)).
- Update English and Chinese pages together, section by section ([Documentation](docs/CONTRIBUTING.md#documentation)).
- Docs stay at overview level: no detailed reference pages or per-module READMEs
  ([Documentation](docs/CONTRIBUTING.md#documentation)).
- Take UI names from the locale catalogs; keep commands, paths and Java symbols literal
  ([Documentation](docs/CONTRIBUTING.md#documentation)).
- Commit messages follow `type(scope): summary` ([Pull requests](docs/CONTRIBUTING.md#pull-requests)).
