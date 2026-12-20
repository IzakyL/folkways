# Data packs, tags and the library folder

English · [简体中文](DATAPACKS.zh-CN.md)

> **Pre-release:** data-pack formats, folder layouts and tag ids may still change
> between versions. Check this page again after you update.

## The library folder

Every server reads `<game>/folkways/` as one more data pack. The pack is called
"Folkways library folder" and is always on. Its files load under the `local`
namespace, so they never clash with ids from other data packs. Each kind of file
goes on its own *shelf*:

| Shelf | Folder | Same thing in a data pack | Contents |
|---|---|---|---|
| `pattern` | `<game>/folkways/pattern/` | `data/<ns>/folkways/pattern/` | Starlark building patterns (`.star`) |
| `district` | `<game>/folkways/district/` | `data/<ns>/folkways/district/` | Starlark district kinds (`.star`) |
| `ship` | `<game>/folkways/ship/` | `data/<ns>/folkways/ship/` | Starlark ship styles (`.star`) |
| `piece` | `<game>/folkways/piece/` | `data/<ns>/folkways/piece/` | Structure pieces that patterns stamp (`.nbt`) |
| `blueprint` | `<game>/folkways/blueprint/` | `data/<ns>/folkways/blueprint/` | Whole buildings, placed from the **Blueprints** page (`.nbt`) |
| `resident_model` | `<game>/folkways/resident_model/` | `data/<ns>/folkways/resident_model/` | Bedrock-format resident models |
| `resident_skin` | `<game>/folkways/resident_skin/` | `data/<ns>/folkways/resident_skin/` | Player-layout skins (`.png`) |

- Folders may be nested. A file's id is its path inside the shelf without the
  suffix. For example, `<game>/folkways/blueprint/farm/barn.nbt` becomes
  `local:blueprint/farm/barn`.
- File names may use any characters, including uppercase letters, spaces and
  Chinese. Resource ids only allow `a-z 0-9 _ - .`, so Folkways stores other names
  internally in an encoded form beginning with `__utf8_`. Books and pickers still
  show the original name. Names that are already lowercase are unchanged.
- The shelf folders are created on start. Run `/reload` after changing files.
- `/folkways library` (operators) prints the folder path; click it to open the
  folder. For each shelf it then lists how many entries loaded from each pack,
  and every file that was rejected, with the reason.

### What the player's own folder adds

A player's client reads its own `<game>/folkways/` too, but only for building:

- **Patterns, districts and pieces:** the player's own copies are added to what the server
  offers. If one has the same id as the server's, the player's copy wins.
- **Blueprints:** they appear under **Your folder** on the **Blueprints** page and are
  uploaded when placed. Sharing a client file creates a managed copy on the server. The limit is 2 MiB per file.
- **Resident models and skins come from the server only.** The client keeps what
  the server sent in `<game>/folkways/.cache/resident_models/`. Do not edit that
  cache.

### Building editor

Open **Building editor** on **Blueprints**. **Hierarchy** opens on the left. Use **View** to reopen it or show
the **Inspector**, **Block counts** or **AI agent**. Drag windows by their title bars. Fly as in Overhead, press
F to frame the drawing and press ? for shortcuts.

Open **Library** on the top bar. Drag a pattern or blueprint onto the ground or a face of an existing part.
You can also click a template to place the first part immediately. Subsequent parts follow the pointer until
you click to place them. Press R to rotate, hold Shift to place more, or press Esc or right-click to cancel.
Select a part and drag the arrows to move it or the handles on its faces to resize it. The **Edit** menu offers
**Undo** (Ctrl+Z), **Duplicate** (Ctrl+D) and **Delete** (Del).

Open **File** → **Design script** to see how each placed part and its position appear in Starlark as an
`instance` call. You can edit your own local scripts directly. Built-in templates and data pack templates are
read-only. Choose **Create from template** to edit a draft, or start with **File** → **New pattern**.
Select **Preview** to check your changes.

**Save** on the top bar writes a Starlark file (`.star`) to your local `pattern` or `district` folder. It appears
under the `local` namespace. In the source and design script windows, use **Save script**. Keep the name to
update the local file you opened or just saved, or enter a new name to save a copy. To export the finished
blocks, choose **File** → **Export blueprint**. This creates a new `.nbt` file in the local `blueprint` folder.

