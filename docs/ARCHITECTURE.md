# Architecture

English · [简体中文](ARCHITECTURE.zh-CN.md)

This page outlines Folkways' core mechanisms: what question each one answers, which package owns it and how they fit
together. The code and its Javadoc hold the details. See the [README](../README.md) for player-facing behavior and
[Save compatibility](CONTRIBUTING.md#save-compatibility) for the upgrade promise.

**The world is the only source of truth.** Each mechanism reads state from the world whenever it can and stores only
what the world cannot tell it: the player's intent (who holds what, how a facility is defined, how a district is laid
out) and derived caches. Derived effects (contributions, nodes, waypoints) are never saved; their sources publish them
again on startup.

All targets use the same Core, Vanilla, Airline, Assistant and Talk projects and the instrumented Starlark runtime.
Each project composes four source directories under `mods/`. Keep saves separate across targets.

| Directory | Responsibility |
| --- | --- |
| `common/<module>` | Shared Java 17 gameplay, including Labor, planning, reservations, production, UI and scripts |
| `minecraft/<version>/<module>` | Game signatures, item formats, codecs, rendering and recipe data |
| `loader/<loader>/<module>` | Registration, event dispatch, networking and loader-specific hooks |
| `<platform>/<module>` | Dependencies, metadata and exceptions specific to one game and loader combination |

Minecraft 1.20.1 and 1.21.1 skip Stonecutter. Fabric 1.21.11, Fabric 26.4.1 and NeoForge 26.1.2
use Stonecutter to preprocess shared code, the 1.21.1 game adapters and the selected loader in a separate build
directory. The two newer Fabric ports also reuse the Fabric 1.21.1 adapters and the game adapters in
`minecraft/26.1.2`. Use Stonecutter for mechanical API changes and small adapters for changes in behavior.
Declare each overlapping Java path in the module's `platformOverrides`. The last matching layer wins.
`checkSourceLayout` compares the compiler inputs with the full original source trees and rejects missing
files and undeclared or stale overrides. Keep the planner, orders and resident behavior shared.

Shared play packets define field order and limits with `PacketCodec` and `PacketFields` in `core/base/net`.
Each platform supplies `NativeFields` for version-specific formats such as text components and NBT.
`PlayChannel` connects shared handlers to the loader and schedules their work on the game thread.

Shared settings declare config paths, defaults and validation rules once. Forge and NeoForge register native specs.
Fabric stores one JSON file per settings class under `config/folkways/`.
Mixins with matching injection points can share their Java source
and configuration lists. Forge adds its reference map and Java compatibility level when packaging these lists.

## Panel sessions

The Colony Book and Airport Tower use the same Folkways protocol on every loader. Only the client builds the
widget tree. Fabric uses Elementa through the adapters in `loader/fabric/core`. The `prepareFabricPages` task
redirects the shared pages' widget references to those adapters. Forge and NeoForge render with LDLib2.

On the server, `PanelSession` binds the player to the selected colony or the block they opened. A book page
registers named actions and snapshot suppliers in `Draw.connect`. On the client, `Draw.build` creates the controls
and `PanelClient` delivers the latest values, including to editors opened later. The overview and facilities pages
share one facility snapshot. `PanelMessages` carries requests and changed snapshots over `PlayChannel`.

Each request must match the player's current session. The server checks that the selection is still valid or
that the same block remains within reach. Gameplay code checks permissions and target ownership before applying
an action. Use stable identifiers for targets such as residents so sorting or filtering a list stays local.

## Three foundations

| Layer | Unit | In one line | Packages |
|---|---|---|---|
| Orchestration | `Node` | The smallest step of a resident's work | `core/work`, `core/plan` |
| Interaction | `Control` = `Signal` \| `Port` \| `Motion` | The smallest unit of interaction with the world | `core/facility/api/control` |
| Gameplay | `Facility` (block / route / area) | The unit of gameplay | `core/facility`, `core/front` |

Each layer builds on the one below: a facility reads and writes the world through controls and gets residents working
by submitting nodes.

### Nodes

```java
interface Node { NodeSpec spec(); … }   // where, who can do it, what it needs and yields, how much work

colony.submit(owner, dimension, work, ended);
colony.withdraw(owner, node);
```

