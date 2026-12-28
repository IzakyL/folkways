load("@folkways//building", "register_all", "label_box")
load("folkways_vanilla:house_kit.star", "volume", "fitting")
load("folkways_vanilla:materials.star", "LOGS", "MASONRY", "PLANKS", "ROOFING", "offer")
load("folkways_vanilla:nordic/modules.star", "palette", "place", "module", "woodpile", "side_lamp")

accepts = ["zone"]
knobs = [
    items("wall", LOGS,
        default = ["minecraft:spruce_log"], icon = "minecraft:spruce_log"),
    items("roof", offer(["minecraft:dark_oak_planks"], ROOFING),
        default = ["minecraft:dark_oak_planks"], icon = "minecraft:dark_oak_planks"),
    items("beam", offer(["minecraft:stripped_spruce_log"], LOGS),
        default = ["minecraft:stripped_spruce_log"], icon = "minecraft:stripped_spruce_log"),
    items("base", offer(["minecraft:mossy_cobblestone"], MASONRY),
        default = ["minecraft:mossy_cobblestone"], icon = "minecraft:mossy_cobblestone"),
    items("floor", offer(["minecraft:spruce_planks"], PLANKS),
        default = ["minecraft:spruce_planks"], icon = "minecraft:spruce_planks"),
]
lang = {
    "en_us": {
        "title": "Nordic smithy",
        "wall": "Log walls", "roof": "Roof tiles", "beam": "Timber", "base": "Foundation", "floor": "Floor",
        "error.workshop.size": "Mark a zone at least 17 by 9 blocks",
        "error.material": "Choose material for %s",
    },
    "zh_cn": {
        "title": "北地铁木作坊",
        "wall": "原木墙", "roof": "瓦面", "beam": "梁柱", "base": "基座", "floor": "地板",
        "error.workshop.size": "请标记至少 17 × 9 格的区域",
        "error.material": "请为%s选择材料",
    },
    "zh_hk": {
        "title": "北地鐵木作坊",
        "wall": "原木牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.workshop.size": "請標記至少 17 × 9 格的區域",
        "error.material": "請為%s選擇材料",
    },
    "zh_tw": {
        "title": "北地鐵木作坊",
        "wall": "原木牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.workshop.size": "請標記至少 17 × 9 格的區域",
        "error.material": "請為%s選擇材料",
    },
}

def draw(site):
    zone = site.zone
    if zone.width < 17 or zone.depth < 9:
        reject("error.workshop.size")
    for name in ["wall", "roof", "beam", "base", "floor"]:
        if not site.items(name):
            reject("error.material", translated(name))
    room = site.settle(zone.sized(width = 17, depth = 9, height = 1,
        anchor = "center", parity = "world_low"), at = "median", offset = 1)
    key = palette(site)
    key.update({
        "L": "minecraft:spruce_door[facing=north,half=lower,open=true]",
        "U": "minecraft:spruce_door[facing=north,half=upper,open=true]",
        "d": "minecraft:spruce_door[facing=north,half=lower,hinge=right,open=true]",
        "v": "minecraft:spruce_door[facing=north,half=upper,hinge=right,open=true]",
    })
    base = room.at(y = -1)
    out = [clear("interior", room.sized(height = 20)), part("base", base, site.items("base"))]
    below = fill_below(base)
    if below != None:
        out.append(part("footing", below, site.items("base")))
    out.append(part("floor", volume(room, 1, -1, 1, width = 15, depth = 7), site.items("floor")))
    front = module(key, [
        ["PWWWPLdLdPWWWWWWP"],
        ["PGGWPUvUvPWWWGGWP"],
        ["PWWWPaXXcPWWWWWWP"],
        ["PXXXXXXXXXXXXXXXP"],
    ])
    out.append(place("front", front, room, 0, 0, 0))
    back = module(key, [
        ["PWWWWWWWWWWWWWWWP"],
        ["PGGWWGGGWWGGGWWGP"],
        ["PWWWWWWWWWWWWWWWP"],
        ["PXXXXXXXXXXXXXXXP"],
    ])
    out.append(place("back", back, room, 0, 0, 8))
    side = module(key, [
        ["PWWWWWWWP"],
        ["PWGGWGGWP"],
        ["PWWWWWWWP"],
        ["PXXXXXXXP"],
        ["PPPPPPPPP"],
        [".PPPPPPP."],
        ["..PPPPP.."],
        ["...PPP..."],
        ["....P...."],
    ])
    for turn in [1, 3]:
        out.append(place("gable", side, room.rotate(turn), 0, 0, 0))
    roof = module(key, [
        ["<FFFFFFFFF>"],
        [".<.......>."],
        ["..<.....>.."],
        ["...<...>..."],
        ["....<.>...."],
        [".....R....."],
    ])
    out.append(stamp("roof", roof, volume(room.rotate(1), -1, 4, -1, width = 11, height = 6, depth = 19), fit = "tile"))
    for x, block in [(2, "crafting_table"), (4, "furnace[facing=south]"), (6, "anvil"), (8, "stonecutter"), (10, "barrel")]:
        out.append(fitting("workstation", volume(room, x, 0, 7), "minecraft:" + block))
    out.append(place("stockpile", woodpile(key), room, 11, -1, -2))
    for x in range(2, 16, 3):
        for z in range(2, 8, 3):
            out.append(fitting("lamp", volume(room, x, 3, z), "minecraft:lantern[hanging=true]"))
    threshold = volume(room, 1, -1, -1, width = 15)
    out.append(part("threshold", threshold, site.items("base")))
    below = fill_below(threshold)
    if below != None:
        out.append(part("footing", below, site.items("base")))
    for z in [1, 4, 7]:
        out.append(fitting("wall_lamp", volume(room, 1, 1, z), "minecraft:wall_torch[facing=east]"))
        out.append(fitting("wall_lamp", volume(room, 15, 1, z), "minecraft:wall_torch[facing=west]"))
    for x in [2, 5, 8, 11, 14]:
        out.append(fitting("wall_lamp", volume(room, x, 2, 7), "minecraft:wall_torch[facing=north]"))
    for x in [2, 10, 14]:
        out.append(fitting("wall_lamp", volume(room, x, 2, 1), "minecraft:wall_torch[facing=south]"))
    out.append(place("forge", module(key, [["b.b"], ["b.b"], ["BBB"], [".B."]]), room, 3, 0, 7))
    out.append(fitting("forge_lamp", volume(room, 4, 1, 7), "minecraft:lantern[hanging=true]"))
    out.append(fitting("workbench", volume(room, 12, 0, 4), "minecraft:crafting_table"))
    out.append(fitting("tool_barrel", volume(room, 13, 0, 4), "minecraft:barrel"))
    # The cap is separate from the narrow masonry stack.
    out.append(place("chimney", module(key, [["B"], ["b"], ["B"], ["b"], ["B"], ["b"]]), room, 4, 4, 7))
    out.append(place("chimney_cap", module(key, [["BBB"]]), room, 3, 10, 7))
    for x in [4, 10, 16]:
        out.append(place("lamp", side_lamp(key), room, x, 2, -1))
    return out

def on_built(b):
    register_all(b)
