# Folkways

[![License][badge-license]](LICENSE)
[![Last commit][badge-last-commit]](https://github.com/IzakyL/folkways/releases/tag/nightly)
[![Last release][badge-last-release]](https://github.com/IzakyL/folkways/releases?q=-tag%3Anightly)
[![Discord][badge-discord]](https://discord.gg/n5T4x3mk9q)
[![KOOK][badge-kook]](https://kook.vip/5RTovu)

English · [简体中文](docs/README.zh-CN.md)

Folkways is a colony mod for **Minecraft 1.21.1** on **NeoForge**. Found a colony,
mark its blocks and work areas, and rank each resident's trades. The colony plans
what to fetch, make, haul and build to keep the settlement running.

**Pre-release:** saves, data pack formats and the Java API may change between
versions. Back up your world before trying a nightly build.

[Mods](#mods) · [Installation](#installation) · [Getting started](#getting-started) ·
[Integrations](#optional-integrations) · [Contributing](docs/CONTRIBUTING.md)

## What it does

- **Mark the colony's blocks.** Left-click chests, beds and work stations with the Colony Book to register them. Fencing off land claims nothing.
- **Rank trades, then let residents plan.** Set priorities on the **Workforce** page;
  the colony chooses tasks, supplies and the order of work.
- **Restrict facility access.** Pick residents under **Allowed residents** on a facility card, or facilities under
  **Allowed facilities** for a resident. An empty list allows everyone; work must pass both lists.
- **Lay out work areas.** Frame fields, pens and fisheries, choose crops and herd
  sizes, and draw patrol routes.
- **Keep chests stocked.** Set an item and a target amount. Residents craft, smelt,
  harvest or haul until the order is filled.
  Orders bypass container filters and Allow storing, which only govern residents' everyday storage.
  A registered Tom's Simple Storage terminal can place orders too; see
  [INTEGRATIONS.md](docs/INTEGRATIONS.md#stores-from-storage-mods).
- **Compost surplus seeds.** Register a native composter so residents can turn excess seed stock into bone meal.
- **Build from drawings.** Choose patterns for roads, arch bridges, walls, docks,
  mines, railways, arcades and terraced fields. Builders clear the site and use
  the colony's stores, skipping protected facility blocks unless you order them cleared under **Clearing**.
  `blueprints.simpleConstruction` makes builders work in place once on site.
  Residents walk faster on paving, so they keep to built roads.
- **Paint districts.** Paint residential, farm, forestry and other districts; residents plan and file their streets and
  lots, and the district card can **Retry** what failed to file. Districts do not overlap unless **Paint over
  districts** is on, and **Settings** on the district tool or card chooses style and materials. Farms and forestry
  districts get a fence with gates toward roads. Paint that plans building lots is refused on unready ground (trees,
  water, steep steps), marked in red; paint a **Clearing** first to have residents prepare it. Roads, walls and (with
  Create) railways are painted as bands: roads bridge gaps, walls raise gatehouses at roads, and both replace colony
  buildings in their way. In creative, **Complete immediately** finishes what is painted at once.
- **Care for residents.** They sleep in their own beds, carry three days of
  rations, and tire from work and travel. Residents flee visible attackers or
  dangers such as burns, favoring reachable spots near colony facilities and
  members. Data packs can replace
  colony name and appearance pools; see [DATAPACKS.md](docs/DATAPACKS.md) for data packs,
  tags and the `folkways/` library folder.
- **Let them grow with practice.** Each trade has ten levels, and every level
  draws a speciality; levels 3, 6 and 10 also draw a shared perk. Human residents arrive with two innate traits,
  such as diligent or easygoing. Conversation, shared work and help build friendships and rivalries, shown under
  **Relationships**; working near friends and experienced colleagues helps a little.
- **Set tables and build homes.** Dining areas serve table meals, beds grade their
  rooms, and mood moves work speed between 75% and 115%. Good rooms, farms and pastures give small bonuses; the
  resident card explains effects and mood. Idle residents stroll and pet animals. Residents chat with neighbours throughout the day. Cats, wolves
  and parrots move in as the colony grows.
- **Equip and defend.** Assign equipment profiles with weapons, armor, supplies and backpacks,
  then staff patrol routes and sentry posts, or command people and golems directly;
  Core and Vanilla integrate supported TACZ and Superb Warfare firearms.
- **Protect and restore buildings.** Mark damage-control areas for residents to
  put out fires. Record a baseline to replace blocks lost to explosions, mobs,
  fire or fluids with materials from colony stores. Finished constructions get such an area,
  with repairs on, unless you turn off **Auto damage control** when handing them over or painting a district.

## Mods

This repository builds six mods, one per directory under `mods/`. Each ships as
`folkways-<directory>-*.jar`. Every extension requires Core; Airline also requires Vanilla.

| Mod                                       | Directory            | Also requires                                                                       | What it does                                                                                                                    |
| ----------------------------------------- | -------------------- | ----------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------- |
| Folkways Core                             | `mods/core`          | —                                                                                   | The colony engine: residents who plan their own work, their pathfinding, the Colony Book and panel, and direct commands and squads for any resident kind. Includes construction, blueprints, the pattern engine and the AE2/RS2 **Network service** vocation |
| Folkways Vanilla                          | `mods/vanilla`       | Core                                                                                | Residents and their trades among vanilla blocks: farming, herding, fishing, crafting, hauling; built-in building patterns and pieces; weapons, equipment profiles and patrols |
| Folkways Airline                          | `mods/airline`       | Core, Vanilla, Create 6.0.10–6.0.x, Sable 2.0.6                                     | Airport patterns, surveys, towers, runways, helipads, taxiways and stands, including moving airports on Sable structures |
| Folkways Assistant                        | `mods/assistant`     | Core; install on both client and server                                             | An in-game chat assistant that reads your colony and answers questions through a language model you configure                   |
| Folkways Talk | `mods/talk` | Core; install on both client and server | Resident conversations grounded in colony life |
| Folkways Camps | `mods/camps` | Core | Hostile camps near active colonies, with biome-specific patterns, three growth stages, spawners and loot |

Assistant provides the tool registry for reading colony data and previewing and confirming changes. It uses
Core’s colony and facility APIs. Configure a model in the assistant settings and add an API key if your
provider requires one. See the [colony assistant integration](docs/INTEGRATIONS.md#colony-assistant) for supported
providers. Facility definitions, facility parameters and colony script writes always require confirmation.

Core includes both directions of the AE2 and RS2 integrations, including the **Network service** vocation.
It also includes the Modular Golems, Epic Fight and Chisels & Bits integrations. See [Integrations](docs/INTEGRATIONS.md)
for verified versions. Core also provides Cookery, Tavern and AstikorCarts Redux adapters. Vanilla adds
kitchens, winemaking, orchards and cart lines when the corresponding integrations are enabled. When upgrading, remove the old `folkways-golems-*.jar`, `folkways-epicfight-*.jar`,
`folkways-carving-*.jar`, `folkways-chiselsandbits-*.jar`, `folkways-cookery-*.jar`, `folkways-carts-*.jar`, `folkways-firearms-*.jar` and `folkways-create-*.jar`.

Airline's runway markings, stands and bookings are described under
[Airports](docs/INTEGRATIONS.md#airports-folkways-airline); commanding aircraft and colony vehicle ownership are under
[TACZ and Superb Warfare](docs/INTEGRATIONS.md#tacz-and-superb-warfare-core-and-vanilla).

## Resident talk

Folkways Talk shows residents' everyday conversations and remarks about their mood as speech bubbles, drawn from
what actually happened to them. Dialogue comes from templates by default. To have a language model write it, enable
it in the Talk settings and pick a **Conversation profile** (shared with the assistant, or added under **Manage AI
profiles**). Start with a provider preset, choose a protocol and edit its base URL and model as needed. The client
then sends visible speakers' state and nearby recent colony events to that provider.
Model-written dialogue starts from a nearby event, such as a harvest or a meal, falling back to the speakers' work
when nothing relevant happened nearby. The model is instructed not to invent concrete details.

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

Install **Core and Vanilla**, then add Airline, Assistant, Talk or Camps if you want them.
**All Folkways jars must come from the same build.**

See [Mods](#mods) for what each jar adds and what it needs.
Core and Vanilla activate TACZ, Superb Warfare and Create support, and FireFighting Additions support alongside
Create, only for the versions listed in [Integrations](docs/INTEGRATIONS.md). Direct commands and squads are part of Core.

Ponder, Flywheel and the Starlark interpreter are bundled in Core. They do not need separate installation.

## Getting started

1. Craft a **Colony Book** from one book.
2. Right-click to open the colony panel and select **New Colony**.
3. Left-click chests, beds and work stations with the book to register them. A new book starts out taking things in.
4. In Survival, stock food in a registered chest and leave a registered bed free. Newcomers
   arrive over time. Click **Let one in** on **Workforce** to admit a settler. As the colony grows, newcomers also
   expect better average mood and housing; **Workforce** shows what is missing. Siblings or cousins sometimes arrive
   together. In Creative, the button admits one settler immediately, regardless of the queue or other requirements.
5. Sneak and scroll to turn the book to its next gesture: taking in, marking out a box or drawing a line.
   Mark out two opposite corners of a plot, right-click and choose **Farm**: the farm's card opens to set it up.
   With the book in hand, right-click a held zone, path or block to open its card.
   In the view from above (**V**), the book's tools are grouped along the top by what they serve, such as
   **Food & farming**, **Defense** or **Districts**, with a **Search** box over all of them; pick one first and the
   shape you draw becomes it. The **View** panel selects General markings, Districts, Damage control, Rooms or a
   Comfort/Safety heatmap; **Rooms** tints rooms, farms and pastures by grade, with scores and advice on hover.
   **Tab** switches between **Build** and **Control** (unless drawing or placing).
   Every facility wears a small card in the world telling how it is doing: in **Build**, what building it is about
   (a field's yield, why a site cannot work); in **Control**, what working it is about (whether a gate is open).
   With nothing picked, clicking a facility opens its card beside it: settings in **Build**, commands with their
   hotkeys in **Control**; residents and selected groups have cards too. A drawn shape opens an inspector, where **Enter** confirms; **Esc** steps back one
   level at a time.

**Overview** shows what needs attention. **Workforce** covers residents, their priorities, and current immigration requirements. **Stock & orders** shows supplies and orders. **Facilities** groups zones, routes, districts and more, and lists held
blocks by kind beside them, folded like **Lessons**; open a facility's card from its row, or **Show on map** to see
it from above, selected in **Control** mode when it is one you defined. **Blueprints** groups your blueprints and those shared with you; **Pick up** places them, and you can rename,
share or delete your own (press twice to delete). **Settings** opens cards
for colony-wide options. **Members** manages membership and **Lessons** contains Ponder tutorials.

For autonomous defense, enable the **Patrol** trade and configure staffing on the patrol route or
sentry post card. Keep weapons, armor and matching ammunition in registered stores that allow taking items. For direct control, hold the Colony Book, press **V**
and switch the view to **Control** to group and command residents; **0** selects yourself and **Ctrl+0** makes the
selected residents your escort. Same-colony entities and player members cannot damage one another, and automatic
fire avoids colony entities and blocks.

The **Colony assistant** saves conversations on this client by world or server and by player.
Open **History** to resume a conversation, or ask the assistant to look up text from previous sessions.
The assistant photographs nearby views to check its drafts; turn off **Model supports image input** in
**Settings** for a text-only model.
It presents changes group by group in a review window with **Locate**, **Confirm** and **Reject**, and marks each
pending change in the world until you decide. In creative, a build can also be finished at once.
Loaded colony vehicles, such as crewed Superb Warfare vehicles, hitched carts and Create trains, are also
facilities the assistant can send to a destination; select one in **Control** to use its command card.

Ask the **Colony assistant** to designate player-built facilities, such as an iron gate operated by a lever or a
door raised by a valve handle; it works out which control does what without moving the machine. A machine that
turns goods into others can become a workshop that residents supply for orders. The facility's card, from
**Facilities** or **Control**, runs routines, shows readings and changes parameters. A facility with posts can
**Board** its posts now, **Disembark** to send their residents back to work, and **Release posts when idle**.
Residents walk through such a
gate while it is open.

For damage control, mark two corners with the book, right-click and choose **Damage control** to
protect the area, and allow residents to work in **Damage control**.
On the area's card, **Reset baseline** records the blocks to restore, and **Restore missing blocks** can be turned off.
Containers, crops, fluids and machines are normally left out, and blocks a player breaks or places become the new
baseline. Facilities whose blocks are lost stay inactive until they are restored.

### Investigating residents

Turn on **Debug logs** on the **Settings** page to have work interruptions and failures reported in chat as they happen,
with planning status every 10 seconds. While it is on, look at a resident or a registered block within 32 blocks
to show a debug card at the right edge of the screen; hold Alt and scroll to page through it.

- **Residents**: standing and work stage, the work queued next on their route and where it is, why the next work
  has not started, urges and their cooldowns, what they carry and reserve, and recent events. Numbered lines in the
  world lead to the places they will go next.
- **Registered blocks**: the store's record state, differences between the colony's record and the real contents,
  reservations on it, and the work planned there with the residents assigned. Lines lead to each assigned resident.

Nearby registered stores are outlined by how current the colony's record of them is: green read, yellow due for
update, grey not yet read, blue unloaded, red unsupported. A red corner mark means the record and the real contents
differ. The nearby waypoint graph is drawn too, with links colored by how they are travelled and whether they are on
probation or have failed. Only you see this, and disconnecting turns it off.

## Optional integrations

Folkways also works with about thirty other mods, from Create and Create Aeronautics, cooking, firearms and combat mods to
storage networks, accessories and client tools. See [Integrations](docs/INTEGRATIONS.md) for what each one
adds, how to use it in game and the versions it needs.

With Create installed, Vanilla adds the **Drop Launch Gate**, the **Crew Pod** and the **Supply Pod**. Pods are
loaded into the gate by contraptions or the CBC Cannon Loader. The Supply Pod stays at its landing point with
its 27-slot inventory for 30 seconds. Right-click to open it. Breaking it, or letting it expire, spills its
contents; the pod itself cannot be recovered.
Create: Liberate 26.2.607-fix1 optionally adds the **Emplacement Pod**.

With Create and Create Simulated (bundled with Create Aeronautics) installed, an **Anonymous Typewriter** links **Control Terminals** to one resident duty seat.

## Building from source

With a **Java 21 JDK** and **Node.js 22.14+**, run the locked setup on **Linux x64** or
**Windows 11 x64** (use `gradlew.bat` there) from the repository root:

```sh
npm ci
npm run setup
./gradlew build
```

Setup downloads the pinned integration dependencies and writes the manifest
required by Gradle. The six mod jars are collected in `build/libs/`.
Windows support in the Blockwright test SDK is a candidate; see
[development setup](docs/CONTRIBUTING.md#development-setup).

See [CONTRIBUTING.md](docs/CONTRIBUTING.md) for the development and pull request workflow.
[Report bugs](https://github.com/IzakyL/folkways/issues/new?template=bug_report.yml)
or [request features](https://github.com/IzakyL/folkways/issues/new?template=feature_request.yml)
upstream. Join [Discord](https://discord.gg/n5T4x3mk9q) or [KOOK](https://kook.vip/5RTovu)
for community discussion.

## License

Folkways is released under the [MIT License](LICENSE).

Bundled [Starlark](https://github.com/bazelbuild/starlark) is Apache-2.0 licensed;
[Ponder](https://github.com/Creators-of-Create/Ponder) and
[Flywheel](https://github.com/Engine-Room/Flywheel) are MIT licensed. Their license
texts ship under `META-INF/licenses/` in the relevant jar. See
[THIRD_PARTY.md](docs/THIRD_PARTY.md) for component details and asset licenses.

The Wine Fox models prepared under `tests/promo/models/` are **CC BY-NC-SA 4.0**,
outside Folkways' MIT license. They are used only for promotional footage and
are not shipped in the mod; see [THIRD_PARTY.md](docs/THIRD_PARTY.md).

[badge-license]: https://img.shields.io/github/license/IzakyL/folkways?style=flat-square&label=license&color=22c55e
[badge-last-commit]: https://img.shields.io/github/last-commit/IzakyL/folkways/master?style=flat-square&logo=github&logoColor=white&label=last%20commit&color=0ea5e9
[badge-last-release]: https://img.shields.io/badge/dynamic/regex?url=https%3A%2F%2Fapi.github.com%2Frepos%2FIzakyL%2Ffolkways%2Freleases%3Fper_page%3D100&search=%22tag_name%22%5Cs*%3A%5Cs*%22v%3F%5B0-9%5D%2B%5C.%5B0-9%5D%2B%28%3F%3A%5C.%5B0-9%5D%2B%29%3F%28%3F%3A-%28%3F%3Aalpha%7Cbeta%7Crc%29%5B%5E%22%5D*%29%3F%28%3F%3A%5C%2B%5B%5E%22%5D*%29%3F%22%5B%5Cs%5CS%5D*%3F%22published_at%22%5Cs*%3A%5Cs*%22%28%5B0-9%5D%7B4%7D-%5B0-9%5D%7B2%7D-%5B0-9%5D%7B2%7D%29&replace=%241&flags=i&label=last+release&color=0ea5e9&style=flat-square&logo=github&logoColor=white
[badge-discord]: https://img.shields.io/badge/Discord-join-5865F2?style=flat-square&logo=discord&logoColor=white
[badge-kook]: https://img.shields.io/badge/KOOK-join-34D399?style=flat-square
