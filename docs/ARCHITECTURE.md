# Architecture

[简体中文](ARCHITECTURE.zh-CN.md)

This page outlines Folkways' core mechanisms: what question each one answers, which package owns it and how they fit
together. Where a concept is one type, the page shows that type as simplified code; the code and its Javadoc hold the
details. See the [README](../README.md) for player-facing behavior and [Save compatibility](CONTRIBUTING.md#save-compatibility) for
persistence rules.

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
// core/work/api, simplified
record NodeSpec(
    WorkSite site, Stances stances,                    // where the work happens, where to stand
    Optional<Vocation> vocation, List<ToolUse> tools,  // who can do it
    List<Need> needs,                                  // what it takes
    List<Amount> gives, List<Amount> leaves,           // what it yields
    Workload workload, WorkEffort effort, …)           // how much work it is

interface Node { NodeSpec spec(); … }

colony.submit(owner, dimension, work, ended);          // hand nodes to the colony
colony.withdraw(owner, node);
```

- Nodes are transient and never saved. **Whoever submits a node owns it**: after a restart the owner (a facility, a
  zone's presence, construction, damage control…) submits it again.
- The planner (`core/plan`) combines residents' needs, workshops and nodes into each resident's plan. A node declares
  only its own conditions; it does not know who will do it or in what order.
- `NodeKinds` registers node types that scripts can create directly; the `nodes/<name>` state path uses it.

### Controls

```java
sealed interface Control permits Signal, Port, Motion {
    WorldPos anchor();
    String part();
}

interface Signal extends Control {                     // lever, button, redstone input
    Write write(level, writer, Value value);
    Write press(level, writer, settled);               // one pulse
    Optional<Reading> feedback();
}

interface Port<R> extends Control {                    // chest, fluid tank, AE2/RS2 network
    R deposit(level, writer, R offered, boolean simulate);
    R draw(level, writer, R wanted, boolean simulate); // by item identity
}

interface Motion extends Control {                     // a moving part that can be driven
    Optional<AABB> sweep();
}
```

Controls carry no meaning and are never kept across ticks. Adapter registries (`Controls`, `Ports`) resolve them from
blocks, capabilities and entities every time, and the highest-priority adapter wins a position. Vanilla adapters live
in `core/shell/neoforge` and integration adapters in their own `core/shell/<integration>`. A control is only a
candidate until a facility refers to it by name.

Control linkage analysis derives terminal-to-effect transfer tables from known elements and reports located rejections for unresolved paths.

### Facilities

```java
interface Facility {
    UUID id();
    WorldPos site();                                   // where its hover card and standing card point
    FacilityExtent extent(level);                      // the blocks it involves, for checks and picking
    Visibility visibility();  Optional<UUID> parent(); // HIDDEN carriers for script-made fields and nodes
    List<Trigger> triggers();
    Map<String, Value> parameters();
    Map<String, Reading> readings(level);
    Optional<Component> invalidReason(level);          // why it cannot work right now
    List<Contribution> projections(level, readings);   // its effects on other systems
    Card card();                                       // the operations it offers
    List<Line> lines(level, readings);                 // what its cards show
}
```

A facility need not be a block: a farm zone and a construction site are both facilities. Every source of facilities
answers its card through `Operating`, so a card works the same on any of them. A facility declares its own site, card
and lines; nothing assembles a card on its behalf. `Facilities.at` finds the shown facilities covering a position, which
is how picking a block opens its card. A drawn facility keeps the player’s last marked cell as its site,
independently of its extent. Scripts can supply a site explicitly.

**Inactive but kept.** A facility judges itself only from the blocks and readings it involves. When they are missing
or wrong it reports an `invalidReason`, submits no nodes and publishes no contributions, but it stays registered and
comes back on its own once the cause is gone. A held block (including a native block registered as a point) is
suspended only if active damage control includes its original block type in a repair baseline. Otherwise it is
released, including when the area is deleted, repairs are disabled, or the baseline no longer contains that block.
A different block type can be registered in its place, and a player can explicitly release a suspended claim.
A suspended store is withdrawn from the colony's inventory and offered again when the same block returns.
Drawn facilities are removed only by explicit deletion on their card, by the assistant or by a script.

**Shapes.** Facilities come in the three shapes a player can draw, held by the colony as `Claimed`:

```java
sealed interface Claimed {
    record Block(WorldPos cell)         // a single block
    record Point(WorldPos cell)         // a point that is not a block
    record Line(List<WorldPos> points)  // a route
    record Area(Set<WorldPos> covered)  // an area
    …
}
```

A `Delegation(id, shape, schema, …)` declares the kind (modules register it through an `Enrollment`) and a
`HoldingKind` supplies the gameplay.

**Sources.**

- Held facilities (`HeldFacilities`): blocks, routes and areas the player draws in the Colony Book;
- Defined facilities (`FacilityDefinition`, `DefinedFacilities`): a set of named controls, lanes, gates and ride
  points that the player or the assistant defines as one machine;
- Prefabs (`Prefabs`): workstations recognized directly from blocks, such as composters and kitchens;
- Runtime facilities (`RuntimeFacilities`, `ListedFacility`): provided by entities or services, such as minecarts,
  trains and build orders.

**Contributions.** `Facilities` routes each kind of `Contribution` to its channel:

```java
sealed interface Contribution {
    record Hop(Hop hop)                                // → Passages: pathfinding hop edges
    record Keepout(Keepout area)                       // → pathfinding keep-outs
    record Closure(WorldPos cell, boolean impassable)  // → pathfinding openings
    record Obstacle(Obstacles obstacles)               // → pathfinding obstacles
    record Protection(Set<WorldPos> cells)             // residents may not break these blocks
    record Lane(Inlet from, ControlRef to, …)          // → hauling edges carried out by machines
    record Workshop(Workshop workshop)                 // → workshops the planner can use
    record Field(Fields.Source source)                 // → sources for environmental fields
    record Parts(Map<String, ControlRef> controls)     // the controls it names
}
```

Entries that scripts write under `fields/<name>` and `nodes/<name>` are declarations of their owning facility
(`FacilityDeclarations`), so they reach the same channels; one written without an owner gets a hidden carrier
facility of its own. Every channel is a `core/base/Published<T>`, and nothing in it is saved:

```java
final class Published<T> {
    // replaces the whole group of (dimension, colony, owner); an empty list withdraws it
    void publish(level, colony, owner, List<T> values);
    List<T> published(level, colony);
}
```

## Systems built on the foundations

### Travel and the way graph

`core/travel` keeps a way graph (`WayGraph`) for each colony: `Waypoints` places points where residents walk and need
to go and links them, and `Roaming` explores and prunes. A facility's `Hop` adds hop edges, and `Closure`, `Keepout`
and `Obstacle` change which edges can be used.

Ground has two walking speeds. Residents walk faster on blocks in the `folkways_core:fast_walk` tag, by the
`navigation.fastWalkMultiplier` setting (`Gait`). Probes (`Sweep`) and resident pathfinding time each step at that real
speed, so edges over paving are cheaper and residents prefer them. Nothing else steers a route: a street that is
planned but not yet paved has no effect. Districts use the graph to decide whether a lot can be reached.

### Construction and drawings

`core/build` turns a drawing into blocks in the world:

- **Drawings**: blueprints (captured or uploaded structures) and patterns. A pattern is a shape grammar (in the CGA
  style) written in Starlark and interpreted by `core/build/draft`: masses, splits, facades, pieces and palettes,
  then fitted to the terrain. Built-in styles live under Vanilla's `folkways/pattern/`. `BlueprintShelf` records
  captured blueprints’ ownership and colony sharing with the structure file; the server filters its offers and checks edits;
- **Orders and construction**: `BuildOrders` and `BuildSite` break a drawing into nodes for builders; in Creative
  mode `CreativePrinting` places the blocks directly in batches. An order anchored in a moving structure's frame
  (a Sable ship) is built into that structure: sites work in its storage cells, and records keep cells as the realm
  has them, so they follow the ship. A drawing handed over as a new ship has `Shipyards` lay one at its corner with
  its keel block in place, moored until launched; `BuildPresence` keeps the moorings and holds them again after a
  reload;
- **Damage control**: `MaintenanceOrders` creates repair nodes from a recorded baseline, driven by Vanilla's damage
  control zone. `ChangeCauses` tells each change's cause apart: only a real player's breaking or placing becomes the new baseline;
  explosions, mobs, fire, flowing fluids, falling blocks and unexplained changes against the baseline are damage to
  repair, including after reload; residents' own work is neither;
- **Building records**: `Buildings` keeps a light record of each finished construction for its drawing's `on_built`
  script. A record has no card; it is retired when a periodic survey finds all its recorded cells loaded and empty.

```java
record Building(UUID id, String source, CompoundTag settings, String name,
    WorldPos anchor, Direction facing, List<BlockPos> cells, Marks marks,   // where it stands, its part marks
    long builtAt, List<Entry> ledger, List<String> problems, Optional<BuildingScriptSnapshot> script)

record Entry(String path, JsonElement before, JsonElement after)          // one state path on_built wrote
```

The ledger can be undone and rerun through the `buildings/<id>` state path. Failed restores remain available for retry.
Rerun uses the recorded script and its loaded libraries, even after a drawing is renamed or deleted.
If the snapshot exceeds the pattern source limit, a problem is recorded and rerun, like older records without
a snapshot, resolves the script from its original drawing ID.
What `on_built` registers (beds, zones, fields, nodes) are independent facilities with no building as parent; each
goes inactive or recovers by itself.

Upkeep belongs to damage control. Automatic damage control is on by default and can be switched when painting a district and when handing over a pattern or a blueprint. When such a construction finishes, `BuildingCompletion` has
Vanilla create an ordinary damage control zone over the drawing's whole box, air included, with repairs on and the
world at completion as its baseline (or at creation if chunks are unavailable). Construction keeps one list of
outstanding automatic zones. If chunks are unloaded, it tries again when they load; if the drawing exceeds
`damageControl.maxZoneCells`, it records the permanent refusal. The initiating player, completed order card and
district card report the same reason. Closing an order warning does not cancel pending maintenance or hide the
district's report. Deleting the building or district removes its outstanding maintenance. Orders saved before
automatic damage control was introduced finish without automatic upkeep.

### Districts

`core/build/district` lets the player paint a surface and pick a kind (residential, farm, forestry, road, wall…).
A district stores its paint, its plan and which orders it has filed. Whole-field kinds instead maintain one zone facility over the painted floor, with no construction orders:

```java
record District(UUID id, ResourceLocation kind, ResourceLocation dimension, CompoundTag knobs, long seed,
    Set<SurfaceCell> cells, DistrictPlan plan, SurfaceAtlas atlas, Map<Cell, Terrain> terrain,
    Map<String, Filing> filed, boolean print, boolean maintenance)

record SurfaceCell(BlockPos block, Direction face)                  // a painted face of a block
record Filing(UUID order, Optional<BlockPos> street)                // the order filed for a lot or street

record DistrictPlan(Set<Cell> streets, List<Lot> lots, Set<Cell> connections, Map<Cell, String> crossings)
record Lot(Rect rect, Direction facing, String role, long seed,     // facing its street
    Direction normal, Set<SurfaceCell> anchors, boolean local)      // its mount and mounting blocks
```

- **Surfaces**: paint is a set of faces, so a district can cover cave floors, cliffs and ceilings. `SurfaceAtlas`
  smooths normals over `districts.surfaceSmoothingRadius`, classifies each face as a floor, wall or ceiling mount,
  leaves out cells bent past `districts.surfaceCurvatureDegrees`, and cuts the rest into flat charts joined by seams.
  Lots are planned per chart; a mounted lot becomes an upright box beside its mounting blocks, checked for overlap
  across all charts.
- **Planning**: the plan is computed when the district is painted. The kind's `layout` gives each lot a role whose
  drawing fits the lot and its mount, and a replan keeps the roles of the lots it keeps. `SurfaceRoads` joins each
  part of the district into its own street network, with walkways, switchback stairs, ladders, suspension bridges
  and transitions on mounted surfaces. Floor streets and road polylines grade the terrain to a walkable height,
  meeting adjacent road districts where possible. There is no centre: physically separate areas need not connect.
- **Filing** (`DistrictGrowth`): all lot and street orders are filed in one planning pass; dependencies between
  orders put streets outward from where residents can already walk and each lot after its street. A filed lot is
  never built again once completed, even if the player clears it; cancelled and missing orders can be filed again.
  Erasing cancels outstanding orders that leave the area. Filing failures are reported to the painting player;
  **Retry** runs generation again with the district's saved paint options. Creative paint with **Complete
  immediately** on places streets and lots through `CreativePrinting`; field kinds can immediately cultivate their painted ground through their holding kind.
- **Overlap**: district paint is exclusive, including groundwork. The tool stops at existing districts unless
  **Paint over districts** is on, in which case the new district takes their painted cells.
  **Pause** and **Resume** control construction orders and creative printing, not the district record.
- **Reachability is read from the world**: a district order starts work only once its start is reachable on the way
  graph from a position the colony already holds (a bed, a store, a work station…). Until then the lot shows as
  temporarily unreachable on the card. Failed automatic damage control is reported on the district card by
  building; if chunks are unloaded, creation waits for them to load. Filings whose order and completed building
  record are both missing can be retried; damage control records do not decide what to generate.
- **Figures are derived** (`DistrictStats`): the card's **In this district** section counts the residents whose
  bed lies in the district's area, the facilities there (and how many cannot work) and what the colony's work made
  there over the past day, all read from facts over the area. The figures are an unsaved cache: an index of
  facilities by chunk finds those in the area, and a district's figures are read again when its paint changes, a
  facility over one of its chunks republishes, or a few hundred ticks pass.

Kinds are defined in Starlark under the data pack's `folkways/district/`; see [Data packs](DATAPACKS.md) for the
format. Districts are painted with the district tool of the overhead build mode.

### Ship modules

`core/build/ship` and `ShipModules` build a ship out of modules the way a district builds a town out of lots:
a ship style (`folkways/ship/`) names the module patterns and the connector pattern for each socket kind.

```java
record Hint.Socket(BlockPos at, Direction facing, String type, UUID frame)   // where a module docks
record HullSocket(BlockPos cell, Direction facing, String type)              // walk, shaft, redstone, control
sealed interface Hull permits Ground, New, Into                              // where a handed-over drawing goes
```

- **Sockets**: a drawing aboard a ship reads a `HullWorld`, where the hull stands in for the ground and its
  sockets come from doors and doorways, shaft ends, redstone links and terminals, and the `socket:<type>`
  labels of modules built aboard. A mark aboard a ship docks a module in front of the nearest socket it can
  join; a drawing whose mark lies in a ship is built into it (`Hull.Into`).
- **Joining**: once a module is drawn, `ShipRouter` routes each socket kind its style requires to a compatible
  socket aboard through the ship's own cells: corridors walk with headroom and one-cell steps, shafts turn
  through gearboxes, and redstone lines keep one level, touch no other live redstone and run into their target,
  so the control linkage accepts them. Each route is drawn by the style's connector and filed before the module,
  which waits for it. A kind with nothing to join is said, never refused.
- **Checks are derived** (`ShipChecks`): the ship's card shows which modules cannot be walked to, which sockets
  nothing joins, what the linkage from its terminals refuses, and the ship's mass and centre of mass. Like a
  district's figures, they are an unsaved cache read again when the modules change or a few hundred ticks pass.

### Rooms and environmental fields

In `core/world/api`, `HousingRooms` floods out from anchors such as beds and workstations to find rooms that have a
roof, a door and enough light, and `RoomUses` infers what each room is for. `Fields` adds block tags, events and
published sources into fields such as beauty and safety. Both are derived entirely from the world and only cached.

### State tree and scripts

`core/state` exposes the colony as a readable, writable state tree (`StateRegistry`):

```
facilities/<name>   blocks/…   buildings/<id>   districts/<id>
nodes/<name>        fields/<name>   residents/…   …
```

A cell path `blocks/<realm>/<x>,<y>,<z>` names the cell in its realm's own coordinates: the realm is a dimension id,
or `frame:<uuid>` for a moving structure, so a ship's cells keep their paths wherever it sails. A hub such as
a typewriter exposes `blocks/<realm>/<cell>/links` through the `BlockLinks` port, limited to its own structure.

Writes go into a draft for preview and run once confirmed; a `Scope` limits what may be written:

```java
draft.write(path, delete, value, …);   // StateDraft: nothing changes yet
draft.changes();                       // List<Change(path, before, after)>, applied on confirm

interface Scope { boolean allows(Affected affected); }   // Scope.COLONY, or Scope.building(b, owned)
```

The assistant's tools, buildings' `on_built` scripts and the Starlark runtime (`core/script`) all use this tree.

## Module roles

- **Core**: every mechanism and API above, with no specific gameplay content.
- **Vanilla**: vocations on vanilla blocks, holding kinds, built-in patterns and district kinds.
- **Extensions** (Airline, Assistant): register their own facilities, drawings and tools on Core's APIs.

Mods contribute assistant guidance under `assets/<modid>/folkways_guide/`; chapters can declare `requires` to
be offered only when at least one of the listed mods is loaded and its optional integration is enabled.
