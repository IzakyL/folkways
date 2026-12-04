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

- **Patterns and pieces:** the player's own copies are added to what the server
  offers. If one has the same id as the server's, the player's copy wins.
- **Blueprints:** they appear under **Your folder** on the **Blueprints** page and are
  uploaded when placed. Sharing a client file creates a managed copy on the server. The limit is 2 MiB per file.
- **Resident models and skins come from the server only.** The client keeps what
  the server sent in `<game>/folkways/.cache/resident_models/`. Do not edit that
  cache.

### Shelf rules and limits

**`pattern`** (`.star`)
- A pattern may define `on_built(b)` in the same script to register blocks and facilities
  after completion. Writes are limited to the building and its immediate surroundings, or the
  entire lot or street segment for a district-built building. Its `b.lot` gives the marked ground
  cells, for example to create a named area under `facilities/`. A drawn facility can specify its display position with `site`. What it registers are ordinary
  facilities, independent of the building. A facility it creates shows its card at the first cell
  labelled `card`, if the pattern labels one (for example the door). Undo reverses recorded
  changes without removing blocks; the `buildings/<id>` state path undoes or reruns the ledger. Rerun uses the
  script and loaded library sources saved at completion, even if the drawing changes or disappears. Older records
  and records whose snapshot exceeds the pattern source limit resolve the original drawing ID instead.
  On a ship, `b.cells`, `b.find`, `b.box` and `b.local` give the ship's own cells, `b.structure` its UUID, and
  `b.block_path` names the realm `frame:<uuid>`.
- Missing block IDs are reported when drawing. Explicit missing blocks are not built or excavated;
  an empty material slot still refuses the drawing by part name. Unregistered material entries are kept aside.
- A pattern defines `draw(site)`. A file with no `draw` is a library that other
  patterns can `load()`, for example
  `load("folkways_vanilla:materials.star", "NAME")`. Patterns can also load the standard modules
  `@std//math` and `@std//text`.
- A pattern may also set `knobs`, `lang`, `accepts` (for example `["zone"]`,
  `["path"]` or `["socket"]`), `phases`, `capture`, `detail` and `grain`. `detail = "bits"` needs
  the Chisels & Bits integration in Core. Vanilla ships patterns such as
  `folkways_vanilla:pavilion` in the built-in `mod/folkways_vanilla:chiselsandbits` pack.
- Path patterns can declare `way_limits` to guide district planning. The optional positive integer entries are
  `minimum` (path length), `grade_run` (horizontal blocks per block of rise), `landing` (bridge approach reach),
  `width_margin` (minimum wall stretch in addition to thickness), `wet_depth` and `wet_length` (ford limits).
- `mounts` lists the surfaces a pattern can hang from: `"floor"`, `"wall"` and `"ceiling"`
  (default `["floor"]`). The body is always drawn upright in local coordinates; `site.mount`
  gives the mount, `site.anchors` the mounting blocks in local coordinates and `site.normal`
  the outward direction. Vanilla's `house_kit.star` provides `attach()` for footings, wall beams
  and braces, or ceiling hangers. Outside a plain floor, every solid block must connect through
  solid blocks to a mounting block, and other blocks must touch such a block; otherwise the draft
  is refused.
- Loading is capped at 200,000 Starlark steps. Drawing time is capped by
  `blueprints.drawSeconds` (default 30 s), including native fitting. Loading and Starlark
  evaluation during drawing share Core’s script memory limits.
- Each draft scan and the total number of voxel layers are capped by
  `blueprints.maxBuildCells` (default 262,144).
  The finished draft's bounding box is capped at 1,024 cells per edge and
  `blueprints.maxBlueprintVolume` (default 33,554,432 cells).
- Limits on what the server sends to each player:
  - 131,072 characters per pattern;
  - 256 patterns;
  - 900,000 bytes in total.
- [CONTRIBUTING.md](CONTRIBUTING.md#translations-and-patterns) explains how patterns
  translate their own words.

- A ship module accepts `"socket"`: it is drawn out from the cell in front of the socket it docks at, and
  `site.socket` gives that socket's `facing` and `type` (`""` when set down freely). Aboard a ship
  `site.hull` gives its `sockets(type = None)`, `has(point)` and `frame`, and the hull stands in for the
  ground: a column off the hull reads as a level deck one cell under the site. A module marks its own
  sockets with the labels `socket:walk`, `socket:shaft`, `socket:redstone` and `socket:control`.

**`district`** (`.star`)
- Server-side district kinds declare a layer (`base` or `right_of_way`), knobs,
  lot and street parameters, role-to-pattern templates, crossing patterns and a layout.
- Linear kinds may set `network = False` for barriers rather than roads. A crossing
  named `street` declares how an automatically planned connection crosses that barrier.
- A right of way whose `pattern` accepts a path is drawn along the centre lines of its painted band: each stroke
  becomes a path, split where strokes branch and cut into pieces of a few dozen blocks, with the band's width
  given to the pattern's knob named by `breadth` (default `width`). `bridge` names the pattern for stretches over
  water or a gap and `bridge_knobs` maps its knobs to the kind's own (a road's bridge is paved with its surface),
  `fixed` holds knob values always passed to the pattern (an item id for an items knob), and `requires` lists the
  mods a kind needs before it is offered. A base kind whose `street` pattern takes a path draws its streets the
  same way; `mounted_streets` key `floor_stair` names the zone pattern for streets on a mounted floor. A wall is
  drawn as one continuous path with the crossings on it handed over as the site's anchors. A crossing written `"self"` is drawn by the right of way itself (a wall raises its
  own gatehouse there, or leaves an opening where there is no room for one) while the other side keeps its road.
