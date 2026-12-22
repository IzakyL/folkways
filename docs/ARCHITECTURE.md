# Architecture

English · [简体中文](ARCHITECTURE.zh-CN.md)

This page outlines Folkways' core mechanisms: what question each one answers, which package owns it and how they fit
together. The code and its Javadoc hold the details. See the [README](../README.md) for player-facing behavior and
[Save compatibility](CONTRIBUTING.md#save-compatibility) for the upgrade promise.

**The world is the only source of truth.** Each mechanism reads state from the world whenever it can and stores only
what the world cannot tell it: the player's intent (who holds what, how a facility is defined, how a district is laid
out) and derived caches. Derived effects (contributions, nodes, waypoints) are never saved; their sources publish them
again on startup.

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
in `core/shell/neoforge` and integration adapters in their own `core/shell/<integration>`. A control is only a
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
  Drawn facilities are removed only by explicit deletion on their card, by the AI agent or by a script.
- **Operators.** Besides the resident's trade, a facility's work must pass two independent UUID whitelists,
  facility-to-resident and resident-to-facility; an empty list is unrestricted.
- **Shapes and sources.** Players draw facilities as a block, point, route or area (`Claimed`); a `Delegation`
  declares the kind and a `HoldingKind` supplies the gameplay. Facilities also come from player or AI agent
  definitions (`DefinedFacilities`), blocks recognized as workstations (`Prefabs`) and entities or services such as
  minecarts, trains and build orders (`RuntimeFacilities`).
- **Lanes and control writes.** Lanes come only from facilities, never from block layout, and control writes belong
  to routine runs. Each write needs a resident or a directly commanded animal. A resident riding a facility can
  operate controls from their current position. Other writes go to a resident at a covering post or to the colony
  plan. Checking a reading needs no operator.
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

The planner groups work by connected regions of the way graph. Residents work and move goods only within their
region. A crossing joins regions as soon as it appears. A short grace period keeps a temporary gap from disrupting
plans. Under squad control, residents fetch personal supplies themselves from the nearest suitable store in their
region. If none has what they need, the need stays unmet.

### Squads and orders

In `core/command/combat/group`, `UnitGroup` keeps the squad ID, roster, formation and vehicles carrying members.
`UnitGroups.form` reuses an exact roster or moves the selected members into a new squad without issuing an order.
Only disbanding a squad or removing its last member deletes it.

A squad takes one order at a time. `GroupCommand` tracks each member's progress independently, so a blocked
member cannot hold up the others at a waypoint. `AreaLoot` assigns each target to one member at a time.
When the order ends, the squad stands by and the card can show the reason (`EndReason`).

### Construction and drawings

`core/build` turns a drawing into blocks. Drawings are blueprints (captured or uploaded structures) and patterns:
Starlark shape grammars in the CGA style, interpreted by `core/build/draft` and fitted to the terrain; built-in styles
live under Vanilla's `folkways/pattern/`. `BuildOrders` and `BuildSite` break a drawing into nodes for builders, and
`CreativePrinting` places blocks directly in Creative mode. Damage control (`MaintenanceOrders`) repairs against a
recorded baseline, and a finished construction gets a damage control zone by default. `Buildings` keeps a light record
of each finished construction for its drawing's `on_built` script, whose changes can be undone and rerun.

The **Building editor** and **Airship editor** share an isolated, full-screen overhead scene with draggable windows
and switchable overlays. In the building editor, **Hierarchy** links preview shapes to the Starlark calls
that produced them. `ShapeEdits` can change a literal or append a transform to a scope. When a call produces
several shapes, editing that call requires selecting **Shared call**. `KnobEdits` writes parameter changes to
their defaults. The editor explains and refuses ambiguous edits.

The selected pattern and the whole design have separate source windows. **Design script** uses `instance`
for placed parts. Scripts can join named ports with `attach` and wire selected terminals with `route`.
The editor replays the script before saving and checks it against the preview. `DesignSource` recovers separate
parts only when it can reproduce the source exactly, preserving custom scripts as a whole. Players can also
export a finished blueprint. `DesignPreview` samples districts on flat ground. Only the current request can
update the preview. District masks and seeds stay in the undo history for the session. Construction and
district growth still read the level.

When the player asks the AI agent, its `run(script)` reads a snapshot under `client/view` and can leave
a proposal in `client/scratch/design`. The editor checks the revision before trying the suggestion. World changes
cannot be confirmed from a design request.

### Ship rooms

`core/build/ship` assembles a ship out of rooms, directly joined at their ports. A ship style (`folkways/ship/`)
names room patterns and their required mods.

```java
record Room(UUID id, ResourceLocation pattern, CompoundTag knobs, BlockPos origin, Rotation rotation)
record RoomPort(String id, String type, Direction face, BlockPos at, Spin spin)
record ShipAssembly(List<Room> rooms, List<Join> joins, List<Net> nets)  // joins name the two room/port ids
```

