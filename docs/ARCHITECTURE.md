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
| `platform/<platform>/<module>` | Dependencies, metadata and exceptions specific to one game and loader combination |

Minecraft 1.20.1 and 1.21.1 skip Stonecutter. Fabric 1.21.11, Fabric 26.4.1 and NeoForge 26.1.2
use Stonecutter to preprocess shared code, the 1.21.1 game adapters and the selected loader in a separate build
directory. The two newer Fabric ports also reuse the Fabric 1.21.1 adapters and the game adapters in
`minecraft/26.1.2`. Use Stonecutter for mechanical API changes and small adapters for changes in behavior.
Its replacement rules live in `gradle/stonecutter/rules/`, with those for a single game version in `rules/<version>/`.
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
- `NodeKinds` registers node types that scripts can create through the `nodes/<name>` state path. Each kind says from the
  world whether the work is still wanted.
- The planner drops work it cannot go on with and does not bring it back. Whoever wants the work asks again: a source
  states what it wants now, and `Asking` submits what is missing and withdraws the rest.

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
  Drawn facilities stay until a player, the AI agent, a script or an add-on explicitly removes them.
- **Levels.** Residents and facilities are each filed in a tree of groups, like files in folders. A setting is taken
  from the nearest level that has it: the member, its groups from the inside out, then the whole colony. For residents
  these are equipment, working hours, threat response and work rules (`ResidentSettings`, with each resident's own work
  rules in `Licences`); for both sides, the access lists below, which on the facilities' side stop at the groups.
- **Drafts.** What a player changes about groups, levels, access lists and names in the book waits in a `SettingsDraft`
  on the server. It keeps the changes and makes them on a `Trial`, a stand-in for the colony that the same rules read, so
  the pages show the outcome at once. Saving makes them again on the colony as it then is and tells which no longer fit.
  A facility's own card, the AI agent and scripts change the colony at once.
- **Operators.** Whether a resident may use a facility is the meeting of three answers: the trade is allowed, the
  resident's list has the facility and the facility's list has the resident. Each list has a
  switch: off, it takes everything; on, exactly the members and groups on it, a group standing for all inside it, and
  nothing when it is empty, which the interface warns of. Posts, patrols and beds choose among those their facility takes.
- **Work and rest.** Working hours hold for residents of every kind, golems included; where the daylight cycle stands
  still, everyone stays on duty. Every `Urge` says whether it is work. While a resident is off duty the runtime drops
  work urges and planned work alike, so a facility need not look at the clock. The resident stays in the planner's crew
  only to put away what it carries for the colony (`Node.putsAway`), borrowed tools included and whatever step it was
  meant for: its unfinished work goes to whoever is on duty, and needs that can wait are held back for a limited time.
  What a resident draws along beyond a single node, such as a hand cart, is a `Tether`: the runtime has it let go on the
  spot when the resident turns to a need of its own, goes off duty or leaves the colony, as each tether decides.
- **Posts.** A post (`Post`), such as a train's cab, a vehicle seat, a sentry's footing or a seat named by a facility,
  keeps its resident: apart from what is addressed to them alone, they get no planned work, and their own needs do not
  simply take over (`Tenure`). The planner only recruits for a post and is done once somebody is in place; a source can
  also appoint a resident, who then takes the post directly (`Appointment`). A need suspends the post, which stays
  theirs, or ends it, and then somebody else is recruited. The end of the shift and a post no longer wanted end it too.
  All of these wait without a deadline until the post's `Station` is at a stopping point: a train at a station, a vehicle
  parked with its route done, a facility's run finished. Only danger, dire needs, the player's orders and the loss of
  the post itself do not wait. A resident back on duty before the stopping point stays.
- **Shapes and sources.** Players draw facilities as a block, point, route or area (`Claimed`); a `Delegation`
  declares the kind and a `HoldingKind` supplies the gameplay. Facilities also come from player or AI agent
  definitions (`DefinedFacilities`), including those a blueprint adds in `on_built`, from blocks recognized as
  workstations (`Prefabs`) and from entities or services such as minecarts, trains and build orders
  (`RuntimeFacilities`).
- **Registering facilities from code.** `BlockEnrollment` registers a block or point once, even if an add-on calls
  it again, and can sweep a box for selected kinds. Each successful call to `DrawnFacilities.zone` or
  `DrawnFacilities.path` creates a new holding. Keep its id to look it up or erase it through `Fronts.of(colony)`.
  For retries, `ensureZone` and `ensurePath` reuse a match by kind, world positions and effective settings.
  A match may belong to a player. Check `created()` before adding the id to a cleanup list.