- A right of way painted over other districts asks to confirm only what stands on its own band. The districts it
  cuts are laid out again around it: lots already ordered or built on keep their place unless their building is
  in the way, and every street left still reaches a road.
- The district engine stores painted faces and plans independently of zone and path claims.
  A district can be painted on floors, cliff faces and ceilings. The layout assigns fitting roles
  at plan time using `place(role, per = N)` (one lot per N lots, rounded to the nearest whole
  lot) and weighted `fill(weights)`. Each lot and street segment is ordered once, streets first;
  a lot the player later clears is not rebuilt. Work starts only where residents can already walk.
  Creative can print them in sequence. A base kind may name a street pattern with `street`.
- A base kind may also set `mounted_roles` (role-to-pattern templates for wall and ceiling lots,
  and for small floor lots in a mounted district), `mounted_lots` (their lot and street
  parameters) and `grading` (the pattern that levels a pad under the building on a lot too steep to build
  on and grades the rest of the lot back into the ground around it; the engine passes the pad as the zone's top and
  the `west`, `east`, `north` and `south` count knobs). A lot parameter `irregularity` (0 to 1) jogs the streets,
  sets lots back behind verges, varies their depth and shifts each building within its lot. Streets on
  walls and ceilings may be set with `mounted_streets` (keys `wall`, `stair`, `ladder`, `ceiling`),
  defaulting respectively to `district_wall_walkway`, `district_switchback_stair`, `district_cliff_ladder`
  and `district_suspension_bridge`. The `crossings` keys `cliff_transition` and `ceiling_transition`
  select the transition patterns, defaulting to `district_cliff_transition` and `district_ceiling_transition`.
- A base kind may instead declare `field = "namespace:zone_kind"` in place of lots and layout.
  It creates one zone facility covering all upward-facing painted blocks, with matching choice knobs
  passed as facility parameters. Edits resize the same facility; removing the district removes it.