Free shaft and RS2 ports use the same routing as airship rooms. In either editor, turn on **Layers** → **Wiring**
(or press X) to make other blocks translucent and see connections through walls.

A pattern can define `handles(site)` returning a dictionary from count keys to distinct points relative to the
mark anchor. A district preview fills the view once with a sample area whose edges have size knobs. **Exclude
cells** is a brush: drag over the ground to exclude or restore cells. The **Seed** lays the district out, can be
undone, and **New seed** generates a new layout. Lot-based kinds also show streets and parcels, and each role picks its
building from a weighted table. Click a lot to **Lock** its building or choose **Swap building**. Under **Sample buildings**,
choose a building for each role or hide the buildings to edit covered cells. These choices apply only to the preview. District copies may set `pattern_namespace` to resolve relative pattern names
in the original pack. Install the file on the server and reload it for use by live districts.

### Shelf rules and limits

**`pattern`** (`.star`)
- A pattern defines `draw(site)`. A file with no `draw` is a library that other patterns can `load()`, for example
  `load("folkways_vanilla:materials.star", "NAME")`; the standard modules `@std//math` and `@std//text` load too.
- A pattern may define `on_built(b)` to register ordinary blocks and facilities around the finished building
  (`b.lot` gives the marked ground; a cell labelled `card` carries a created facility's card).
- Missing block IDs are reported when drawing and are not built.
- A pattern may also set `knobs`, `lang`, `accepts` (for example `["zone"]` or
  `["path"]`), `phases`, `capture`, `detail` and `grain`. `detail = "bits"` needs
  the Chisels & Bits integration in Core. Vanilla ships patterns such as
  `folkways_vanilla:pavilion` in the built-in `mod/folkways_vanilla:chiselsandbits` pack.
- Path patterns can declare `way_limits` (minimum length, grade, bridge approaches, fords) to guide district planning.
- `mounts` lists the surfaces a pattern can hang from: `"floor"` (default), `"wall"` and `"ceiling"`. The body is
  drawn upright; `site.mount`, `site.anchors` and `site.normal` describe the mount, and Vanilla's `house_kit.star`
  provides `attach()` for supports. A mounted draft must connect to its mounting blocks.
- Loading and drawing are capped in steps, time (`blueprints.drawSeconds`) and memory, drafts in size
  (`blueprints.maxBuildCells`, `blueprints.maxBlueprintVolume`), and the pattern source sent to each player in size.
- [CONTRIBUTING.md](CONTRIBUTING.md#translations-and-patterns) explains how patterns
  translate their own words.

- A ship room defines `ports(site)`, returning a list of `port(id, type, face, at, spin = "any")` values.
  IDs are unique within the room; `type` is `walk`, `shaft`, `chain`, `ae2`, `rs2`, `mount` or `hoist`
  (an ammunition hoist that, like `mount`, joins directly and is never routed);
  `face` is an outward direction and `at` is a `point(x, y, z)`
  on the room boundary, relative to the same north-facing origin as `draw(site)`. Both functions may read knobs.
  For example, `port("door", "walk", "south", point(0, 0, 0))`. Joined walls share one layer.
  Shaft ports may declare `spin` as `clockwise` or `counter-clockwise` looking into the port
  from outside; the default `any` imposes no direction constraint.
  Use the labels `rotation_source` and `rotation_consumer` on room blocks to enable shaft network checks.
  Empty-frequency redstone link receivers labelled `terminal` link wirelessly to the ship's nearest
  Anonymous Typewriter labelled `helm`.

**`district`** (`.star`)
- Server-side district kinds declare a layer (`base` or `right_of_way`), knobs, lot and street parameters,
  role-to-pattern templates, crossing patterns and a layout, which assigns roles with `place(role, per = N)` and
  weighted `fill(weights)`.
- A right of way whose `pattern` accepts a path is drawn along the centre lines of its painted band, with the band's
  width passed to the knob named by `breadth`. `bridge` and `bridge_knobs` choose the pattern over water or gaps,
  `fixed` passes constant knob values and `requires` lists the mods the kind needs. Linear kinds may set
  `network = False` for barriers such as walls; their `crossings` (a `street` crossing, or `"self"` to draw it
  themselves) say how roads pass.
- A base kind may name a `street` pattern, and set `mounted_roles`, `mounted_lots` and `mounted_streets` for walls
  and ceilings, `grading` for lots too steep to build on, and the lot parameter `irregularity`. Vanilla's defaults
  are its `district_*` patterns.
- A base kind may instead declare `field = "namespace:zone_kind"`: one zone facility over the painted floor, with
  matching knobs as its parameters, optionally fenced by a `fence` pattern with a `street` gate crossing.
- Vanilla provides residential, farm, forestry, road, wall, clearing and (with Create) railway kinds.
- Building patterns can declare a static `footprint(width=(a,b), depth=(c,d), front="street")`
  and mark their entrance with the label `entry`.

**`ship`** (`.star`)
- A ship style lists its room patterns in `modules` and the mods it `requires`.
- `modules` may be a list of pattern names, or a dictionary such as `{"ship_cabin": [], "ship_workshop": ["create"]}`.
  Each module in the dictionary is offered only when all its listed mods are available. Both style and module
  requirements need the mod to be loaded and, for Core's optional integrations, enabled.
- Vanilla's `airship` style requires Create, Sable and Create Simulated, and uses `ship_cockpit`, `ship_power`,
  `ship_cabin`, `ship_corridor`, `ship_conservatory`, `ship_fin`, `ship_reverser` and `ship_droppod`. Create Aeronautics
  (`aeronautics`) adds `ship_engine` and `ship_lift`.
- For a rigid airship, `ship_keel` carries the cockpit and two shaft-driven mounts. `ship_tail` fits the aft mount of
  `ship_envelope`. The envelope and `ship_nacelle` require Create Aeronautics.

**`piece`** (`.nbt`)
- Vanilla structure files, compressed or plain, up to 8 MiB each.
- Patterns use them as `template("ns:name", ...)`.
- At most 256 pieces and blueprints combined are sent to players.

**`blueprint`** (`.nbt`)
- Vanilla structure files, placed whole and never stamped by patterns; size is checked against the `[blueprints]`
  limits at placement.
- A blueprint can ship a same-named `.star` file defining `on_built(b)`, as patterns do.
- **Capture blueprint** in the construction selection tools saves a selected area on the server as both a blueprint
  and a piece, up to 2 MiB. Captured blueprints are private to their creator until shared with a colony; data-pack
  blueprints are public and read-only.

**`resident_model`** (one folder per model)

```text
resident_model/<model>/
  main.json              Bedrock geometry
  main.animation.json    at least one animation
  textures/*.png         each texture becomes its own look
  folkways.json          optional
```

- `folkways.json` can set the clip names `idle_animation`, `walk_animation`, `work_animation` and
  `seated_animation`, `leisure_animations`, `weight` (how often the look is drawn, default 1) and a `fallback` skin.
  Without it, clip names follow Yes Steve Model: `idle`, `walk`, `swing_hand`, and `ride` or `sit`.
- The look id is `<ns>:model/<model>/<texture>`.
- Models render through GeckoLib. A client without GeckoLib shows the fallback
  skin instead.

**`resident_skin`** (`.png`, optional `.json`)
- Use the player skin layout: square and a multiple of 64 wide (64, 128, …).
- `<name>.json` beside the png may set `{"arms": "slim", "weight": 2}`. Without
  it, slim or wide arms are detected from the pixels.
- The look id is `<ns>:skin/<name>`.
- Models and skins share one budget: 8 MiB per file and 32 MiB in total.

## Data-pack registries

These are datapack registries. They load when the world loads; `/reload` does
not change them.

| Registry | Folder | What it is |
|---|---|---|
| `folkways_vanilla:resident_look` | `data/<ns>/folkways_vanilla/resident_look/` | One look, either a skin or a model |
| `folkways_vanilla:resident_look_set` | `data/<ns>/folkways_vanilla/resident_look_set/` | A named set a colony can pick on the **Look pool** page |
| `folkways_vanilla:resident_name` | `data/<ns>/folkways_vanilla/resident_name/` | First names and surnames, used on the **Name pool** page |

```json
{"type": "skin", "texture": "mypack:textures/entity/farmer.png", "arms": "slim", "weight": 2}
```

- A look's textures and models are client assets, so a resource pack has to
  ship them.
- A model look also needs `geometry`, `animations`, `texture` and a `fallback`
  skin.
- If a registry look has the same id as a look from the library folder, the
  registry look wins.

```json
{"looks": ["mypack:farmer", "local:skin/farmers/wren"]}
```

```json
{"names": ["Ada", "Bram"], "surnames": ["Holt", "Ward"]}
```

- Names are 1–16 characters each, and `surnames` is optional.
- New colonies draw from every name set merged.
- To replace the built-in names, override `folkways_vanilla:default`.

The `folkways:trait` registry loads traits for human residents from `data/<ns>/folkways/trait/*.json`; each
resident draws two compatible ones. For example:

```json
{"translation":"mypack.trait.careful","modifiers":[{"op":"multiply","stat":"folkways_core:work_speed","value":0.95}],"weights":{"comfort":1.2},"excludes":["folkways_vanilla:easygoing"]}
```

`modifiers` adjust resident stats or flags, optionally for a trade or activity; `weights` tune behaviour such as
chatting or seeking comfort; `excludes` and `compatibility` decide how traits pair.

Talk's `folkways_talk:persona` registry loads extra personas from `data/<ns>/folkways_talk/persona/*.json`. They
shape AI speech only. `match` selects residents by look ID, name or both, and the best match wins:

```json
{"match":{"look":"mypack:resident","name":"Qinghe"},"priority":100,"description":"Speaks gently and addresses others warmly."}
```

The `folkways:immigration` registry loads settler requirements from `data/<ns>/folkways/immigration/*.json`. Every
entry whose `population` the colony has reached applies, setting colony-wide minimums such as `average_mood`,
`average_bedroom_grade`, `average_bed_safety` or `average_bedroom_comfort`. Free beds and food are always required.
Vanilla ships `founding`, `hamlet`, `village` and `town`.

```json
{"population":10,"average_mood":55,"average_bed_safety":2}
```

## Other data files

Facility definitions declare their cards in `ui.card`, such as
`{"build": [{"flag": "enabled"}], "control": [{"button": "open"}]}`: settings on the build side, manual operations
and readings on the control side. Either side may be omitted; optional `ui.places` offsets move the cards.

| File | What it does |
|---|---|
| `data/<recipe ns>/crafting_perks/<recipe path>.json` | Refund or byproduct for one recipe when a resident crafter has the matching perk, e.g. `{"refund": true, "byproduct": "minecraft:wheat_seeds", "count": 1}`. Recipes without a file get nothing. |
| `folkways_vanilla:gameplay/fishing_discoveries` (loot table) | Treasure finds while fishing. The uncommon-fish perk samples `minecraft:gameplay/fishing`, so edits to that table carry through. |
| `data/<ns>/folkways/camp/<id>.json` | Hostile Camps module definitions: stages draw weighted pools of building `pattern` ids. `biomes` selects biome ids or tags, `mobs` and `loot` set spawner and chest contents, and `shallowWater` permits sites in shallow water. |
| `folkways_core:colony_book` (recipe) | The colony book recipe. |

## Tags

None of the shipped tags use `"replace": true`, so a data pack can add entries.
Item filters in patterns and colony settings also accept any `#tag`.

**Storage and networks**

| Tag | Kind | Purpose |
|---|---|---|
| `folkways_core:store/allowed` | block | Lets a plain `Container` block enroll as a store |
| `folkways_core:store/refused` | block | Never used as a store; overrides every integration and `store/allowed` |
| `folkways_core:store/candidates` | block | Client hint for blocks that can be enrolled |
| `folkways_core:network_access/take`, `/put`, `/craft` | block | The most an AE2, RS2 or QIO device may do; its facility card under **Facilities** narrows it ([INTEGRATIONS.md](INTEGRATIONS.md)) |

**Residents and movement**

| Tag | Kind | Purpose |
|---|---|---|
| `folkways_core:no_footing` | block | Residents never stand on top of or climb these |
| `folkways_vanilla:kitchen/appliance_tops` | block | Appliances whose tops residents do not stand on |
| `folkways_core:climbable` | block | Residents climb these like ladders |
| `folkways_core:fast_walk` | block | Residents walk faster on these and prefer them; ships common paving |

**Food and mood**

| Tag | Kind | Purpose |
|---|---|---|
| `folkways_vanilla:resident_food` | item | Default for the colony's food setting; built from `resident_food_vanilla`, `_cookery` and `_farmers_delight` |
| `folkways_vanilla:unsafe_food` | item | Never eaten |
| `folkways_vanilla:fine_meals` | item | Eating one lifts mood |
| `folkways_vanilla:food_groups/{meat,fish,stew,grain,vegetable,fruit}` | item | Meal variety for mood; untagged food counts as "other" |

**Spaces and dining**

Spaces are defined in data-pack `folkways/space/*.json` files. `region` is `enclosed` (found from an `anchor` block
tag, with functional block tags in `needs`), `facility` (a drawn facility kind, by `delegation`) or `excavation`;
`serves` names the trades, activities or uses it helps; `criteria` lists named world scorers, optionally with
parameters such as `{"scorer":"light","minimum":8}`. Vanilla ships bedroom, dining, kitchen, leisure, workshop,
smithy, farm, pasture and mine spaces.

| Tag | Kind | Purpose |
|---|---|---|
| `folkways_core:housing/{storage,table,lighting}` | block | Functional furnishings required by room uses |
| `folkways_core:field/<field>/<strength>` | block | Local `comfort` and `safety` sources |
| `folkways_core:field/noisy_workstations` | block | Completed work at these blocks produces temporary noise |
| `folkways_vanilla:dining/tables` | block | Dining tables |
| `folkways_vanilla:dining/chairs` | block | Seats; bottom-half stairs always count |

**Farming, foraging and clearing**

| Tag | Kind | Purpose |
|---|---|---|
| `folkways_vanilla:weeds` | block | Cleared when a field clears grass |
| `folkways_vanilla:compostable_seeds` | item | Only tagged sowable items (seeds and saplings by default) can be composted |
| `folkways_vanilla:flowers` | block | Cleared when a field clears flowers |
| `folkways_vanilla:tillable_under_weeds` | block | Ground that can be tilled once weeds are gone |
| `folkways_vanilla:soil_to_prepare` | block | Natural soils residents prepare as farmland even when a vanilla hoe cannot till them |
| `folkways_vanilla:forage` | block | Plants foragers clear and harvest |
| `folkways_vanilla:fallen_logs` | block | Fallen logs, in addition to `#minecraft:logs` |
| `folkways_vanilla:fallen_log_decorations` | block | Cleared around fallen logs |
| `folkways_vanilla:husbandry_products` | item | Extra drops from culling (butcher perk) |

**Combat**

| Tag | Kind | Purpose |
|---|---|---|
| `folkways_vanilla:resident_enemies` | entity type | Mobs residents fight; includes `undead_resident_enemies` |
| `folkways_vanilla:patrol_targets` | entity type | Non-hostile mobs patrols treat as threats |
| `folkways_vanilla:ignored_resident_enemies` | entity type | Never fought; overrides both tags above |
| `folkways_vanilla:luminous_targets` | entity type | Spotted as if glowing |

**Building and repair**

| Tag | Kind | Purpose |
|---|---|---|
| `folkways_core:prospectable_minerals` | block | Ores the prospecting perk may find |
| `folkways_core:prospecting_stone` | block | Stone that counts for prospecting |
| `folkways_core:field_fence` | block | What a field fence may be built of, and what is taken down with it |
| `folkways_vanilla:damage_control_excluded` | block | Never recorded for repair |

**Extension mods**

| Tag | Kind | Purpose |
|---|---|---|
| `folkways_vanilla:cookery_sickles` | item | Sickles for the **Sickle** harvest method with Kaleidoscope Cookery |

Folkways also reads `c:foods`, `c:tools` and `c:tools/melee_weapon`.

## Config files

Server settings live in each world's `serverconfig/`:

- `folkways_core-server.toml`
- `folkways_vanilla-server.toml`
- `folkways_hostile_camps-server.toml`
- `folkways_core-create-server.toml`
- `folkways_vanilla-create-server.toml`
- `folkways_core-tacz-server.toml`
- `folkways_core-chiselsandbits-server.toml`

Construction limits (`[blueprints]`), the builder's `perks.buildingHaste`, the paving speed
`navigation.fastWalkMultiplier` and the district surface settings under `[districts]` are in
`folkways_core-server.toml`. `buildings.scripts` chooses which completed-building scripts run (`ALL`, `SERVER` or
`OFF`), and `[scripts]` caps the memory each Starlark run may allocate.

Startup switches for optional integrations live in `config/folkways_core-integrations.toml` on both sides
([Integrations](INTEGRATIONS.md#switching-integrations-off)).

Client settings live in `config/`: `folkways_core-client.toml`,
`folkways-windows.properties` and `folkways-drawing-settings.properties`.

Talk's `folkways_talk-client.toml` sets whether AI mode falls back to templates and how long it waits for generation.