- **Operation cards.** A facility definition binds controls to routines and chooses which routines its card offers.
  Linking a station or labelling a block in a pattern does not generate an operation card. Loaded trains and carts
  only supply parts: the same train can supply a drive and cargo ports while a facility offers only the loading
  operation. Superb Warfare vehicles and weapon stations are prefabs with a default card, whose buttons run plain
  routines over the vehicle's controls; an authored facility can bind the same controls. Places picked for a routine
  can queue on any facility: the next leg starts once the control's `Signal.travel` reports arrival. Queues are not
  saved.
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

### Colonies started by an add-on

Folkways starts no colony by itself. `Founding` in `core/colony/api` lets an add-on or modpack mod set up its own
opening; when, where, for whom and with what supplies is up to that mod:

```java
Colony colony = Founding.found(server, name, founder);  // founder may be empty: nobody keeps the colony yet
Founding.admit(server, colony, player);                 // a member without an invitation; the first founds it
Founding.enroll(colony, resident);                      // a loaded resident of any kind that can join
```

A colony with no members already works. Joining one never costs a player the colonies they keep, and one handed to a
team admits nobody except through the team. The mod remembers the colony's id so that it starts it only once.
`Founding.switchTo` lets a player act for a colony they already belong to. When `Colony.raze` ends a colony, its
active members switch to another colony they keep, if any.

Vanilla's `Settlers.admit` brings in a waiting settler under the usual immigration rules. The add-on can choose
where they arrive or let Vanilla find a place near the colony's holdings.

### Residents without a colony

A place an add-on keeps account of by itself, such as a distant settlement, can still have people to be seen in it.
`AmbientResidents` in Vanilla's `person/ambient` puts out a resident who only looks alive:

```java
AmbientResidents.spawn(level, position, id, life);      // the id fixes its name and look
interface AmbientLife { Optional<AmbientScene> next(ResidentEntity resident); }   // where to stand, doing what, for how long
```

The add-on decides hours, trades and places; Folkways has the resident walk there, go through the motions, sleep, and
fight or flee. It uses up and makes nothing, no colony can take it in, and it is never saved: the add-on puts it out
when its place loads and discards it when the place stops ticking. Only its death is real.
`AmbientLife.finished` reports completion, interruption or an unreachable destination for each scene.
`died` reports a confirmed death and `removed` reports departure from the level, including unloading.

## Systems built on the foundations

### Travel and the way graph

`core/travel` keeps a way graph (`WayGraph`) for each colony: `Waypoints` places and links points where residents walk,
and `Roaming` explores and prunes. Facility contributions add hop edges and change which edges can be used. Edges are
timed at real walking speed, faster on blocks in the `folkways_core:fast_walk` tag, so residents prefer paving; block
changes retire the edges they affect. `Colony.travel` captures a read-only view for comparing travel
times. An unexplored route gives `Later` and the query starts no exploration.

Walking on foot (`Walking` in `core/work/support/walk`) belongs to Core, so every resident kind can name it. Riding,
carts and the search for air stay in Vanilla. `Legwork` is where a module says which trade a doing's walking trains.

The planner groups work by connected regions of the way graph. Residents work and move goods only within their
region. A store or job with unexplored footings is not ruled out, so that someone sets off and explores them. A crossing
joins regions as soon as it appears. A short grace period keeps a temporary gap from disrupting plans.

Under squad control, residents fetch personal supplies from the nearest suitable store in their region. If none has
what they need, the need stays unmet. A `PersonalSupply` node lets the resident use the goods at pickup, for example
to fit a part. Its owner asks again for any shortfall.

### Stores

A colony's stores are the containers it holds under `ColonyStores.ID`. `core/store` registers them: it offers each
usable one to the planner and shows what it holds, and `core/inventory` does the observing and the transfers. Any
resident that hauls can use them, whichever modules are installed. Gameplay modules build on the same stores: Vanilla
crafts at a store with a workstation upgrade and keeps stock orders per store.

In Vanilla's Create integration, `NetworkHandover` lets a colony take on or give back package networks and chain
nets separately. Create still checks the administrator's rights for a package network.

What a resident carries falls into three parts, told apart by count and never by pack cell, so one stack may hold some
of each. Nothing about it is saved on the items or the pack:

- **Kept**: one tool of each kind its trades use, its equipment profile, rations and whatever else a `PackKeeps` rule
  names. `Kit` counts these; they stay on the resident, and most are fetched when missing.
