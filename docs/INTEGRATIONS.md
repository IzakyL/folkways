# Integrations

English · [简体中文](INTEGRATIONS.zh-CN.md)

Folkways works alongside a number of other mods. This page explains what each one adds to a
colony, how to start using it and what to expect. Install **Core and Vanilla** first; all Folkways
jars must come from the same build. Unless a row says *client only*, install the mod on both the
server and every client.

Unqualified versions in the table refer to NeoForge. The [Forge 1.20.1 profiles](../tests/platforms/forge1201/blockwright.toml)
pin Create 6.0.8, AstikorCarts Redux 1.2.5, Modular Golems 2.7.9 and Chisels & Bits 20.1.20.
The Forge build omits Create Simulated, Create: FireFighting Additions, Let it Walk!, Kaleidoscope Orchard and Sable.
Drop pods, Create: Liberate and Lootr support, and Create Aeronautics airship control are available only on NeoForge 1.21.1.

## At a glance

| Mod | Folkways jar | Adds |
|---|---|---|
| [Create](https://modrinth.com/mod/create) [6.0.7,7.0) | Core / Vanilla | Schematic building, trains, elevators, rail laying, ordering through package networks, fan stream readings for facilities |
| Create Simulated 1.3.2+ (also bundled with Create Aeronautics), with Create | Core | Control hubs: an Anonymous Typewriter linking Control Terminals and facility stations to one resident seat |
| [Create: FireFighting Additions](https://modrinth.com/mod/create-firefighting-additions) 0.2.3-beta+ | Core / Vanilla | Extinguishers and hydrant hoses for damage control |
| [Create Big Cannons](https://modrinth.com/mod/create-big-cannons) 5.11.7 (NeoForge), 5.11.4 (Forge) | Core | Facility controls and readings for cannon mounts, autocannons and drop mortars |
| Create: Liberate 26.2.607-fix1 | Vanilla | Optional equipment and effect pods |
| [Lootr](https://modrinth.com/mod/lootr) 1.21.1-1.11.38.127 | Core | Lootr containers stay out of colony storage because their contents belong to individual players; **Loot area** collects the ordering player's personal loot |
| [When Dungeons Arise](https://modrinth.com/mod/when-dungeons-arise) 1.21.1-2.1.68 | — | **Loot area** works on spawners and Lootr containers in bandit villages. |
| [Sable](https://modrinth.com/mod/sable) | Core | Residents live and work aboard sub-levels such as Create Aeronautics ships |
| [Valkyrien Skies 2](https://modrinth.com/mod/valkyrien-skies/version/pOkdwuUh) 2.4.11 (Forge 1.20.1) | Core | Track blocks and residents aboard moving ships |
| [Let it Walk!](https://www.curseforge.com/minecraft/mc-mods/let-it-walk) [0.1.5,0.2) | Core | Walkers as facilities that residents drive to a picked spot |
| NeoForge 1.21.1 — Sable 2.0.6 and Create [6.0.10,6.1) <br> Forge 1.20.1 — Create [6.0.8,6.1) | Folkways Airline (required) | Airport patterns, surveys, towers and moving landing facilities |
| [AstikorCarts Redux](https://modrinth.com/mod/astikorcarts-redux) 1.2.2+ | Core + Vanilla | Cart lines between stations |
| [Chisels & Bits](https://www.curseforge.com/minecraft/mc-mods/chisels-bits) 21.1.33 (NeoForge), 20.1.20 (Forge) | Core | Carved builds and voxel-detail patterns |
| [Kaleidoscope Cookery](https://github.com/KaleidoscopeMods/KaleidoscopeCookery) 1.6.0+ | Core + Vanilla | A working colony kitchen and rice paddies |
| [Kaleidoscope Tavern](https://github.com/KaleidoscopeMods/KaleidoscopeTavern) 1.2.0+ | Core + Vanilla | Vineyards, winemaking and bar counters |
| [Kaleidoscope Orchard](https://modrinth.com/mod/kaleidoscope-orchard) 0.0.2+ | Vanilla | Fruit trees picked or felled, blueberry and strawberry fields |
| [Modular Golems](https://modrinth.com/mod/modular-golems) 3.1.43 | Core | Golems join the colony as workers |
| [TACZ](https://modrinth.com/mod/timeless-and-classics-zero) 1.1.8+ (including 1.2.0) | Core + Vanilla | Residents use guns with real ammunition |
| [Superb Warfare](https://modrinth.com/mod/superb-warfare) [0.8.9.2,0.8.9.3) and Kotlin for Forge 5.x | Core + Vanilla | Residents use guns and crew emplacements |
| [Epic Fight](https://modrinth.com/mod/epic-fight) 21.17.3.1 | Core | Native Epic Fight melee, reactions and animations |
| [Sophisticated Storage](https://modrinth.com/mod/sophisticated-storage) 1.6.17+ | Core | Its containers as stores; crafting and stonecutting upgrades double as workstations |
| [Curios](https://modrinth.com/mod/curios) 9.3.1+ / [Accessories](https://modrinth.com/mod/accessories) 1.1.0-beta.54+ | Core | Accessory slots in equipment profiles, worn with their real effects |
| [Sophisticated Backpacks](https://modrinth.com/mod/sophisticated-backpacks) 3.26.21+ | Core | Placed backpacks as stores; worn backpacks add cargo room, upgrades and music to residents |
| [Storage Drawers](https://modrinth.com/mod/storagedrawers) 13.11.1+ | Core | Drawers as stores, reached directly or through controllers |
| [Functional Storage](https://modrinth.com/mod/functional-storage) 1.5.7+ | Core | Drawers as stores, reached directly or through controllers |
| [Create: Storage (ausmez)](https://modrinth.com/mod/create-storage-neo-forge) 1.3.5+, Create 6.0.7+ | Core | Storage boxes and placed backpacks as stores; controllers for putting goods away |
| [Tom’s Simple Storage](https://modrinth.com/mod/toms-storage) 2.0.8–2.x | Core / Vanilla | A connected inventory network reached through connectors and terminals; ordering from the colony at a terminal |
| [Colossal Chests](https://modrinth.com/mod/colossal-chests) 1.9.1+, CyclopsCore 1.30.1+ | Core | A complete colossal chest as one store |
| [Mekanism QIO](https://modrinth.com/mod/mekanism) 10.7.0+ | Core | A QIO network reached through dashboards |
| [Applied Energistics 2](https://modrinth.com/mod/ae2) 19.0.20-beta–19.x | Core | Terminals as stores, network autocrafting orders, and colony workshops serving the network |
| [Refined Storage 2](https://modrinth.com/mod/refined-storage) 2.0.9–2.x | Core | Grids as stores, network autocrafting orders, and colony workshops serving the network |
| [GeckoLib](https://modrinth.com/mod/geckolib) 4.7.5+ (NeoForge 1.21.1), [4.8.4,5) (Forge 1.20.1) | Vanilla, *client only* | Bedrock-format resident models |
| [Touhou Little Maid](https://modrinth.com/mod/touhou-little-maid) 1.5+ | Vanilla | Maid models as resident looks |
| [FTB Teams](https://www.curseforge.com/minecraft/mc-mods/ftb-teams-forge) 2101.1+ | Core | Hand a colony to a party |
| [JEI](https://modrinth.com/mod/jei) / [EMI](https://modrinth.com/mod/emi) | Core, *client only* | Drag items into Folkways filters |
| [Just Enough Characters](https://www.curseforge.com/minecraft/mc-mods/just-enough-characters) [4.5,6) | Core, *client only* | Pinyin search |
| [Shoulder Surfing Reloaded](https://modrinth.com/mod/shoulder-surfing-reloaded) 5.0.1+ | Core, *client only* | Colony Book aims along its crosshair |
| [Diorama](https://modrinth.com/mod/diorama) [0.13.0,0.16) (NeoForge 1.21.1), 0.15.1 (Forge, NeoForge 26.1.2 and Fabric through 1.21.11) | Core, *client only* | Distant map in the view from above |
| [AppleSkin](https://modrinth.com/mod/appleskin) 2.5.x (Minecraft 1.20.1), 3.0.x (later versions) | Core, *client only* | Its overlays hide in the View from above |
| [Iris](https://modrinth.com/mod/iris) | Core, *client only* | Zone, room and path overlays cast no shader shadows |

### Switching integrations off

Integrations with a verified version range turn on when their mod is installed at a verified version; an installed
version outside the range is disabled, with a warning in the log. `config/folkways_core-integrations.toml` has a
switch for each of them, named by mod id: `create`, `createbigcannons`, `createfirefightingadd`, `simulated`, `modulargolems`, `epicfight`, `chiselsandbits`, `kaleidoscope_cookery`, `kaleidoscope_tavern`, `kaleidoscope_orchard`, `astikorcartsredux`, `lootr`, `tacz`, `superbwarfare`, `jecharacters` and `let_it_walk`. Set one to `false` and restart to disable
that integration.

Sophisticated Storage and Backpacks also need Sophisticated Core 1.5.33+; Functional Storage needs
Titanium 4.0.52+. AE2, Refined Storage and Tom’s Simple Storage are supported up to, but not including,
their next major version; the other storage mods have no upper bound.

Sneak and scroll to switch Colony Book gestures. Left-click an object to take it in or release it.
To select an area, left-click two opposite corners. To draw a path, left-click each point in turn.
Right-click when finished to choose what the area or route is for. Where a **lesson** is mentioned, find it in the colony panel's **Lessons** tab.

## Building and transport

### Create

Residents keep out of moving contraptions. With Create installed:

- **Schematics.** Place a schematic with Create's tools while holding the Colony Book in the other hand, then
  choose **Hand Off**. Builders work through it like any other build order, even in creative, and **Auto repair**
  can look after the result.
- **Trains.** With the book in the off hand, use a Train Schedule on the driver's seat of a train without one.
  Residents with the **Drive** trade run it and others ride as passengers. It needs at least two named stations and
  only time-based waits. Use an empty hand on the seat to take the schedule back.
  For additional operations, ask the AI agent to define a facility around the train. For example, a facility can
  send a destination to the driver or have a resident load a dropped item within three blocks of a cargo port.
- **Elevators.** Left-click a powered Create elevator's pulley with **Take in** picked. Residents walk in, ride
  and walk out; landings must be clear and walkable.
- **Rail laying.** Draw a path with **Pattern** picked and choose **Railway**, or paint a **Railway** district.
  Residents grade the route, tunnel, bridge and lay connected Create track; runs must be straight or 45° diagonal,
  with gentle grades and bends of 90° or less.
- **Ordering through a package network.** With **Take in** picked, left-click a Stock Ticker or stock link to take
  its network on, and frogports or postboxes to use them for delivery. A resident with the **Dispatch** trade staffs
  the desk beside the Stock Ticker; the **Dispatch** page lists anything that blocks the network.
- **Cranks and valve handles.** A resident can turn a Hand Crank or Valve Handle a set number of times, so a
  facility can open a door or swing a bearing it drives.
- **Control hubs.** Needs Create Simulated, which Create Aeronautics bundles. Craft an **Anonymous Typewriter** from
  a **Linked Typewriter** (and back). Right-click empty-frequency Redstone Link receivers with it to convert them
  to **Control Terminals**. Right-click a facility station with a button or world-point control to link it,
  and repeat to unlink it. Place the typewriter and put a Create seat against its marked face. A facility can
  call a resident to that seat to operate the terminals. The seated resident can also operate linked stations,
  including launch tubes, without interrupting a flight. If the seat is empty, station orders send a resident
  to the station itself. Breaking the typewriter restores the receivers.
  Scripts set the full list of terminal and station cells in the same structure through `blocks/<realm>/<x>,<y>,<z>/links`.
- **Fan streams.** A facility built around an encased fan can read what its stream does at a depot or belt.

Lessons: Rail, Dispatch, Elevators and Handing a Create schematic to the colony.

### Create: FireFighting Additions

Turn on **Borrow and refill firefighting tools** in a damage-control zone's settings. Workers then prefer a supplied
hydrant cabinet, or borrow an extinguisher and refill it with water from the zone, fluid tanks or colony stores.

### Create Big Cannons

On Forge use CBC 5.11.4 with Create 6.0.8 and Ritchie’s Projectile Library 2.1.1.
On NeoForge use CBC 5.11.7 with Create 6.0.7 through 6.0.x and Ritchie’s Projectile Library 2.1.2. Residents work a Cannon
Mount, autocannon or drop mortar as a player does by hand, once the AI agent has made it a facility. Attach
a Hand Crank to each axis a resident needs to aim. Residents load within CBC's own safety limits; breeches and the
Cannon Loader are worked through the player's own levers and gearshifts, or loaded at the muzzle. Colony fire control
avoids colony entities and blocks.

### Drop pods

With Create on NeoForge 1.21.1, Vanilla adds the **Launch Tube**, **Crew Pod** and **Supply Pod**, usable aboard Sable ships.
Only a Create **Mechanical Piston** or **Sticky Mechanical Piston** can push a pod into the tube.
A nearby container cannot load it. Each tube has its own `fire` control and predicted landing point.
Ask the AI agent to define a facility that shows the landing point and lets you order a resident to fire.

A facility can bind several tubes and fire them individually or together. Redstone can also trigger a tube.
Members who ride in separate Crew Pods stay in the same squad. Each member holds at their own landing site
as soon as they leave the pod.

On impact, a Supply Pod sinks into the ground and rises back up as a temporary store for the launch tube's colony. Residents can collect supplies
there until the pod expires. Breaking the pod or letting it expire drops the remaining items.

Residents stand in the Crew Pod. On impact, the pod sinks into the ground, its roof slides open and a platform lifts the resident to the surface. From a hovering ship, pods descend at three blocks per tick, matching the default Liberate speed.
Vanilla optionally supports Create: Liberate 26.2.607-fix1 for the **Emplacement Pod**.

### Shipboard machinery

Build the mechanism and ask the AI agent to define a facility around its controls. A resident needs a way to
reach the controls, even for an automatic trigger. For example, put a stone button on top of a downward-facing
dispenser loaded with TNT and leave the space below clear. A resident presses the button to drop one primed TNT.
For a powered Create rope pulley, wire levers to the clutch and gearshift so residents can stop and reverse it.
The mechanism determines where the basket stops. For guns, see [Create Big Cannons](#create-big-cannons).
You can also link the button to the Anonymous Typewriter so the pilot can press it while flying.
Residents on high ground can spot enemies farther away and report them to colony fire control.

### Sable

On Minecraft 1.21.1, install Sable 2.0.6 for your loader (Fabric or NeoForge) on the server and all clients.

Residents walk onto and off ships and other sub-levels and keep working aboard while they move; registered blocks
travel with the ship. Residents can hop between safe footholds within four blocks to cross between structures or to
the shore.

### Valkyrien Skies 2

On Forge 1.20.1, install Valkyrien Skies 2.4.11 and Kotlin for Forge on the server and every client.
Core tracks blocks relative to the ship so it can find them as the ship moves or turns.
To disable this integration, set `valkyrienskies` to `false` in `config/folkways_core-integrations.toml` and restart.

For a Create Aeronautics airship on NeoForge 1.21.1, tell the AI agent how you want residents to fly it. For example, ask for a
facility that lets you pick a destination on the ground while keeping the current altitude. The facility defines
which orders appear in **Control**. Registering a barrel aboard or linking a typewriter creates no flight menu.

Link a separate receiver to the Anonymous Typewriter for each drive. Place one directly on each hot air burner
(one burner per balloon) and one on the clutch of each powered, running propeller. A resident operates the drives
from the typewriter seat. Leaving the seat cuts the signals.

For automatic control, the ship needs about 10% spare lift, balanced thrust in both directions along both
horizontal axes and the ability to turn both ways. The controller supports up to 64 drives. Lift decreases with
altitude. Let the balloons fill before casting off and secure the ship before releasing control. You handle
moorings and obstacle clearance. If the mass changes, the controller checks whether the drives can still balance
the ship. Automatic control ends if this check fails, a drive loses power or the ship unloads.

### Let it Walk!

Supports Let it Walk! 0.1.5 through 0.1.x on Sable 2.0.6 and Create 6.0.10. Residents stand, walk and sit on a
walker's deck while it walks. Once the AI agent has made a walker a facility, select it in **Control** mode
and right-click the ground; a resident at the Pilot Controls drives it there. The crew must already be aboard.
Jumping, flight and the Remote Controller are left to players.

### Airports (Folkways Airline)

Airline adds airport drawing patterns, surveys, towers, runways, helipads, taxiways and stands. On NeoForge 1.21.1
it requires Create 6.0.10 through 6.0.x and Sable 2.0.6, including support for moving airports on Sable structures.
On Forge 1.20.1, fixed airports require Create 6.0.8 through 6.0.x. To build an airport aboard a moving ship,
also install Valkyrien Skies 2.4.11 and enable its integration in Core.

Runways are numbered by heading and marked like real ones. Connected pavement is taxiable, and unreachable
stands or runways are reported. A tower is staffed while a resident sits in its seat. Superb Warfare departures
and landings queue for the runway in request order. Bookings are not saved.

### AstikorCarts Redux

Draw a path and choose **Cart line**. Each point is a station, up to 16; pick the cart type and **Out and back** or
**Loop**. The colony makes or takes a cart and sets it at the first station. Hauling residents pull hand carts; supply
carts need a tamed adult horse from a pasture. The cart stops at every station to load and unload colony deliveries.
A resident who goes to eat, sleep or off duty leaves the hand cart and its goods standing there; whoever takes it up
next finishes the lap.
Routes need wide gateways and room at corners; jumps, drops and climbs are refused, and carts do not ride trains or
elevators.

If a facility offers a destination order, the animal pulling the cart takes it directly. A horse can go
alone or with a resident riding it. The cart refuses the order if it has no puller or a player is driving.
Loading works like [loading a train carriage](#create). A facility can also raise, lower and stock a plow.

Lesson: Cart lines: stations and laps.

### Chisels & Bits

Builders make chiselled shapes out of whole blocks, losing a little material to rounding. Bundled patterns include a
torii, rotunda, Gothic cloister, pavilion, arch bridge, rampart and curved gallery. **Capture blueprint** in the
construction selection tools saves a selected area as a blueprint, managed on the **Blueprints** tab.

Upgrading from the older Folkways × Chisels & Bits jar: see the note under [Mods](../README.md#mods).

## Storage and carried equipment

### Storage versions on Forge 1.20.1

Use the Forge builds for Minecraft 1.20.1. The [Forge profiles](../tests/platforms/forge1201/blockwright.toml) pin Storage Drawers 12.15.1,
Functional Storage 1.2.14 with Titanium 3.8.37, Sophisticated Storage 1.5.29 and Backpacks 3.26.27 with
Sophisticated Core 1.5.47, and Colossal Chests 1.8.7 with CyclopsCore 1.22.5. Create: Storage 1.2.7 supports
storage boxes, placed backpacks and controllers. Its Forge build lacks reserve storage boxes and the compacting
upgrade for simple boxes.

The network profiles use Mekanism 10.4.16, AE2 15.4.12 with GuideME 20.1.15, Tom’s Simple Storage 1.7.1
and Refined Storage 1.12.4. In Refined Storage 1, a colony starts an order only when the crafting queue is empty.
Workshop processing patterns can have up to nine inputs and nine outputs, with 1–64 items per entry. Each ingredient
uses a single matching item. The Refined Storage 2 instructions below apply to NeoForge 1.21.1.

### Lootr

With **Loot area**, the squad opens Lootr chests, trapped chests, barrels and shulker boxes for the player who
gave the order. Lootr marks the container as opened for that player when a member reaches it. The squad takes
only what fits in its packs, leaving the block and other players’ copies intact. The player must stay online.
Minecarts are outside the search, and personal containers cannot be registered as colony stores.

### Stores from storage mods

Take in a supported container with the Colony Book like any chest. Residents obey the mod's own locks, filters and
slot limits. An upgrade or mode that processes, converts, generates or voids items makes the container unusable; its
outline and store page show why, and nothing is deleted. Modpacks can admit or refuse other containers with block
tags ([Data packs](DATAPACKS.md#tags)).

Registering a controller or other access point registers every store behind it, and newly connected members join on
their own. Residents may send goods through the network when that saves walking.

- **Sophisticated Storage / Backpacks:** placed containers and backpacks are stores; controllers and storage IO are
  access points. Crafting, stonecutting and smithing upgrades work as workstations with Vanilla.
- **Storage Drawers / Functional Storage:** each drawer is a store; controllers and extensions are access points.
  Fabric 1.20.1 and 1.21.1 use [Functional Storage Fabric 2.0.1](https://modrinth.com/mod/functional-storage-fabric) without Titanium.
- **Create: Storage:** storage boxes and placed backpacks are stores; its controller only takes goods in.
  On Fabric 1.20.1, use [Create: Storage Refabricated 0.22](https://modrinth.com/mod/create-storage-refabricated)
  with Create Fabric 6.0.8.1. Refabricated requires Java 21 on both the server and client.
- **Tom’s Simple Storage:** connectors and terminals are access points. With Vanilla, a registered terminal gets
  **Colony goods**, to order anything the colony can make **Once** or **Keep in stock**, and **Colony orders**, to
  follow or cancel those requests.
- **Colossal Chests:** a complete chest is one store.
- **Mekanism QIO:** take in a QIO Dashboard; it and its drives must be in one dimension. QIO crafting is not used.
  For QIO on Fabric 1.20.1, install [Mekanism for Fabric 0.1.1.12](https://modrinth.com/mod/mekanism-for-fabric) with Cloth Config.

### Applied Energistics 2 and Refined Storage 2

Take in ME terminals, crafting terminals or ME chests (AE2), or Grids and item Storage Monitors (RS2); every device on
one network shares one pool of colony stock, and residents can order network autocrafting there. Enable the
**Network crafting** trade (off by default) to let the network use colony Workshop recipes: residents collect the
inputs, process them and return the products. A device's facility card, under **Facilities**, governs storing,
taking, crafting orders and the **Item filter**, and under **Whole network** how many crafting CPUs colony orders may
use.

### Equipment profiles, accessories and backpacks

Each resident follows one **Equipment profile**: worn slots plus an inventory list of weapons, ammunition and supplies
with target counts. **Ride a horse** has residents fetch a pasture horse and saddle. Residents fetch everything from
stores and return surplus.

- **Curios / Accessories:** residents get the same accessory slots as players, and worn items give their real effects.
- **Sophisticated Backpacks:** a resident may wear a backpack in the chest slot and in a `back` accessory slot. Worn
  backpacks add their inventory to the resident's own; crafting, pickup, magnet, feeding and jukebox upgrades work as
  for players.
- Worn accessories and backpacks drop once, with their contents, when a resident dies or leaves a razed colony.

## Food and drink

### Kaleidoscope Cookery

Take in appliances as **Kitchen stations** and keep the **Kitchen** page in view. Order the finished dish you want;
residents with the **Craft** trade plan every step in between. Residents also farm flooded rice plots and share kitchen
tools. Heat sources must be lit and sheltered, and stir-fries burn if left too long. Residents serve dishes on native dining tables, shared by every chair around adjacent tables.

Lessons: twelve lessons in the **Kitchen** folder.

### Kaleidoscope Tavern

Requires Kaleidoscope Cookery. Residents raise pergolas on grape plots, then press, ferment and
bottle wine. Take in bar counters inside a dining area and choose **Bar drinks**; residents
stock them and diners drink there. Barrels need a way onto their top, and the colony needs
buckets and empty bottles in store.

Lesson: Tavern: from the vineyard to a glass of wine.

### Kaleidoscope Orchard

Requires Kaleidoscope Cookery and Kaleidoscope Tavern. A farm plot can grow fruit trees, blueberries and
strawberries. Orange, kiwi and lemon trees also take one of their fruit as a graft, so keep some in store. Each tree
is listed twice among the crops: **(fell)** fells and replants it, **(pick fruit)** picks ripe fruit and lets it bear
again. Residents hoe drained soil around the roots back to dirt; water beside the roots, which they do not bring,
gives bigger harvests.

## Residents and defense

### Modular Golems

With **Take in** picked, left-click a golem you own to admit it, then click again to release it.
Golems take trades by kind. Metal golems haul, build and patrol. Dog golems haul and patrol.
Humanoid golems can also craft, drive trains and dispatch. Golems never eat or sleep but keep
working hours like other residents, and their skills do not grow. They patch themselves up with repair items from their pack.

Humanoid golems use the weapons of an **Equipment profile** as people do, and can staff sentry posts and crew weapon
stations. The item you gave a golem stays its own and returns to its hand after a fight. Metal golems use only weapons
made for them and otherwise fight bare-handed; dog golems always do. A profile whose weapons a golem cannot use is
refused, or the golem is named when a whole group is given one. A golem that dies drops its pack.

Lesson: Golems: put your Modular Golems to work.

### TACZ and Superb Warfare (Core and Vanilla)

On Forge 1.20.1 the optional combat profiles target TACZ 1.2.0-hotfix2, Superb Warfare 0.8.9.2 and Epic Fight 20.15.3.
Use the Forge builds of these mods. The [Forge profiles](../tests/platforms/forge1201/blockwright.toml) default to GeckoLib 4.8.6 on
the client for thread-safe animation variable lookup during parallel model loading. With Superb Warfare 0.8.9.2,
install Kotlin for Forge 4.13.0 and GeckoLib 4.8.4 on both sides instead. Its client mixin reads model timing fields
removed in GeckoLib 4.8.5. Install only one version of GeckoLib at a time.

Put a supported gun in an **Equipment profile**'s inventory list, assign residents and keep matching ammunition in
colony stores, then staff patrol routes or sentry posts or command residents directly. Residents load only real rounds
and fire at the gun's own pace. Same-colony entities and member players cannot damage one another, and automatic fire
avoids colony entities and blocks.

- **TACZ:** default `tacz:` guns; not explosive, incendiary or infinite ammunition. Servers can adjust allowed guns and
  range in `folkways_core-tacz-server.toml`.
- **Superb Warfare** (only the verified 0.8.9.2 line): Glock 17, MP5, AK-47, M4, M870 and SVD, plus the MK-42, BL-132,
  MLE-1934, FH-77BW, mortar and HPJ-11 emplacements. Point at an emplacement and choose **Independent weapon
  station**, or place it inside a sentry post; the operator keeps it supplied with carried shells. An independent
  weapon station has its own card with **Aim** and **Fire**.

Enable **Vehicle crew** for residents who may crew a Superb Warfare vehicle. The **Vehicle profile** page sets
each vehicle type's required seats, crew equipment and supplies. Driver and armed seats are crew posts by default.
Other seats take passengers who need no trade. **Board** fills empty crew posts and **Release ownership** gives
up the vehicle.

A crewed vehicle comes with a card. Ground vehicles and helicopters offer **Move**, **Attack** and **Stop**, fixed-wing
aircraft **Loiter**; aircraft also land and change altitude, and vehicles that have them offer boost and decoys.
Right-click runs the default command; hold Shift to queue places, and pick an
earlier one again to patrol the loop. **Land** lets you pick an airport when there are
several. Several selected vehicles show the commands they share. Aircraft use colony
airports for takeoff and landing. Ask the AI agent for a facility of your own when you want other operations.

### Epic Fight

Residents armed with melee weapons that Epic Fight recognizes use its native strikes, hit reactions, stun and poses;
Bedrock models use its skeleton when GeckoLib is installed. Residents do not dodge, raise shields or fight bare-handed
with Epic Fight moves.

### GeckoLib and Touhou Little Maid

GeckoLib lets residents use Bedrock-format models from the **Look pool** tab; without it these looks fall back to a
skin. With Touhou Little Maid, built-in maids and installed model packs appear in the look pool, one by one or by pack
(GeckoLib needed on the client). Models with Winefox-compatible bones also play the residents' work and leisure
motions.

## Colony management and interface

- **FTB Teams:** on the **Members** tab, the founder can **Hand to FTB team**. Members are then
  managed through the party, and the party owner holds the founder's rights and can take the
  colony back.
  On Fabric, use FTB Teams 2001.3.2 for 1.20.1, 2101.1.12 for 1.21.1 or 2111.1.1 for 1.21.11,
  with FTB Library and Architectury. On NeoForge 26.1.2, use FTB Teams 26.1.2.5 with FTB Library 26.1.2.13.
- **JEI / EMI:** drag items from the recipe viewer into Folkways filter and picker slots.
- **Just Enough Characters:** pinyin search in item and folder pickers, Workforce and Storage.
  If the integration is disabled or incompatible, literal text search still works.
  Pinyin works with [picker syntax](DATAPACKS.md#config-files) and with name searches on the Workforce and Facilities pages, such as `name:zhang`.
- **Shoulder Surfing Reloaded:** the Colony Book aims along its third-person crosshair.
- **AppleSkin:** its overlays are hidden with the health and food bars in the View from above.
- **Iris:** with a shader pack, Folkways zone, room and path overlays do not cast shadows.

### Diorama

Scroll out in the view from above to flatten the perspective and then fade into Diorama’s map.
Continue zooming and panning the map, or scroll back in to return to the terrain. Trains, contraptions and Sable
ships show on the map where they are. Without Diorama, the view stops at the edge of the rendered terrain. The zoom bar
at the right edge shows which stretch the view is in
(**3D**, **Tabletop**, **Map**) and can be dragged or clicked instead of scrolling. The integration uses Diorama’s
experimental MapView API.

## AI agent

Folkways Assistant provides an AI agent powered by a large language model (LLM).
With the mod installed on both client and server, click the agent icon on a colony screen,
or bind **Open AI agent** in Controls. Under **Settings**, start from a provider preset (such as OpenAI,
Anthropic, Google Gemini, DeepSeek or a local model server) or Custom, edit the protocol, base URL and model, and set
an API key if the endpoint needs one. Then ask things like "Why is Anna idle?" or "What is the colony short of?"

- **Privacy.** The agent runs on your client and sends your questions and the colony data it reads to the provider
  you configured. Credentials stay on the client, in `config/jpi-mini/`; agent settings are in
  `config/folkways-assistant.json`.
- **Changes.** The agent presents changes group by group in the **Review changes** window with **Locate**,
  **Confirm** and **Reject**, and marks each pending change in the world until you decide. **Auto-approve: General settings** can
  approve ordinary settings changes; facility definitions, facility parameters and colony scripts always need your
  confirmation. In creative, a build can also be finished at once.
- **Images.** The agent photographs nearby views to check its drafts; turn off **Model supports images** in
  **Settings** for a text-only model.
- **History.** Conversations are saved on this client per world or server and per player. Open **History** to resume
  one, or ask the agent to look up earlier conversations.
- **Player-built facilities.** Ask the agent to designate a machine, such as an iron gate worked by a lever or a
  door raised by a valve handle. It works out which control does what without moving the machine, marking what it
  reads in the world. A facility's card, from **Facilities** or **Control**, runs its routines, shows readings and
  changes parameters. Machines that turn goods into others can become workshops for orders, custom lifts and ferries
  can carry residents, and residents walk through such a gate while it is open. Saved facilities work for every
  member, with or without the agent.
- **Vehicles.** Ask the agent to bind a facility to a loaded colony vehicle, such as a Superb Warfare vehicle,
  a hitched cart or a Create train. Specify which operations to put on the card. For example, you can ask for
  a cart that accepts loading orders only.

## Resident talk

Folkways Talk shows residents' everyday conversations and remarks about their mood as speech bubbles, drawn from
what actually happened to them. Dialogue comes from templates by default. To have a language model write it, enable
it in the Talk settings and pick a **Conversation profile** (shared with the agent, or added under **Manage AI
profiles**). The client then sends visible speakers' state and nearby recent colony events to that provider. The
model is instructed not to invent concrete details.