- A field kind may also set `fence` (a pattern drawn along the field's edge cells, marked as a path) and a `street`
  crossing (the gate pattern, marked as a path of post, gate and post). Gates open where a road or paving meets the
  edge, or toward the nearest road or holding; the facility leaves out the fence and a short lane in from each gate.
  Deleting a field takes down its fence. Vanilla's farm and forestry use `district_field_fence` and `district_field_gate`.
- Vanilla provides residential, farm, forestry, road, wall, clearing and (with Create) railway kinds. Residential has its own style knob;
  farm and forestry select their crop or tree. Paint with different knobs does not extend the existing district.
- Building patterns can declare a static `footprint(width=(a,b), depth=(c,d), front="street")`
  and mark their entrance with the label `entry`.

**`ship`** (`.star`)
- A ship style lists its `modules` (patterns that accept a socket), the `connectors` that join each socket
  kind (`walk`, `shaft`, `redstone`; a control output is joined by the redstone connector), the socket kinds
  a module must have `required` joined, and the mods it `requires`. Connectors are path patterns: their
  first and last points are the two sockets and the points between are the route the ship planned.
- Vanilla's `airship` style uses `ship_cockpit`, `ship_engine`, `ship_cabin` and `ship_droppod`, joined by `ship_corridor`,
  `ship_shaft` and `ship_redstone`.

**`piece`** (`.nbt`)
- Vanilla structure files, compressed or plain, up to 8 MiB each.
- Patterns use them as `template("ns:name", ...)`.
- At most 256 pieces and blueprints combined are sent to players.

**`blueprint`** (`.nbt`)
- A blueprint can ship a same-named `.star` file defining `on_built(b)`. It uses the same building scope
  and reversible ledger as patterns.
- Missing palette block IDs are reported when loading. Unloaded cells are kept aside with their
  original states and data, never treated as air.
- Vanilla structure files, placed whole and never stamped by patterns.
- At placement, size is checked against `blueprints.maxBuildCells` and
  `blueprints.maxBlueprintVolume`.
- **Capture blueprint** in the construction selection tools saves a selected area under the name you give it. The
  file goes to both `<game>/folkways/blueprint/<name>.nbt` and
  `<game>/folkways/piece/<name>.nbt` on the server. Capture is refused when the
  name is already taken or the file would be larger than 2 MiB. Captured blueprints belong to their creator
  and are private until shared with a colony. The companion piece remains available for patterns. Older loose files
  and data-pack blueprints are public, read-only library entries.

**`resident_model`** (one folder per model)

```text
resident_model/<model>/
  main.json              Bedrock geometry
  main.animation.json    at least one animation
  textures/*.png         each texture becomes its own look
  folkways.json          optional
```

- `folkways.json` can set:
  - the clip names `idle_animation`, `walk_animation`, `work_animation` and
    `seated_animation`;
  - `leisure_animations`;
  - `weight` (how often the look is drawn, default 1);
  - a `fallback` skin.
- Without `folkways.json`, the default clip names follow Yes Steve Model:
  `idle`, `walk`, `swing_hand`, and `ride` or `sit`.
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

## Other data files

Facility definitions declare card elements in a `ui.card` object such as
`{"build": [{"flag": "enabled"}], "control": [{"button": "open"}]}`. The build side holds settings and
construction information; the control side holds manual operations and their readings. Read-only and interactive
elements are distinguished by their types on either side. Either side may be omitted and defaults to an empty list.

| File | What it does |
|---|---|
| `data/<recipe ns>/crafting_perks/<recipe path>.json` | Refund or byproduct for one recipe when a resident crafter has the matching perk, e.g. `{"refund": true, "byproduct": "minecraft:wheat_seeds", "count": 1}`. Recipes without a file get nothing. |
| `folkways_vanilla:gameplay/fishing_discoveries` (loot table) | Treasure finds while fishing. The uncommon-fish perk samples `minecraft:gameplay/fishing`, so edits to that table carry through. |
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
| `folkways_core:no_footing` | block | Residents never stand on top of these |
| `folkways_core:climbable` | block | Residents climb these like ladders |
| `folkways_core:fast_walk` | block | Residents walk faster on these, and route over them by that speed; ships paving such as `minecraft:dirt_path`, `gravel`, `cobblestone`, `stone_bricks`, `bricks`, `smooth_stone` and their slabs |

**Food and mood**

| Tag | Kind | Purpose |
|---|---|---|
| `folkways_vanilla:resident_food` | item | Default for the colony's food setting; built from `resident_food_vanilla`, `_cookery` and `_farmers_delight` |
| `folkways_vanilla:unsafe_food` | item | Never eaten |
| `folkways_vanilla:fine_meals` | item | Eating one lifts mood |
| `folkways_vanilla:food_groups/{meat,fish,stew,grain,vegetable,fruit}` | item | Meal variety for mood; untagged food counts as "other" |

**Housing and dining**

Room uses are defined in data-pack `folkways/room_use/*.json` files: an anchor block tag, required functional block tags (`needs`), and the activity served. Beauty and safety are sampled from field tags and transient sources.

| Tag | Kind | Purpose |
|---|---|---|
| `folkways_core:housing/{storage,table,lighting}` | block | Functional furnishings required by room uses |
| `folkways_core:field/<field>/<strength>` | block | Local beauty and safety sources |
| `folkways_vanilla:dining/tables` | block | Dining tables |
| `folkways_vanilla:dining/chairs` | block | Seats; bottom-half stairs always count |

**Farming, foraging and clearing**

| Tag | Kind | Purpose |
|---|---|---|
| `folkways_vanilla:weeds` | block | Cleared when a field clears grass |
| `folkways_vanilla:flowers` | block | Cleared when a field clears flowers |
| `folkways_vanilla:tillable_under_weeds` | block | Ground that can be tilled once weeds are gone |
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
| `folkways_core:field_fence` | block | What a field fence may be built of; only these are taken down where a field's fence no longer runs after repainting or deletion |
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
- `folkways_core-create-server.toml`
- `folkways_vanilla-create-server.toml`
- `folkways_core-tacz-server.toml`
- `folkways_core-chiselsandbits-server.toml`

Construction limits (`[blueprints]`) and the builder's `perks.buildingHaste` are in
`folkways_core-server.toml`. So are `navigation.fastWalkMultiplier` (default 1.3), the walking speed on
`folkways_core:fast_walk` blocks, and the district surface settings `districts.surfaceSmoothingRadius`
(default 3 blocks) and `districts.surfaceCurvatureDegrees` (default 30°): painted cells whose smoothed
surface bends more than that are left out of planning.

The `buildings.scripts` setting controls completed-building scripts: `ALL` (default),
`SERVER` (data-pack scripts only), or `OFF` (none).

Core's `[scripts]` settings apply to each Starlark run, including loaded libraries.
`allocationMiB` defaults to 64 MiB and rejects guarded operations before allocation.
`cumulativeAllocationMiB` defaults to 256 MiB for scripts and draft drawing on JVMs that report
per-thread allocation. It includes allocations reclaimed during the run. Folkways Java builtins
are excluded from this cumulative count. Starlark operations and callbacks still count.
Either refusal surfaces as a script error.

Startup switches for optional integrations live in `config/folkways_core-integrations.toml` on both sides.

Client settings live in `config/`: `folkways_core-client.toml`,
`folkways-windows.properties` and `folkways-drawing-settings.properties`.