- **Planned**: goods the planner's `Claims` hold for work ahead, which uses them up, delivers them or takes them back.
  Tools on loan and AE2/RS2 batches are claimed the same way, from their own saved ledgers.
- **The rest**: loot, by-products, spare tools. Other work may claim them, and an idle resident puts them in a store.

### Squads and orders

In `core/command/combat/group`, `UnitGroup` keeps the squad ID, roster, formation and vehicles carrying members.
`UnitGroups.form` reuses an exact roster or moves the selected members into a new squad without issuing an order.
Only disbanding a squad or removing its last member deletes it.

`SquadOrders` in `core/command/api` lets a server add-on form and command squads without a player. Residents in a
player's selection or shortcuts are unavailable. The add-on can cancel its own order without disbanding the squad
or interrupting a later order. `Vehicles.Provider.weaponRule` changes one mounted weapon's rule while leaving the
others free to inherit their profile's settings.

Players and add-ons share `UnitGroups` and the squad card's progress. `Order.status()` reports the phase,
end reason and failed members. `SquadOrders.find` retrieves a live extension order by squad and order IDs.
Only membership survives a restart. Check `members` and `idleRoster` before issuing a fresh order.

`Targets` allows explicit attacks on residents of other colonies. Different colonies do not automatically
fight. `ColonyDamage.sameColony` checks for any shared membership, including for players in multiple colonies.
Damage from an ally is blocked even if a projectile was marked for another colony.

On the client, `Overhead.keep` opens the usual tools without a held book. The returned session can release
only its own view. Server requests still require the player's authority over the selected colony.

A squad takes one order at a time. `GroupCommand` tracks each member's progress independently, so a blocked
member cannot hold up the others at a waypoint. `AreaLoot` assigns each target to one member at a time.
When the order ends, the squad stands by and the card can show the reason (`EndReason`).

Orders belong to the resident's UUID, not to the entity that happened to receive them. `ResidentCommands` looks the
entity up again after a chunk reload or any other replacement in the same dimension, and the order goes on. A destination
in another dimension is out of reach, so a transferred member drops its old order and holds where it is set down.
`UnitGroups` treats every arrival alike, whether by drop pod, vehicle, portal or another mod's shuttle. Members left
behind carry on, and a player's orders reach the part of the squad in the player's dimension. Add-ons can call
`CrewSelection.arriving` in `core/command/api` to name a landing place for a list of residents. Orders are not saved.

A Follow order is anchored to an entity: by default the player who gives it, otherwise a named player, resident or
vehicle. `SquadAnchor` finds the ground around the anchor, and `GroupCommand` moves members only when the anchor has gone
some distance. They stop to defend themselves and then catch up on foot. While the anchor is dead, offline or in another
dimension, they hold where they are, then resume once it is back in their dimension. The player's own shortcut, slot 0,
lists the residents following that player. Any other order replaces Follow, and it ends when the player loses authority
over the colony.

### Construction and drawings

`core/build` turns a drawing into blocks. Drawings are blueprints (captured or uploaded structures) and patterns:
Starlark shape grammars in the CGA style, interpreted by `core/build/draft` and fitted to the terrain; built-in styles
live under Vanilla's `folkways/pattern/`. `BuildOrders` and `BuildSite` break a drawing into nodes for builders, and
`CreativePrinting` places blocks directly in Creative mode. Damage control (`MaintenanceOrders`) repairs against a
recorded baseline, and a finished construction gets a damage control zone by default. `Buildings` keeps a light record
of each finished construction for its drawing's `on_built` script, whose changes can be undone and rerun.

Add-ons use `core/build/api` to manage construction on the server.

- `Construction.commission` files a library blueprint or pattern for the builders. `Construction.raise` places it
  over server ticks without builders or materials.
  The order and building share an ID. Use `Construction.lookup` for the order card's progress,
  `completion` to await a result and `cancel` to stop a pending order. After a reload, subscribe again by ID.
- For a structure that already stands, `StandingBuildings.adopt` checks it against the blueprint, keeps a building
  record and runs `on_built` if server policy allows. The record prevents repeat adoption. Under the same checks,
  `StandingBuildings.runOnBuilt` runs only the hook with `b.id == None`. It creates no record and provides no
  automatic undo or deduplication. The caller keeps the returned state paths for cleanup. Successful writes
  remain even if a later write fails.
- `Demolition.queue` sends residents to dismantle a recorded building. `Demolition.removeNow` clears it immediately.
  Both retire the record and undo its script changes on acceptance, leaving shared and changed blocks in place.

