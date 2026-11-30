load("@folkways//building", "register_all", "label_box")
load("folkways_vanilla:house_kit.star", "volume", "fitting")
load("folkways_vanilla:materials.star", "LOGS", "MASONRY", "PLANKS", "ROOFING", "offer")
load("folkways_vanilla:jp/modules.star", "palette", "place",
    "roof_section", "gable_end", "rafter_section", "module")

accepts = ["zone"]
knobs = [
    items("wall", ["minecraft:white_concrete", "minecraft:calcite", "minecraft:smooth_quartz"],
        default = ["minecraft:white_concrete"], icon = "minecraft:white_concrete"),
    items("roof", offer(["minecraft:deepslate_tiles"], ROOFING),
        default = ["minecraft:deepslate_tiles"], icon = "minecraft:deepslate_tiles"),
    items("beam", offer(["minecraft:stripped_dark_oak_log"], LOGS),
        default = ["minecraft:stripped_dark_oak_log"], icon = "minecraft:stripped_dark_oak_log"),
    items("base", offer(["minecraft:deepslate_bricks"], MASONRY),
        default = ["minecraft:deepslate_bricks"], icon = "minecraft:deepslate_bricks"),
    items("floor", offer(["minecraft:spruce_planks"], PLANKS),
        default = ["minecraft:spruce_planks"], icon = "minecraft:spruce_planks"),
]
lang = {
    "en_us": {
        "title": "Japanese kura granary",
        "wall": "White walls", "roof": "Roof tiles", "beam": "Timber", "base": "Foundation", "floor": "Floor",
        "error.granary.size": "Mark a zone at least 13 by 13 blocks",
        "error.material": "Choose material for %s",
    },
    "zh_cn": {
        "title": "日式土藏粮仓",
        "wall": "粉墙", "roof": "瓦面", "beam": "梁柱", "base": "基座", "floor": "地板",
        "error.granary.size": "请标记至少 13 × 13 格的区域",
        "error.material": "请为%s选择材料",
    },
    "zh_hk": {
        "title": "日式土藏糧倉",
        "wall": "粉牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.granary.size": "請標記至少 13 × 13 格的區域",
        "error.material": "請為%s選擇材料",
    },
    "zh_tw": {
        "title": "日式土藏糧倉",
        "wall": "粉牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.granary.size": "請標記至少 13 × 13 格的區域",
        "error.material": "請為%s選擇材料",
    },
}

def draw(site):
    zone = site.zone
    if zone.width < 13 or zone.depth < 13:
        reject("error.granary.size")
    for name in ["wall", "roof", "beam", "base", "floor"]:
        if not site.items(name):
            reject("error.material", translated(name))
    room = site.settle(zone.sized(width = 13, depth = 13, height = 1,
        anchor = "center", parity = "world_low"), at = "median", offset = 2)
    key = palette(site)
    key.update({
        "L": "minecraft:spruce_door[facing=north,half=lower,hinge=left]",
        "U": "minecraft:spruce_door[facing=north,half=upper,hinge=left]",
        "l": "minecraft:spruce_door[facing=north,half=lower,hinge=right]",
        "u": "minecraft:spruce_door[facing=north,half=upper,hinge=right]",
        "g": "minecraft:iron_bars[east=true,west=true]",
    })
    base = room.at(y = -2).sized(height = 2)
    out = [clear("interior", room.sized(height = 15)), part("raised_base", base, site.items("base"))]
    below = fill_below(base.sized(height = 1))
    if below != None:
        out.append(part("footing", below, site.items("base")))
    out.append(part("floor", volume(room, 1, -1, 1, width = 11, depth = 11), site.items("floor")))
    for turn in range(4):
        face = room.rotate(turn)
        rows = [
            "BBBBBBBBBBBBB", "WWWWWWWWWWWWW", "WWWWWWWWWWWWW",
            "WWggWWWWWggWW", "WWggWWWWWggWW", "WWWWWWWWWWWWW", "XXXXXXXXXXXXX",
        ]
        if turn == 0:
            rows = [
                "BBBBBLlBBBBBB", "WWWWWUuWWWWWW", "WWWWWXXWWWWWW",
                "WWggWWWWWggWW", "WWggWWWWWggWW", "WWWWWWWWWWWWW", "XXXXXXXXXXXXX",
            ]
        out.append(place("plaster_wall", module(key, [[row] for row in rows]), face, 0, 0, 0))
        trim = "HHHHH..HHHHHH" if turn == 0 else "HHHHHHHHHHHHH"
        out.append(place("skirt_trim", module(key, [[trim]]), face, 0, 1, -1))
        for x in [2, 9]:
            out.append(place("window_hood", module(key, [["HH"]]), face, x, 5, -1))
    out.append(place("steps", module(key, [
        ["SSSS", "BBBB"], ["....", "SSSS"],
    ]), room, 4, -2, -2))
    out.append(place("door_hood", module(key, [
        ["HNNNNH", "HRRRRH"],
    ]), room, 3, 3, -2))
    out.append(part("ceiling", volume(room, 0, 7, 0, width = 13, depth = 13), site.items("floor")))
    upper = room.at(y = 3)
    out.append(stamp("rafter", rafter_section(key), volume(upper, -2, 4, -1, width = 17, depth = 15),
        fit = "tile"))
    out.append(stamp("roof", roof_section(key), volume(upper, -2, 5, -1, width = 17, height = 7, depth = 15),
        fit = "tile", labels = ["roof"]))
    for turn in [0, 2]:
        out.append(place("gable", gable_end(key), upper.rotate(turn), -2, 5, -3))
    for z in [2, 5, 8, 11]:
        for x in [2, 5, 8, 11]:
            out.append(part("chain", volume(room, x, 4, z, height = 3), ["minecraft:chain"]))
            out.append(fitting("lamp", volume(room, x, 3, z), "minecraft:lantern[hanging=true]"))
    for z in [2, 4, 6, 8, 10]:
        for x in [2, 4, 8, 10]:
            block = "barrel" if x in [2, 10] else ("chest[facing=east]" if x == 4 else "chest[facing=west]")
            out.append(fitting("stock", volume(room, x, 0, z), "minecraft:" + block))
    return out

def on_built(b):
    register_all(b)
