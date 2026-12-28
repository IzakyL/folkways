load("@folkways//building", "register_all", "label_box")
load("folkways_vanilla:house_kit.star", "volume", "fitting")
load("folkways_vanilla:materials.star", "LOGS", "MASONRY", "PLANKS", "ROOFING", "offer")
load("folkways_vanilla:hui/modules.star", "palette", "place", "wall_section",
    "double_door_bay", "roof_section", "horse_end", "module")

accepts = ["zone"]
knobs = [
    items("wall", ["minecraft:white_concrete", "minecraft:calcite", "minecraft:smooth_quartz"],
        default = ["minecraft:white_concrete"], icon = "minecraft:white_concrete"),
    items("roof", offer(["minecraft:deepslate_tiles"], ROOFING),
        default = ["minecraft:deepslate_tiles"], icon = "minecraft:deepslate_tiles"),
    items("beam", offer(["minecraft:stripped_dark_oak_log"], LOGS),
        default = ["minecraft:stripped_dark_oak_log"], icon = "minecraft:stripped_dark_oak_log"),
    items("base", offer(["minecraft:stone_bricks"], MASONRY),
        default = ["minecraft:stone_bricks"], icon = "minecraft:stone_bricks"),
    items("floor", offer(["minecraft:spruce_planks"], PLANKS),
        default = ["minecraft:spruce_planks"], icon = "minecraft:spruce_planks"),
]
lang = {
    "en_us": {
        "title": "Huizhou granary",
        "wall": "White walls", "roof": "Roof tiles", "beam": "Timber", "base": "Foundation", "floor": "Floor",
        "error.granary.size": "Mark a zone at least 13 by 13 blocks",
        "error.material": "Choose material for %s",
    },
    "zh_cn": {
        "title": "徽派粮仓",
        "wall": "粉墙", "roof": "瓦面", "beam": "梁柱", "base": "基座", "floor": "地板",
        "error.granary.size": "请标记至少 13 × 13 格的区域",
        "error.material": "请为%s选择材料",
    },
    "zh_hk": {
        "title": "徽派糧倉",
        "wall": "粉牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.granary.size": "請標記至少 13 × 13 格的區域",
        "error.material": "請為%s選擇材料",
    },
    "zh_tw": {
        "title": "徽派糧倉",
        "wall": "粉牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.granary.size": "請標記至少 13 × 13 格的區域",
        "error.material": "請為%s選擇材料",
    },
}

def draw(site):
    zone = site.zone
    if zone.width < 13 or zone.depth < 13:
        reject("error.granary.size")
    for key in ["wall", "roof", "beam", "base", "floor"]:
        if not site.items(key):
            reject("error.material", translated(key))
    room = site.settle(zone.sized(width = 13, depth = 13, height = 1,
        anchor = "center", parity = "world_low"), at = "median", offset = 2)
    key = palette(site)
    base = room.at(y = -1)
    out = [clear("interior", room.sized(height = 15)), part("base", base, site.items("base"))]
    out.append(part("raised_base", base.at(y = -1), site.items("base")))
    below = fill_below(base.at(y = -1))
    if below != None:
        out.append(part("footing", below, site.items("base")))
    out.append(part("floor", volume(room, 1, -1, 1, width = 11, depth = 11), site.items("floor")))
    key.update({
        "l": "minecraft:spruce_door[facing=north,half=lower,hinge=right]",
        "u": "minecraft:spruce_door[facing=north,half=upper,hinge=right]",
    })
    for turn in [0, 2]:
        face = room.rotate(turn)
        for x in [1, 8]:
            out.append(place("high_window", module(key, [
                ["WWWW"], ["WWWW"], ["WWWW"], ["WWWW"], ["WMMW"], ["WWWW"], ["WWWW"],
            ]), face, x, 0, 0))
        for x in [2, 9]:
            out.append(place("sill", module(key, [["TT"]]), face, x, 3, -1))
        if turn == 0:
            out.append(place("entrance", double_door_bay(key), face, 5, -1, -2))
            out.append(place("wall", module(key, [["WWWW"]]), face, 5, 6, 0))
            out.append(place("step", module(key, [["SSSS", "BBBB", "BBBB"]]), face, 5, -2, -3))
        else:
            out.append(stamp("wall", wall_section(key), volume(face, 5, 0, 0, width = 3, height = 6), fit = "tile"))
            out.append(place("wall", module(key, [["WWWW"]]), face, 5, 6, 0))
    raised = room.at(y = 1)
    end = horse_end(key)
    out.append(place("gable", end, raised, -1, 0, -1))
    out.append(stamp("gable", end, volume(raised, 11, 0, -1, end.width, end.height, end.depth).mirror(),
        fit = "exact"))
    for turn in [1, 3]:
        face = room.rotate(turn)
        out.append(place("sill", module(key, [["TT"]]), face, 5, 3, -1))
    for x in [0, 12]:
        out.append(part("wall", volume(room, x, 0, 0, depth = 13), site.items("wall")))
        out.append(part("wall", volume(room, x, 3, 5, depth = 2), site.items("wall")))
    out.append(stamp("roof", roof_section(key), volume(raised, 1, 5, -1, width = 11, height = 6, depth = 15),
        fit = "tile", labels = ["roof"]))
    for z in [2, 5, 8, 11]:
        for x in [2, 5, 8, 11]:
            out.append(fitting("chain", volume(room, x, 5, z), "minecraft:chain[axis=y]"))
            out.append(fitting("lamp", volume(room, x, 4, z), "minecraft:lantern[hanging=true]"))
    for z in [2, 4, 6, 8, 10]:
        for x in [2, 4, 8, 10]:
            block = "barrel" if x in [2, 10] else ("chest[facing=east]" if x == 4 else "chest[facing=west]")
            out.append(fitting("stock", volume(room, x, 0, z), "minecraft:" + block))
    return out

def on_built(b):
    register_all(b)