### Ship controls

- **Terminals and stations**. The player links redstone link receivers, which become terminals, and station blocks to
  an Anonymous Typewriter aboard (`BlockLinks`; scripts use the `links` state path of the block). The typewriter
  stores both sets of positions as relative offsets. `HubPosts` lets the seated resident operate linked stations
  while holding propulsion terminal leases. With no seated operator, `PostRuns` leaves station work to the
  colony planner, which sends a resident to the station.
- **Flight control**. On a player-built airship the AI agent defines the facility's routines and card from the
  player's instructions. The sortie example in `tests/promo/` supplies its own flight commands. A facility script
  reads the ship's pose and sets a target position or velocity and heading through `HelmServo`'s `setpoint` signal.
  The resident at the typewriter operates the linked drives. `HelmFlight` surveys burners and propeller bearings, `AirshipPilot`
  computes discrete LQR corrections and `PriorityFit` allocates force and torque across terminals. Flight sessions
  are transient.
- **World points**. `Reading.worldPoint` marks an XYZ reading as a world position. Opening the facility menu
  displays a marker there, for example at a pod's predicted landing point.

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
relationship standings are derived from current situations and remembered experiences; only experiences, the housing
of the last sleep, family ties and two trait IDs are saved. Talk only renders these outcomes, drawing on recent events
that domains record in Core's in-memory `ColonyTopics` log. Each speaker in a `Residents.Chat` can draw on a different
source registered through `Residents.install`. Each source supplies only facts the colony may share with its members.

### State tree and scripts

`core/state` exposes the colony as a readable, writable state tree (`StateRegistry`):

```
facilities/<name>   blocks/…   buildings/<id>   districts/<id>
nodes/<name>        fields/<name>   residents/…   …
```

Writes go into a `StateDraft` for preview and apply once confirmed; a `Scope` limits what may be written. The
agent's tools, buildings' `on_built` scripts and the Starlark runtime (`core/script`) all use this tree.

Trusted server-side Java code can use `StateContext.forExtension(colony, id, origin, scope)` without a player.
The id identifies the add-on, the scope limits writes, and operations requiring a player still need one. Assistant tools
and client requests have no access to this context or other privileged Java entry points. On the client,
`AssistantClient.prefill` opens a draft question with an optional selection box for the player to edit and send.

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

## Residents and weapons

- A resident's `ResidentKind` is keyed by its entity type. Ask the kind, through its participations, what a resident
  takes part in; a body's class says only what the body can do. An add-on can register its own entity type with
  Vanilla's `ResidentEntity` as its body and declare a kind under that type's id; without needs (the `living` urge) it
  has no moods, relationships or traits. It registers its own renderer, attributes and Epic Fight patch.
- `WeaponHands` is what a body needs to fight with a weapon: it moves a real item from the pack into the main hand,
  owns the running attack and puts the weapon back. A body also answers there which weapons it can wield, whether it
  fights bare-handed and whether it can crew a weapon station. A kind with only a plain `Body` cannot use weapons.
- `PersonalWeapons` in `core/combat/weapon` chooses, draws and fires; `Weapons` and `Loadouts` hold the adapters.
  `Combatant` is where gameplay joins in: Vanilla installs its own `ArmedCombatant` with mounts, fear, threats and pets.
- A golem's main hand is its own until Folkways draws a weapon. Its own item then waits in a saved attachment and comes
  back whenever the fight ends, a player interacts with the golem, or it dies, leaves the colony or is loaded again.

## Module roles

- **Core holds the engine**: every mechanism above, including stores and walking, with no specific gameplay
  content, plus every third-party adapter under `core.shell.<mod>`. Adapters answer *how* (ports, controls, how a
  weapon fires) and never register trades, zones or work.
- **Vanilla holds resident gameplay**: trades, work such as crafting and cooking, holding kinds, prefab facilities,
  built-in patterns and district kinds, and the gameplay half of each integration under `vanilla.<mod>`, loaded only
  when the target mod is.
- An adapter lives on the layer of the thing it adapts. Core cannot depend on Vanilla, so adapters for human residents
  stay in Vanilla; golems have no needs and live in Core, with their weapons. AE2 and RS2 are
  an exception and live entirely in Core.
- **Extensions** (Airline, Assistant, Talk) build their gameplay on Core's APIs. Only independent gameplay gets its own
  mod. Integrations are optional dependencies; Core checks their versions at startup and disables an unsupported one.
