# Integrations

English · [简体中文](INTEGRATIONS.zh-CN.md)

Folkways works alongside a number of other mods. This page explains what each one adds to a
colony, how to start using it and what to expect. Install **Core and Vanilla** first; all Folkways
jars must come from the same build. Unless a row says *client only*, install the mod on both the
server and every client.

## At a glance

| Mod | Folkways jar | Adds |
|---|---|---|
| [Create](https://modrinth.com/mod/create) [6.0.7,7.0) | Core / Vanilla | Schematic building, trains, elevators, rail laying, ordering through package networks, fan stream readings for facilities, drop pods |
| Create Simulated 1.3.2+ (also bundled with Create Aeronautics), with Create | Core | Control hubs: an Anonymous Typewriter linking Control Terminals to one resident seat |
| [Create: FireFighting Additions](https://modrinth.com/mod/create-firefighting-additions) 0.2.3-beta+ | Core / Vanilla | Extinguishers and hydrant hoses for damage control |
| [Create Big Cannons](https://modrinth.com/mod/create-big-cannons) 5.11.7 | Core | Facility controls and readings for cannon mounts, autocannons and drop mortars |
| Create: Liberate 26.2.607-fix1 | Vanilla | Optional equipment and effect pods |
| [Sable](https://modrinth.com/mod/sable) | Core | Residents live and work aboard sub-levels such as Create Aeronautics ships |
| [Let it Walk!](https://www.curseforge.com/minecraft/mc-mods/let-it-walk) [0.1.5,0.2) | Core | Walkers as facilities that residents drive to a picked spot |
| Sable 2.0.6 / Create [6.0.10,6.1) | Folkways Airline (required) | Airport patterns, surveys, towers and moving landing facilities |
| [AstikorCarts Redux](https://modrinth.com/mod/astikorcarts-redux) 1.2.2+ | Core + Vanilla | Cart lines between stations |
| [Chisels & Bits](https://www.curseforge.com/minecraft/mc-mods/chisels-bits) 21.1.33 | Core | Carved builds and voxel-detail patterns |
| [Kaleidoscope Cookery](https://github.com/KaleidoscopeMods/KaleidoscopeCookery) 1.6.0+ | Core + Vanilla | A working colony kitchen, rice paddies and seed gathering |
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
| [GeckoLib](https://modrinth.com/mod/geckolib) 4.7.5+ | Vanilla, *client only* | Bedrock-format resident models |
| [Touhou Little Maid](https://modrinth.com/mod/touhou-little-maid) 1.5+ | Vanilla | Maid models as resident looks |
| [FTB Teams](https://www.curseforge.com/minecraft/mc-mods/ftb-teams-forge) 2101.1+ | Core | Hand a colony to a party |
| [JEI](https://modrinth.com/mod/jei) / [EMI](https://modrinth.com/mod/emi) | Core, *client only* | Drag items into Folkways filters |
| [Just Enough Characters](https://www.curseforge.com/minecraft/mc-mods/just-enough-characters) 4.5+ | Core, *client only* | Pinyin search |
| [Shoulder Surfing Reloaded](https://modrinth.com/mod/shoulder-surfing-reloaded) 5.0.1+ | Core, *client only* | Colony Book aims along its crosshair |
| [AppleSkin](https://modrinth.com/mod/appleskin) 3.0+ | Core, *client only* | Its overlays hide in the View from above |
| [Iris](https://modrinth.com/mod/iris) | Core, *client only* | Zone and path overlays cast no shader shadows |

Core enables Modular Golems, Epic Fight and Chisels & Bits for the verified versions in the table.
Folkways Vanilla adds Epic Fight combat and rendering for human residents when Core enables the integration.
Set `modulargolems`, `epicfight`, `chiselsandbits`, `kaleidoscope_cookery`, `kaleidoscope_tavern`,
`kaleidoscope_orchard` or `astikorcartsredux` to `false` in `config/folkways_core-integrations.toml`
and restart to disable an integration. Core logs a warning when it detects an unsupported target version.

Sophisticated Storage and Backpacks also need Sophisticated Core 1.5.33+; Functional Storage needs
Titanium 4.0.52+. AE2, Refined Storage and Tom’s Simple Storage are supported up to, but not including,
their next major version; the other storage mods have no upper bound.

Sneak and scroll to turn the Colony Book to a gesture: taking in registers or releases what you left-click,
marking out frames a box and drawing draws a line; right-click a finished shape to choose the area or route it
becomes. Where a **lesson** is mentioned, find it in the colony panel's **Lessons** tab.

## Building and transport

### Create

Core keeps residents from walking into moving contraptions. With Create installed, Core and Vanilla enable the following features.

- **Schematics.** Place a schematic with Create's tools while holding the Colony Book in the
  other hand, then choose **Hand Off**. Decide whether to keep or dig out whatever stands in the
  blueprint's empty cells, and whether **Auto damage control** looks after the result. Builders work through it like any other build order; nothing appears
  instantly, even in creative. The completed order warns you if the drawing is too large for automatic damage control.
- **Trains.** With the book in the off hand, use a Train Schedule on the driver's seat of a train
  without one. Residents with the **Drive** trade run it, and other residents ride it as
  passengers. The conductor stands duty in the native cab for the ride. The train needs at least two stops, each a single named station, and only
  time-based wait conditions. Use an empty hand on the seat to take the train back. A delegated train is also a
  facility: its freight carriages offer item ports, and `move_to` sends it to a station by name or nearest coordinates.
- **Elevators.** Build a powered Create elevator, then left-click its pulley with **Take in** picked.
  Residents walk in, ride and walk out. Capacity comes from the clear floor area, and landings
  must be clear and walkable.
- **Rail laying.** Draw a line with **Pattern** picked and choose the **Railway** pattern. Residents grade the route,
  tunnel through hills, bridge rivers and lay real, connected Create track. Runs must be straight
  or 45° diagonal, with gentle grades and bends of 90° or less. With Create installed, the district tool also
  offers a **Railway** district: paint a band and the same pattern lays track along its middle, crossing roads and
  streets on the level.
- **Ordering through a package network.** With **Take in** picked, left-click a Stock Ticker or stock
  link to take its network on, and frogports or postboxes to use them for delivery. A resident
  with the **Dispatch** trade staffs the desk beside the Stock Ticker, enabling network orders. The **Dispatch**
  page lists anything that stops the network from being used. Registered stores on the network contribute
  ordinary colony stock. Dispatch reserves goods from their source stores for packaging, and parcels in
  transit are collected by their assigned orders.
- **Cranks and valve handles.** A Hand Crank or Valve Handle can be a facility control. A resident stands at it and
  turns it a set number of uses, forward or backward, so a routine can open a door or swing a bearing that the
  handle drives. A valve handle will not turn while another source drives its network.
- **Control hubs.** Needs Create Simulated, which Create Aeronautics bundles. Craft an **Anonymous Typewriter**
  from one Simulated **Linked Typewriter**, and craft it back the same way. Hold it and right-click empty-frequency Redstone Link receivers, then place it to bind the converted **Control Terminals**. Put a
  Create seat against the marked face. A facility run can call a resident to that seat to operate the terminals.
  Vacant terminals return to level 0, emitted as strength 15 beside an Adjustable Chain Gearshift or Analog
  Transmission. Unlike Simulated's Linked Typewriter, each terminal is linked to its typewriter directly, with no
  frequencies or bound keys. Breaking the typewriter restores its receivers. Scripts, including a drawing's
  `on_built`, can set the same links through the state path `blocks/<realm>/<x>,<y>,<z>/links`: a list of terminal
  cells in the typewriter's own structure. Empty-frequency receivers are converted, and deleting the path restores them.
- **Fan streams.** A facility can read what an encased fan's stream does at a depot or belt in its line and how
  many items held there it can still change, so a facility built around a fan can work with it.

Lessons: Rail, Dispatch, Elevators and Handing a Create schematic to the colony.

### Create: FireFighting Additions

Damage-control workers prefer a hydrant cabinet supplied with a hose, nozzle and water;
otherwise they borrow an extinguisher. They refill extinguishers from water sources in the zone,
fluid tanks or water stored in the colony. Turn on **Borrow and refill firefighting tools** in the
damage-control zone's settings. Only water is used.

### Create Big Cannons

Core supports CBC 5.11.7 for NeoForge 1.21.1, with Create 6.0.7 through 6.0.x and
Ritchie’s Projectile Library 2.1.2. Residents work a regular Cannon Mount as a player does by hand: big cannons
offer `aim`, a `fire` pulse and a `breech` port (or a `muzzle` port and `ram` pulse), autocannons `aim`, `fire` and
an `ammo` port, and drop mortars `aim` and `ammo`. Attach a Create Hand Crank to each axis a resident needs to aim.
Residents load projectiles, charges and Big Cartridges within CBC's own safety limits, and refuse an overload with
its reason. Sliding and screw breeches and the Cannon Loader are worked through the player's own levers, clutches
and gearshifts, or loaded at the muzzle. The optional `@std//ballistics` module lays, loads and fires a cannon from
its reported geometry and munitions, also aboard Sable sub-levels and walkers. A routine that publishes an
engagement can take assignments from colony fire control, which avoids colony entities and blocks; blasts follow
CBC's native rules. Set `createbigcannons = false` in `config/folkways_core-integrations.toml` and restart to
disable the adapter.

### Create: Liberate

Vanilla optionally supports 26.2.607-fix1. Emplacement Pods accept DEFENSIVE. ORBITAL, EAGLE, MISSION, SUPPORT_WEAPON and EQUIPMENT stratagems are not carried by pods.
The Emplacement Pod is drawn in Liberate's own style and fires from the same Drop Launch Gate as the Crew Pod; the gate and the Crew Pod keep their industrial look.
The Drop Launch Gate responds to a facility's `fire` pulse or redstone; it has no card of its own.

### Sable

The two-block Drop Launch Gate can be fitted to Sable ships and follows the ship’s orientation.
Pods load through its top using contraptions or the CBC Cannon Loader when installed.
A loaded pod leaves the bottom of the tube when fired.

Residents walk onto and off ships and other sub-levels, keep working aboard while they move, and
registered blocks travel with the ship. Residents can teleport between safe footholds within four blocks
when crossing between structures or between a structure and the shore, even while the structures are moving.
Projected gates on a deck offer walking routes only while their opening conditions hold.

Blueprints and patterns placed on a ship are built into it, by residents or by creative printing. When handing a
drawing over, **Build as a Sable ship** lays a new ship where it is placed instead, with no glue or physics
assembler: the ship is held still while it is built and stays moored once complete, until it is launched with the
building's `launch` action (state path `buildings/<id>/actions/<name>`, `{"do": "launch"}`).

A ship can also grow from modules. Marking a box aboard offers the modules of a ship style, such as Vanilla's
`airship` (with Create and Create Simulated): the module docks at the nearest socket it can join, and corridors and shafts
are built to the sockets already aboard before it. Completed modules link their own terminals wirelessly to the helm.
With Create Aeronautics and its bundled Offroad, the airship's flight modules are working machines: the **Ship power
room**'s portable engine burns fuel fed through its hopper and drives the ship's shafts, a **Propeller engine**'s sails
assemble into a spinning propeller while its clutch is closed, a **Lift balloon**'s hot air burner fills its envelope,
and **Landing gear** hangs tyred wheel mounts under the deck. From the helm, the crew stops the propellers, sets the
burners' heat, and brakes and steers the wheels.
The ship's card says which modules cannot be walked to, which sockets are not joined, which terminals have no helm,
and what the control linkage refuses, with the ship's mass and centre of mass; none of
it stops a module being placed.

### Let it Walk!

Core supports Let it Walk! 0.1.5 through 0.1.x on Sable 2.0.6 and Create 6.0.10. A walker's hull is
a Sable sub-level, so residents stand, walk about and sit in Create seats on its deck while it walks.
With the colony assistant, name a walker as a facility over its hull: its Pilot Controls expose `destination`, action
keys, height, lean and limbs, and its Walker Core exposes `park`. Select the walker in Control mode and right-click
the ground; a resident at the Pilot Controls drives it there. The crew must already be aboard, and a walk cannot be
redirected until it ends. Jumping, flight and the Remote Controller are left to players. Set `let_it_walk = false`
in `config/folkways_core-integrations.toml` and restart to disable the adapter.

### Airports (Folkways Airline)

Airline provides airport drawing patterns, surveys, towers, runway and helipad geometry, taxiways and stands.
Sable supports moving airport frames. Core controls Superb Warfare vehicles using the shared landing-site geometry.
Airline requires Create 6.0.10 through 6.0.x and Sable 2.0.6. A claimed tower is staffed while a resident is on duty in its seat.

Runways and taxiways accept any level heading. Runways are numbered by heading (with L/C/R for parallels) and marked
with white edge lines, threshold stripes and centreline dashes. Stands are marked on continuous gray aprons by a
yellow lead-in and a white stop line, and helipads by a white border and H. Connected pavement is taxiable, and
unreachable stands or runways are reported. Surveys keep up with changes to the airport; an airport in unloaded
chunks is unavailable for dispatch until it can be surveyed again.

Airport bookings queue Superb Warfare combat departures (including catapults) and landings in request order. Without Airline, Vanilla keeps a local runway queue. Bookings are not saved.

### AstikorCarts Redux

A loaded cart held by the colony or hitched to a colony resident or animal appears as a facility. Its card moves
the hitched mob to a ground position. The `deposit` routine loads dropped items within three blocks of its
cargo port. Cart lines continue to use their own dispatch and can issue their next navigation order to the puller.

Core exposes each cargo cart's inventory as an item port in facility control discovery. Vanilla's cart lines use
that port to load and unload at stations.

A plow facility also exposes `plowing/<uuid>` to engage its blades and read their state, and `tools/<uuid>`
to load and unload its three native slots. A routine can engage the plow, use its destination part to move
the hitched puller, then disengage it. AstikorCarts applies the installed tools and their durability rules.
Players can toggle plowing with a right-click and open the slots with a sneak-right-click.


Draw a line in the colony and choose **Cart line**. Each point is a station, up to 16. Pick the
cart type and whether it runs **Out and back** or as a **Loop**. The colony makes or takes a cart and
sets it at the first station. Hauling residents pull hand carts. Supply carts need a tamed adult horse
from a pasture. The cart stops at every station to load and unload colony deliveries. Routes need wide
gateways and room at corners; jumps, drops and climbs are refused. Carts do not ride trains or elevators.

Lesson: Cart lines: stations and laps.

### Chisels & Bits

Builders make chiselled shapes out of whole blocks, losing a little material to rounding. Bundled
patterns include a torii, rotunda, Gothic cloister, flying-eave pavilion, stone arch bridge,
rampart and curved gallery. Use **Capture blueprint** in the construction selection tools to save a selected area as a blueprint and a pattern piece.
The **Blueprints** tab manages and places the saved blueprints. Custom patterns can declare `detail = "bits"` to draw at voxel resolution.

Upgrading from the older Folkways × Chisels & Bits jar: see the note under [Mods](../README.md#mods).

## Storage and carried equipment

### Stores from storage mods

Register a supported container with the Colony Book like any chest. Residents obey that mod's own
locks, filters and slot limits. An upgrade or mode that processes, converts, generates, consumes or voids
items makes the container unusable (for drawers, only the affected drawer): its outline and store page
show the reason, residents stop using it, and no goods or registrations are deleted. Other modded
containers with a plain vanilla inventory can be enrolled only if a modpack adds them to the
`folkways_core:store/allowed` block tag; `folkways_core:store/refused` overrides everything and by
default holds Create item vaults and Lootr containers.

Controllers and other access points stand for the stores behind them. Registering one registers every
member at once (nothing is registered if any member is refused or already claimed), removing it removes
them, newly connected members join on their own, and stock is counted once. Residents may also send goods
through a network, putting them in near the source and taking them out near the destination, when that
saves walking.

- **Sophisticated Storage / Backpacks:** placed containers and backpacks are stores; storage controllers and
  storage IO are access points. Crafting and stonecutting upgrades (and smithing on backpacks) work as
  workstations with Vanilla; anvil upgrades are harmless but grant no work.
- **Storage Drawers / Functional Storage:** each drawer is its own store; controllers, controller IO and
  extensions are access points.
- **Create: Storage:** storage boxes and placed backpacks are stores. Its controller only takes goods in
  (by hand insertion); automation interfaces and passers are refused.
- **Tom’s Simple Storage:** connectors, storage and crafting terminals, and cable connectors facing a
  connector are access points. Every connected inventory must be acceptable on its own; filters,
  inventory proxies and automation are refused. With Vanilla, a registered storage or crafting terminal gets two
  buttons in its left-hand column. **Colony goods** mixes the items the colony can make into the terminal grid, at
  count 0 where the network holds none. Left- or middle-click such an entry, set the amount, choose **Once** or
  **Keep in stock** and press **Order** to return to the terminal; every other click is the terminal's own. The
  request is an ordinary order into one of the network's containers, once or standing, so it also appears under
  **Stock & orders**. **Colony orders** lists this network's requests as **Waiting**, **In progress**, **Stalled**
  (with the reason), **Stocked** or **Delivered**, and each one can be cancelled there.
- **Colossal Chests:** a complete chest's core, walls and interfaces are one store; unfinished structures
  are refused.
- **Mekanism QIO:** register a QIO Dashboard. It and every drive of its frequency must be in one dimension.
  Drive slots and automation give no item access, and QIO crafting is not used. The
  `folkways_core:network_access/take` and `put` block tags limit what dashboards may do.

### Applied Energistics 2 and Refined Storage 2

Core provides both directions of the AE2 and RS2 integrations, including the **Network service** vocation.

Register ME terminals, crafting terminals or ME chests (AE2), or Grids, Crafting Grids, Pattern Grids and
item Storage Monitors (RS2), with the Colony Book; every AE2/RS2 network device on one network shares
one pool of ordinary colony stock. Interfaces are not stores. Residents can order network autocrafting at
an AE2/RS2 network device. The result is held for the order until the assigned resident collects it.
Containers attached by an AE2 Storage Bus or RS2 External Storage, including members reached
through a storage controller, belong to that network's container facility. An AE2 Storage Bus on an unconfigured
ME Interface counts the inner network's storage in the outer network, and mutually connected ME
networks count as one. RS2 Interfaces expose their export buffers.

To let the network use colony Workshop recipes, enable the **Network service** vocation (off by default):
residents collect the inputs, process them at workshops and return the products. Accepted work survives
reloads and is finished even if the network order is canceled; work that cannot continue returns its inputs
to the network. A per-player terminal button shows or hides these colony-only craftable entries.

Open a registered AE2/RS2 device from **Facilities**, or follow the link on its held storage block’s
card. Its controls govern storing, taking, network crafting orders, commissions and the **Item filter**.
Under **Whole network**, set how many crafting CPUs colony orders may use (default half). Refined
Storage allows or stops the colony’s single task. Modpacks set access limits with the
`folkways_core:network_access/take`, `put` and `craft` block tags. Pending network work appears under
**Stock & orders**.

### Equipment profiles, accessories and backpacks

Each resident follows one **Equipment profile** from the colony panel. Named slots are real places to wear
things: head, chest, legs, feet and any accessory slots. The inventory list holds weapons, ammunition and
supplies, each with a target count and refill threshold. **Ride a horse** has residents fetch a pasture horse
and saddle, with optional horse armour. Residents fetch everything from stores and return surplus; personal
items do not count as colony stock.

- **Curios / Accessories:** residents get the same accessory slots as players, including data-pack changes.
  Pickers offer only items a slot accepts, and worn items give their real effects. With a Curios
  compatibility layer installed, only the Accessories slots appear. Removing a framework hides its entries
  without deleting them.
- **Sophisticated Backpacks:** a resident may wear a backpack in the chest slot and in a `back` accessory
  slot at once. Worn backpacks add their real inventory to the resident's own 18 cells, and stack upgrades
  raise their slot limits. Nest upgrades under a backpack and discs under a jukebox upgrade: crafting,
  stonecutting and smithing upgrades act as workstations, pickup, magnet and feeding work as for players, and
  the jukebox plays while the resident walks. Processing, voiding, compacting and other upgrades cannot be
  configured. Which backpacks are active follows Sophisticated Backpacks' own player rules and settings.
- When a resident dies or leaves a razed colony, worn accessories and backpacks drop once, with their contents.
- Worn gear is drawn on residents as on players, including GeckoLib looks with a torso bone. It is hidden while
  Epic Fight animates a resident.

## Food and drink

### Kaleidoscope Cookery

Core provides the native cookware storage ports. Vanilla provides kitchen and farming gameplay.

Register appliances as **Kitchen stations** and keep the **Kitchen** page in view. Order the
finished dish you want; residents with the **Craft** trade plan every step in between, from
milling flour to cooking. Residents also farm flooded rice plots, gather grass seeds, compost
surplus and share kitchen tools and farm clothing, returning each after the task. Heat sources must be
lit and sheltered. Stir-fries burn if left too long.

Residents set single-block plated dishes directly on native dining tables and eat them bite by bite.
Other foods and dishes whose tabletop is occupied use the native display slots. Adjacent tables share their
food with every chair around the group, preferring the serving nearest each diner’s chair.

Lessons: thirteen lessons in the **Kitchen** folder.

### Kaleidoscope Tavern

Requires Kaleidoscope Cookery. Residents raise pergolas on grape plots, then press, ferment and
bottle wine. Register bar counters inside a dining area and choose **Bar drinks**; residents
stock them and diners drink there. Barrels need a way onto their top, and the colony needs
buckets and empty bottles in store.

Lesson: Tavern: from the vineyard to a glass of wine.

### Kaleidoscope Orchard

Requires Kaleidoscope Cookery and Kaleidoscope Tavern. A farm plot can grow fruit trees, blueberries and
strawberries. Every fruit tree is planted from the fruit-tree sapling; an orange, kiwi or lemon tree also
takes one of its fruit as a graft, so keep some in store. Each tree is listed twice among the crops:
**(fell)** fells it and replants, **(pick fruit)** picks ripe fruit and lets the tree bear again.
Roots drain the soil around them to coarse dirt, and residents hoe it back to dirt so the trees keep
bearing. Water beside the roots makes bigger harvests while it lasts; residents do not bring it.

## Residents and defense

### Modular Golems

With **Take in** picked, left-click a golem you own to admit it, then click again to release it.
Golems take trades by kind. Metal golems haul, build and patrol. Dog golems haul and patrol.
Humanoid golems can also craft, drive trains and dispatch. Golems never eat or sleep, and their
skills do not grow. They patch themselves up with repair items from their pack.

Lesson: Golems: put your Modular Golems to work.

### TACZ and Superb Warfare (Core and Vanilla)

Superb Warfare support is limited to **[0.8.9.2,0.8.9.3)**, the verified 0.8.9.2 version line.
Core and Vanilla disable the integration when the installed version is outside that range.
Both integrations can be disabled in `folkways_core-integrations.toml`.

Put a supported gun in an **Equipment profile**'s inventory list, assign residents and keep matching ammunition in
colony stores. Then staff patrol routes or sentry posts, or command residents directly. Residents
load only real rounds from their pack and fire at the gun's own pace. Unloaded TACZ rounds go back to the pack.
Same-colony entities and member players cannot damage one another. Automatic fire predicts the path and blast to
avoid colony entities and blocks. Player-chosen shots skip aim prediction, and explosions follow the mod's native rules.

- **TACZ:** default `tacz:` guns are supported. Explosive, incendiary and infinite ammunition is not.
  Servers can adjust allowed guns and range in `folkways_core-tacz-server.toml`.
  The old `protectColonyAllies` setting has been removed. Core always cancels friendly damage between
  entities and member players of the same colony, including damage from TACZ.
- **Superb Warfare:** Glock 17, MP5, AK-47, M4, M870 and SVD; emplacements MK-42, BL-132, MLE-1934,
  FH-77BW, mortar and HPJ-11, with plain high-explosive or mortar shells. Point at an emplacement
  and choose **Independent weapon station**, or place it inside a sentry post. The operator sits in a turret's
  gunner seat; the turret fires from its own container, and when it runs dry the operator puts in a carried shell
  for the gun to reload, so a player can also stock the gun directly. A mortar is worked from beside it: the operator
  drops a carried shell in the tube and the mortar fires it by itself. An assistant facility can also work an
  emplacement: its `aim` part reports the muzzle, aim limits, selected shell, range, blast and native flight, and the
  optional `@std//ballistics` module lays the gun from the gunner's seat, supplies its container and fires.

Colony-owned Superb Warfare vehicles register as facilities while loaded, and the assistant can send a crewed
vehicle with `move_to`. In Control mode their command card fits each airframe: ground vehicles **Move**, **Attack**
and **Stop**; helicopters also **Land**; fixed wing **Loiter** over a clicked point and **Land**. Aircraft take off
from a free departure surface when ordered to move, hold the selected altitude band (**Low**, **Cruise**, **High**)
and keep clear of other commanded vehicles. **Land** returns to the **Home airport** unless you choose another, and
departures use an SW catapult on the runway when one is set up with a shuttle and controller lever. Vehicles share
selection and shortcuts **1–9** with squads; Ctrl-click appends waypoints, and clicking an earlier one closes a patrol
loop. Crew assignments, ownership and flight orders survive reloads; player-driven vehicles keep native controls.

Ownership stays with the colony after crew dismount; use **Release ownership** on the command card to give it up.
Only vehicles your client tracks can be claimed, and locked vehicles cannot be claimed or commanded.

A hull's crew seats are the seats its bound **Vehicle profile** requires, by default the driver and armed seats; every
other seat is a passenger seat. Enable **Vehicle crew** for residents who may take a crew seat; passengers need no
vocation. **Board** fills the empty crew seats, and each staffed firing seat fights under its weapon rules. Selected
squads board only passenger seats and stay squads aboard; **Unload squads** or **Disembark** sets them down beside
the hull. Who sits in which seat is not saved but settled again from the seats themselves.

The Colony Book's **Vehicle profile** page edits named profiles for each vehicle type: required seats, crew
equipment, inventory and energy targets, and seat weapon defaults. Parked vehicles at registered sites are supplied
from colony stores, and charged from stored batteries.

### Epic Fight

Residents armed with melee weapons that Epic Fight recognizes use its native strikes, hit reactions
and stun, plus Epic Fight's idle, walking, eating and sleeping poses. Bedrock models are rendered
on Epic Fight's skeleton when GeckoLib is installed. Use equipment profiles and patrols as usual. Residents
do not dodge, raise shields or fight bare-handed with Epic Fight moves.

### GeckoLib and Touhou Little Maid

GeckoLib lets residents use Bedrock-format models from the **Look pool** tab; without it these
looks fall back to a skin. With Touhou Little Maid, built-in maids and installed model packs
appear in the look pool, one by one or by pack. They need GeckoLib on the client.
Skin and model residents play the same hand-posed work and leisure motions. Models with Winefox-compatible
bones receive them as supplemental clips, including lying flat in bed, kneeling to pet an animal and sitting on
the ground to relax. A resident serving food holds the dish out in both hands.

## Colony management and interface

- **FTB Teams:** on the **Members** tab, the founder can **Hand to FTB team**. Members are then
  managed through the party, and the party owner holds the founder's rights and can take the
  colony back.
- **JEI / EMI:** drag items from the recipe viewer into Folkways filter and picker slots.
- **Just Enough Characters:** full pinyin, initials and mixed input in item and folder pickers,
  Workforce and Storage, following JEC's own settings.
- **Shoulder Surfing Reloaded:** the Colony Book aims along its third-person crosshair.
- **AppleSkin:** its overlays are hidden with the health and food bars in the View from above.
- **Iris:** with a shader pack, Folkways zone and path overlays do not cast shadows.

## Colony assistant

With Folkways Assistant installed on both client and server, use the assistant icon on a colony screen,
or bind **Open colony assistant** in Controls. Pick a shared profile under **Settings**. Start with a provider preset (such as OpenAI, Anthropic, Google Gemini,
DeepSeek or a local model server), or Custom. Choose the protocol independently and edit the base URL and model.
Set an API key for endpoints that require one. You can save several entries and select the one to use.
Then ask things like "Why is Anna idle?" or "What is the colony short of?"

The agent runs on your client. Your questions and the colony data its tools read
go to the provider you configured. The game server processes `run` requests and any
conversation-history text those scripts fetch. Credentials stay on the client. Colony reads check
membership, and changes such as renames or path commissions wait for your confirmation by default.
**Auto-approve: General settings** can approve ordinary colony settings changes. Facility definitions, facility
parameters and colony script writes always require your explicit confirmation.
Image input is on by default; scripts can then capture nearby views for the model. Turn it off for a text-only model.
Assistant-only settings are kept in `config/folkways-assistant.json`, shared profiles in
`config/jpi-mini/profiles.json` and keys in `config/jpi-mini/credentials.json`.

Conversations are saved on the client under `folkways/assistant/sessions/`, per world or server and per player;
old and excess ones are removed.

The assistant designates facilities from the controls it discovers and your hints, mostly by combining built-in
routines. When those fall short it writes Starlark routines or trigger conditions, which run on the server
within step, time and memory limits and may only write controls and read. Saved facilities work for every member, with or without the assistant.

For a player-built machine, such as a door raised by a valve handle, a cannon or a walker, the assistant first reads how
the machine is connected and tries candidate controls, observing how the mechanism responds, before writing the
facility. Trials never move the actual machine or fire a shot, and exclude Create rails, stations and parcel
logistics. The parts it reads and the control it tries are marked in the world, and the observed movement is played
back over the machine.

A player-defined facility can offer rides between stops so residents can travel by a custom lift, platform, or ferry.

A facility can declare duty posts at a native seat block or seat entity tagged `folkways_core:seats`. A staffed
post writes signals and moves items between the ports it covers and the resident's pack, including timed sequences;
ordinary hauling brings distant stock to the post first.

The assistant reads facility definitions at `facilities/<id>/definition`. Script routines use `{source, with}` and can
load colony libraries from `//scripts/<name>` and standard modules from `@std//<module>`. Cancelling an active script run requires batch approval.