- **Snapping**: ports of the same type meet at the same cell, with opposing faces. Room bounds may intersect only
  on the single shared wall layer of a joined pair. Candidate rotations are checked before attachment.
- **Checks**: free ports, overlap, invalid joins and mod requirements are reported. Networks reaching a rotation
  consumer without a power source, or with incompatible spin declarations, produce hints, not refusals.
- **Routing**: free shaft and RS2 ports of each type form one net when there are at least two terminals.
  `NegotiatedRouter` grows multi-terminal trees in unoccupied space near rooms, negotiating cell and adjacency
  conflicts by increasing their costs. Shaft turns use gearboxes; routes track spin through each branch and may insert reversing gearboxes.
  Walk, mount and ammunition hoist ports join directly, while AE2 (channel limits deferred) and chain interfaces
  are reported but not grid-routed. Existing routes are preserved where possible; failed nets are reported
  with their reason and congested cells.
- **Compilation**: room patterns are drawn in a world-free site, rotated and assembled into a blueprint. Port cells
  and explicit openings win over ordinary walls; equal priorities keep the first room in assembly order. Marks
  preserve room identities, helms and terminals. A blueprint carries the assembly and its origin relative to the
  blueprint corner; the completed building retains it in the ship's frame.
- **Construction and editing**: a compiled blueprint can build a new Sable ship (`Hull.New`). A server-side edit
  compares the old and new compilations in the same frame, filing a drawing of changed cells (including air for
  removal). The record is updated when work completes.
- **Editing logic**: `ShipEdits` applies one editor step to an assembly and either returns the new assembly or a
  refusal with the cells to mark. Adding a room also joins any other ports that now meet. Resizing a room shifts the
  rooms on the far side of each of its moved ports; a step that would make rooms collide, take away a joined port or
  pull one room two ways is refused. Nets keep their routed cells while their ends stay put, move with them when they
  all shift together, and are otherwise rerouted.
- **Editor**: `core/build/ship/client` is a client-only editor. `ShipScene` draws the compiled ship in a dummy world
  with ports, blocked areas, wiring and the centre of mass as switchable layers, handles on the picked room and a ghost of the room
  in hand. The camera follows the `Overhead` controls. `ShipEditor` keeps the room hierarchy, source and checks
  in draggable windows. Starlark uses `room` for individual rooms, `attach` for joins at named
  ports and `route` for the assembled ship and its wiring. The client runs the same `ShipAssemblies` logic on the
  synced patterns and ship styles. `ShipEditorPackets` saves the result to the
  player's blueprint shelf, or, for a built ship, hands it to `ShipConstruction.edit`. When Sable is installed,
  `SableBalance` sums Sable's own block masses for the mass and centre of mass shown among the checks.
- **Terminals and stations**. On completion, each `terminal`-labelled receiver and each room station links to the
  nearest `helm`-labelled Anonymous Typewriter aboard the ship. The typewriter keeps existing links and stores
  both sets of positions as relative offsets. `HubPosts` lets the seated resident operate linked stations
  while holding propulsion terminal leases. With no seated operator, `PostRuns` leaves station work to the
  colony planner, which sends a resident to the station.
- **Facility controls**. A pattern label matching a signal adapter’s path (or `facility`) exposes a station
  through `RoutineCards.signals`. Pulses become buttons and three-axis vectors take ground picks.
  Card presses and automatic triggers both require a resident to write the station signal. The operator
  holds the control lease while the gun aims or loads and while the winch moves its basket.
  `Reading.worldPoint` marks an XYZ reading in the overlay of a facility whose menu is open.
- **Autopilot** publishes the colony's marked helms as runtime facilities in **Control**. The hull is selectable
  while the facility owns only the helm and seat. Orders use the existing typewriter duty post. The seated resident
  holds the propulsion terminal leases until flight ends or the post is vacated. `HelmFlight` surveys linked burners
  and propeller bearings. `AirshipPilot` computes discrete LQR corrections and `PriorityFit` allocates force and
  torque across terminals. Flight sessions are transient.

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
and two trait IDs are saved. Talk only renders these outcomes, drawing on recent events that domains record in
Core's in-memory `ColonyTopics` log.

### State tree and scripts

`core/state` exposes the colony as a readable, writable state tree (`StateRegistry`):

```
facilities/<name>   blocks/…   buildings/<id>   districts/<id>
nodes/<name>        fields/<name>   residents/…   …
```

Writes go into a `StateDraft` for preview and apply once confirmed; a `Scope` limits what may be written. The
agent's tools, buildings' `on_built` scripts and the Starlark runtime (`core/script`) all use this tree.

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