- Nodes are transient and never saved. **Whoever submits a node owns it**: after a restart the submitting domain (a
  zone's presence, construction, damage control…) submits it again. An optional facility UUID names whose work it is.
- The planner (`core/plan`) combines residents' needs, workshops and nodes into each resident's plan. A node declares
  only its own conditions; it does not know who will do it or in what order.
- `NodeKinds` registers node types that scripts can create through the `nodes/<name>` state path.

### Controls

```java
sealed interface Control permits Signal, Port, Motion { WorldPos anchor(); String part(); }

interface Signal extends Control { … }   // lever, button, redstone input: write, press, feedback
interface Port<R> extends Control { … }  // chest, fluid tank, AE2/RS2 network: deposit, draw
interface Motion extends Control { … }   // a moving part that can be driven
```

Controls carry no meaning and are never kept across ticks. Adapter registries (`Controls`, `Ports`) resolve them from
blocks, capabilities and entities every time, and the highest-priority adapter wins a position. Vanilla adapters live
in `core/shell/vanilla` and integration adapters in their own `core/shell/<integration>`. A control is only a
candidate until a facility refers to it by name.

### Facilities

```java
interface Facility {
    Map<String, Reading> readings(level);
    Optional<Component> invalidReason(level);          // why it cannot work right now
    List<Contribution> projections(level, readings);   // its effects on other systems
    Card card();                                       // the operations it offers
    …
}
```

A facility need not be a block: a farm zone and a construction site are both facilities. Each facility declares its
own site, card and lines, and every source answers cards through `Operating`, so a card works the same everywhere.
`Facilities.at` finds the shown facilities covering a position, which is how picking a block opens its card.

New gameplay is a facility: it reads and writes the world through controls, gets work done by submitting nodes and
affects other systems through contributions.

- **State is the world.** A facility judges itself only from the blocks and readings it involves. When they are
  missing or wrong it reports an `invalidReason`, submits no nodes and publishes no contributions, but stays
  registered and recovers once the cause is gone. A failed routine is resubmitted and replans from fresh readings.
  Drawn facilities are removed only by explicit deletion on their card, by the assistant or by a script.
- **Operators.** Besides the resident's vocation, a facility's work must pass two independent UUID whitelists,
  facility-to-resident and resident-to-facility; an empty list is unrestricted.
- **Shapes and sources.** Players draw facilities as a block, point, route or area (`Claimed`); a `Delegation`
  declares the kind and a `HoldingKind` supplies the gameplay. Facilities also come from player or assistant
  definitions (`DefinedFacilities`), blocks recognized as workstations (`Prefabs`) and entities or services such as
  minecarts, trains and build orders (`RuntimeFacilities`).
- **Lanes and control writes.** Lanes come only from facilities, never from block layout, and control writes belong
  to routine runs.
- **Scripts.** A player-defined facility's gameplay decisions live in its Starlark script. Keep arithmetic too slow
  for Starlark in Java builtins, and pass world data to scripts as readings taken on the main thread.

**Contributions.** `Facilities` routes each kind of `Contribution` to its channel:

```java
sealed interface Contribution {
    record Hop(…)        // → pathfinding hop edges; Keepout, Closure and Obstacle also shape pathfinding
    record Protection(…) // residents may not break these blocks
    record Lane(…)       // → hauling edges carried out by machines
    record Workshop(…)   // → workshops the planner can use
    record Field(…)      // → sources for environmental fields
    …
}
```

Every channel is a `core/base/Published<T>`: a source replaces its whole group with each publish and withdraws it by
publishing an empty list. Nothing in it is saved, so contributions are rebuilt rather than restored. Script entries
under `fields/<name>` and `nodes/<name>` are declarations of their owning facility and reach the same channels.

### Per-colony gameplay scopes

A gameplay module declares its per-colony scope through `Declaring.colony`, optionally active only while something
uses it (`ColonyContext.activeWhileHeld`, `activeWhileKept`, `activeWhileStores`, `activeWhileLicensed`). A dormant
scope keeps a readable shared service but does no work; stopping withdraws its work and publications.

## Systems built on the foundations

### Travel and the way graph

`core/travel` keeps a way graph (`WayGraph`) for each colony: `Waypoints` places and links points where residents walk,
and `Roaming` explores and prunes. Facility contributions add hop edges and change which edges can be used. Edges are
timed at real walking speed, faster on blocks in the `folkways_core:fast_walk` tag, so residents prefer paving; block
changes retire the edges they affect.

### Construction and drawings

`core/build` turns a drawing into blocks. Drawings are blueprints (captured or uploaded structures) and patterns:
Starlark shape grammars in the CGA style, interpreted by `core/build/draft` and fitted to the terrain; built-in styles
live under Vanilla's `folkways/pattern/`. `BuildOrders` and `BuildSite` break a drawing into nodes for builders, and
`CreativePrinting` places blocks directly in Creative mode. Damage control (`MaintenanceOrders`) repairs against a
recorded baseline, and a finished construction gets a damage control zone by default. `Buildings` keeps a light record
of each finished construction for its drawing's `on_built` script, whose changes can be undone and rerun.

### Districts

`core/build/district` lets the player paint block faces and pick a kind (residential, farm, forestry, road, wall…), so
a district can cover cave floors, cliffs and ceilings. The kind's Starlark `layout` divides the paint into lots and
streets, and `DistrictGrowth` files their orders so streets grow outward from where residents can already walk;
whole-field kinds maintain one zone instead. An order starts only once the way graph reaches it from a position the
colony holds. Kinds live under the data pack's `folkways/district/` (see [Data packs](DATAPACKS.md)).

### Spaces and environmental fields

In `core/world/api`, `HousingRooms` floods out from anchors such as beds and workstations to find enclosed rooms, and
`RoomUses` matches them to data-defined uses; drawn areas and open excavations are spaces too. `Fields` samples the
Safety and Comfort fields from the world. Grades and fields are cached, never saved.

### Block changes

`BlockWatch` lets a system subscribe to the cells or boxes and block types it reads and hear of matching writes, so it
can update incrementally instead of rescanning. Changes that are not block writes stay on timers.

### Resident effects and mood

Resident numbers change through `Effects`, a ledger of modifiers that each name their source. Mood, opinions and
relationship standings are derived from current situations and remembered experiences; only experiences, family ties
and two innate trait IDs are saved. Talk only renders these outcomes, drawing on recent events that domains record in
Core's in-memory `ColonyTopics` log.

### State tree and scripts

`core/state` exposes the colony as a readable, writable state tree (`StateRegistry`):

```
facilities/<name>   blocks/…   buildings/<id>   districts/<id>
nodes/<name>        fields/<name>   residents/…   …
```

Writes go into a `StateDraft` for preview and apply once confirmed; a `Scope` limits what may be written. The
assistant's tools, buildings' `on_built` scripts and the Starlark runtime (`core/script`) all use this tree.

## Persistence

Core's `base.persist.upgrade` upgrades raw NBT before any reader sees it. Each module with world data registers steps
from its own `upgrade` package:

```java
interface Step {                 // e.g. core/upgrade/V5_Facilities
    int target();                // the DataVersion it upgrades to
    Surface surface();           // COLONY_REGISTRY | CROP_CARE | ENTITY | BLOCK_ENTITY
    void apply(CompoundTag raw); // raw NBT, literal keys
}
```

Renamed registry ids use NeoForge aliases, and item components are normalized by their codecs. Data without a version
stamp is treated as current, so commands and templates are never migrated by accident.

## Module roles

- **Core holds the engine**: every mechanism above, with no specific gameplay content, plus every third-party adapter
  under `core.shell.<mod>`. Adapters answer *how* (ports, controls, how a weapon fires) and never register trades,
  zones or work.
- **Vanilla holds resident gameplay**: trades, work, holding kinds, prefab facilities, built-in patterns and district
  kinds, and the gameplay half of each integration under `vanilla.<mod>`, loaded only when the target mod is.
- An adapter lives on the layer of the thing it adapts. Core cannot depend on Vanilla, so adapters for human residents
  stay in Vanilla; golems have no needs and live in Core. AE2 and RS2 are an exception and live entirely in Core.
- **Extensions** (Airline, Assistant, Talk) build their gameplay on Core's APIs. Only independent gameplay gets its own
  mod. Integrations are optional dependencies; Core checks their versions at startup and disables an unsupported one.
