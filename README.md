# Folkways

[![License][badge-license]](LICENSE)
[![Last commit][badge-last-commit]](https://github.com/IzakyL/folkways/releases/tag/nightly)
[![Last release][badge-last-release]](https://github.com/IzakyL/folkways/releases?q=-tag%3Anightly)
[![Discord][badge-discord]](https://discord.gg/n5T4x3mk9q)
[![KOOK][badge-kook]](https://kook.vip/5RTovu)

English · [简体中文](docs/README.zh-CN.md)

Folkways is a colony mod for **NeoForge 1.21.1** and **Forge 1.20.1**. Found a colony,
mark its blocks and work areas, and rank each resident's trades. The colony plans
what to fetch, make, haul and build to keep the settlement running.

**Forge 1.20.1** — All five mods target Java 17 and Forge 47.4.10.
Use matching Core and Vanilla jars with LDLib2 Forge 2.2.46.b and Kotlin for Forge 4.13.0.
Airline requires Create 6.0.8. Assistant and Talk are optional. Start a fresh world and keep
your NeoForge saves separate. The installation table below describes NeoForge.
See [Forge development setup](docs/CONTRIBUTING.md#development-setup) and
[integration versions](docs/INTEGRATIONS.md).

On Forge, use the Colony Book in the air to found a colony, then use it again to open the panel.
Left-click a chest or barrel to register it. Hold a stack in your off hand and use the book on
a registered container to set its target. Use the book on a bed to recruit a resident.

**Pre-release:** saves, data pack formats and the Java API may change between
versions. Back up your world before trying a nightly build.

[Mods](#mods) · [Installation](#installation) · [Getting started](#getting-started) ·
[Integrations](docs/INTEGRATIONS.md) · [Contributing](docs/CONTRIBUTING.md)

## What it does

- **Mark the colony's blocks.** Left-click chests, beds and workstations with the Colony Book to take them into the colony.
- **Rank trades, then let residents plan.** Set priorities on **Workforce**; the colony chooses tasks, supplies and
  the order of work.
- **Settle things once for many.** File residents and facilities in nested groups. Equipment, working hours, threat
  response, trades and who may use what can be set for the whole colony, a group or one resident, the nearest winning.
  Changes wait until you save them, after a look at what they do.
- **Lay out work areas.** Frame fields, pens and fisheries, choose crops and herd sizes, and draw patrol routes.
- **Keep chests stocked.** Set an item and a target amount; residents craft, smelt, harvest or haul until it is met.
- **Build from drawings.** Pick patterns for roads, bridges, walls, docks, mines, railways and more; builders clear
  the site and use the colony's stores.
- **Paint districts.** Paint residential, farm, forestry, road and wall districts; residents plan and build their
  streets and lots.
- **Care for residents.** Keep working hours flexible or drag a time range on a 24-hour timeline.
  Residents eat at tables and sleep in their own beds.
  They grow better at their trades. Mood, rooms and friendships nudge how fast they work.
- **Equip and defend.** Choose who fights and who flees the threats reported to the colony.
  Staff patrol routes and sentry posts, or command residents and golems directly.
- **Protect and restore buildings.** Damage-control areas put out fires and replace lost blocks from colony stores.
- **Talk and ask.** With Talk, residents chat about what happened to them; with Assistant, an AI agent powered by a
  large language model (LLM) can answer questions about the colony and adjust settings ([details](docs/INTEGRATIONS.md#ai-agent)).

## Mods

All seven targets share gameplay in `mods/common/` and select [game and loader adapters](docs/ARCHITECTURE.md).

| Loader and Minecraft version | Current status |
| --- | --- |
| NeoForge 1.21.1 | Reference build. Follow the installation instructions below. |
| Forge 1.20.1 | Builds all five mods. See the Forge dependencies above. |
| Fabric 1.20.1, 1.21.1, 1.21.11 and 26.4.1 | Development builds. All four use Elementa for client screens. |
| NeoForge 26.1.2 | Development build. All five mods build. The timber well and colony founding tests passed. |

Fabric clients need Elementa 787, UniversalCraft 555 for the corresponding Minecraft version and Fabric Language
Kotlin 1.14.4. Vanilla requires GeckoLib 4 on 1.20.1 and 1.21.1, and GeckoLib 5 on 1.21.11 and 26.4.1.
The matching `blockwright-fabric*.toml` lists download links. Fabric 1.21.11 and 26.4.1
omit the Lessons page because Ponder has no matching builds.

Integration availability varies by version. See [development setup and test coverage](docs/CONTRIBUTING.md#development-setup)
before trying the Fabric builds.

Every extension requires Core. Airline also requires Vanilla.

| Mod                | Module           | Also requires                                   | What it does                                                                                                                                                   |
| ------------------ | ---------------- | ----------------------------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Folkways Core      | `core`           | —                                               | The colony engine: residents who plan their own work, their pathfinding, the Colony Book and panel, stores, direct commands and squads, construction and blueprints    |
| Folkways Vanilla   | `vanilla`        | Core                                            | Residents and their trades among vanilla blocks: farming, herding, fishing, crafting, hauling; built-in building patterns; weapons, equipment and patrols      |
| Folkways Airline   | `airline`        | Core, Vanilla, Create 6.0.10–6.0.x, Sable 2.0.6 | Airport patterns, surveys, towers, runways, helipads, taxiways and stands, including moving airports on Sable structures                                      |
| Folkways Assistant | `assistant`      | Core; install on both client and server         | An AI agent powered by a large language model (LLM) that checks colony status, answers questions and proposes changes                                          |
| Folkways Talk      | `talk`           | Core; install on both client and server         | Resident conversations grounded in colony life                                                                                                                 |
| [Lootr and When Dungeons Arise](docs/INTEGRATIONS.md#lootr) | External mods | Core | Use **Loot area** in a bandit village to collect the ordering player’s personal loot and mine spawners |

In Core's overhead view, giving a new order to a whole squad keeps its ID. Ordering a subset of the squad or
a mix of units forms a new squad from the selected members. Clearing the selection or closing the card
leaves the squad intact. To release the members, select the whole squad and choose **Disband squad** on its card.

You can select the whole squad and give one order. Members move, patrol and attack independently without
waiting to regroup. If one member gets stuck, the others keep going.

**Follow** keeps the selected residents around you as you travel. They fight back when attacked, then catch up, and wait
in place while you are dead, offline or in another dimension. Right-click the button to pick another player, a resident
or a vehicle for them to follow. Pressing Ctrl+0 also has the selection follow you. Any new order replaces
the current one.

To loot an area, select a squad, choose **Loot area** and click two opposite corners of the area
you want to loot. Squad members divide up the targets in loaded chunks, giving monster spawners priority
over containers. Each member checks for a way in and out before setting off and puts loot in their
own pack, on top of matching stacks first. They skip trial spawners, colony property,
protected blocks and containers they cannot access. Once all packs are full, the squad stops collecting items
but still mines the remaining spawners. The squad card then reports that all packs are full.

Third-party integrations are built into Core and Vanilla; see [Integrations](docs/INTEGRATIONS.md). When upgrading
from builds that shipped them as separate jars, remove the old `folkways-golems-*.jar`, `folkways-epicfight-*.jar`,
`folkways-carving-*.jar`, `folkways-chiselsandbits-*.jar`, `folkways-cookery-*.jar`, `folkways-carts-*.jar`,
`folkways-firearms-*.jar` and `folkways-create-*.jar`.

With Create on NeoForge 1.21.1, Vanilla also adds [drop pods](docs/INTEGRATIONS.md#drop-pods). For a custom
[shipboard machine](docs/INTEGRATIONS.md#shipboard-machinery) or vehicle, tell the AI agent what you want
residents to do. The agent can define a facility with those operations on its card.

## Installation

Get pre-release jars from the upstream
[nightly build](https://github.com/IzakyL/folkways/releases/tag/nightly).
[Versioned releases](https://github.com/IzakyL/folkways/releases?q=-tag%3Anightly)
are listed separately from nightly builds.

| Requirement                              | Version                             |
| ---------------------------------------- | ----------------------------------- |
| Minecraft                                | 1.21.1                              |
| [NeoForge](https://neoforged.net/)       | 21.1.233 or newer                   |
| [LDLib2](https://modrinth.com/mod/ldlib) | 2.2.37 or newer; install separately |

Install **Core and Vanilla**, then add Airline, Assistant or Talk if you want them.
**All Folkways jars must come from the same build.** Ponder, Flywheel and the Starlark interpreter are bundled in
Core.

## Getting started

1. Craft a **Colony Book** from one book.
2. Right-click to open the colony panel and select **New Colony**.
3. Left-click chests, beds and workstations with the book to take them into the colony.
4. In Survival, stock food in a registered chest and leave a registered bed free. Newcomers arrive over time; click
   **Admit one** on **Overview**. The page lists any unmet requirements.
5. Sneak and scroll to switch between selecting objects, selecting an area and drawing a path. To select an area,
   left-click two opposite corners, then right-click and choose **Farm** to open its card.
   Set **Bone meal per day** to let farmers fertilize growing crops, up to a daily limit for that plot.
6. Press **V** for the view from above, where the book's tools are grouped by purpose. **Tab** switches between
   **Build** (settings and construction) and **Control** (commanding residents and facilities). Selecting a world
   object centres the camera on its card's subject. Scroll to move the camera toward or away from the pointer
   (or the selected subject), and continue scrolling out into the zoom bar's **Tabletop** and **Map** views.
   Middle-drag pans the view and Alt-middle-drag orbits the focus in 3D.
   In **Control**, hover over a facility marker to see a summary. Click the marker or the facility to open a menu
   with details and controls. Hover over or click a row marked › to open its submenu. Click an option to apply it
   immediately, or press Esc to dismiss just the submenu. Hover over the menu title or its status light to see
   switch readings and the current or most recent action.
   You can keep several menus open. If a new menu would cover another, the older one
   closes automatically. Click the marker again to close a menu, or press Esc to close the most recent one.
   Edge markers point to off-screen facilities with warnings or open menus. Opening a menu also shows the
   facility's position markers. When a control asks for a position, pick it directly in the world;
   hold Shift to queue several, and the facility visits them in order. Pick an earlier one again to patrol the loop.

The panel's **Lessons** tab holds in-game tutorials for each system.

### Investigating residents

Turn on **Debug logs** on the **Settings** page to have work interruptions and failures reported in chat, with
planning status every 10 seconds. While it is on, look at a resident or a registered block within 32 blocks to show
a debug card at the right edge of the screen; hold Alt and scroll to page through it.

- **Residents**: standing and work stage, queued work and why it has not started, urges, what they carry and
  reserve, and recent events. Numbered lines lead to where they go next.
- **Registered blocks**: the store's record state and how it differs from the real contents, reservations, and the
  work planned there with its residents.

Nearby registered stores are outlined by how current the colony's record is: green read, yellow due for update, grey
not yet read, blue unloaded, red unsupported; a red corner mark means the record and the contents differ. The nearby
waypoint graph is drawn too. Only you see this, and disconnecting turns it off.

## More documentation

- [Integrations](docs/INTEGRATIONS.md): about thirty supported mods, plus Assistant and Talk.
- [Data packs](docs/DATAPACKS.md): the `folkways/` library folder, data-pack registries, tags and config files.
- [Contributing](docs/CONTRIBUTING.md): building from source ([development setup](docs/CONTRIBUTING.md#development-setup)),
  checks and pull requests.

[Report bugs](https://github.com/IzakyL/folkways/issues/new?template=bug_report.yml)
or [request features](https://github.com/IzakyL/folkways/issues/new?template=feature_request.yml)
upstream. Join [Discord](https://discord.gg/n5T4x3mk9q) or [KOOK](https://kook.vip/5RTovu)
for community discussion.

## License

Folkways is released under the [MIT License](LICENSE). Bundled [Starlark](https://github.com/bazelbuild/starlark) is
Apache-2.0 licensed; [Ponder](https://github.com/Creators-of-Create/Ponder) and
[Flywheel](https://github.com/Engine-Room/Flywheel) are MIT licensed. Their license texts ship under
`META-INF/licenses/` in the relevant jar.

The Wine Fox models prepared under `tests/promo/models/` are **CC BY-NC-SA 4.0**, outside Folkways' MIT license, and
used only for promotional footage, not shipped in the mod. See [THIRD_PARTY.md](docs/THIRD_PARTY.md) for component
details and asset licenses.

[badge-license]: https://img.shields.io/github/license/IzakyL/folkways?style=flat-square&label=license&color=22c55e
[badge-last-commit]: https://img.shields.io/github/last-commit/IzakyL/folkways/master?style=flat-square&logo=github&logoColor=white&label=last%20commit&color=0ea5e9
[badge-last-release]: https://img.shields.io/badge/dynamic/regex?url=https%3A%2F%2Fapi.github.com%2Frepos%2FIzakyL%2Ffolkways%2Freleases%3Fper_page%3D100&search=%22tag_name%22%5Cs*%3A%5Cs*%22v%3F%5B0-9%5D%2B%5C.%5B0-9%5D%2B%28%3F%3A%5C.%5B0-9%5D%2B%29%3F%28%3F%3A-%28%3F%3Aalpha%7Cbeta%7Crc%29%5B%5E%22%5D*%29%3F%28%3F%3A%5C%2B%5B%5E%22%5D*%29%3F%22%5B%5Cs%5CS%5D*%3F%22published_at%22%5Cs*%3A%5Cs*%22%28%5B0-9%5D%7B4%7D-%5B0-9%5D%7B2%7D-%5B0-9%5D%7B2%7D%29&replace=%241&flags=i&label=last+release&color=0ea5e9&style=flat-square&logo=github&logoColor=white
[badge-discord]: https://img.shields.io/badge/Discord-join-5865F2?style=flat-square&logo=discord&logoColor=white
[badge-kook]: https://img.shields.io/badge/KOOK-join-34D399?style=flat-square
