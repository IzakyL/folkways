load("@folkways//building", "register_all", "label_box")
load("folkways_vanilla:house_kit.star", "volume", "fitting")
load("folkways_vanilla:materials.star", "LOGS", "MASONRY", "PLANKS", "ROOFING", "offer")
load("folkways_vanilla:jp/modules.star", "palette", "place", "window_wall",
    "roof_section", "gable_end", "rafter_section", "module")

accepts = ["zone"]
knobs = [
    items("wall", ["minecraft:white_concrete", "minecraft:calcite", "minecraft:smooth_quartz"],
        default = ["minecraft:white_concrete"], icon = "minecraft:white_concrete"),
    items("roof", offer(["minecraft:deepslate_tiles"], ROOFING),
        default = ["minecraft:deepslate_tiles"], icon = "minecraft:deepslate_tiles"),
    items("beam", offer(["minecraft:stripped_mangrove_log"], LOGS),
        default = ["minecraft:stripped_mangrove_log"], icon = "minecraft:stripped_mangrove_log"),
    items("base", offer(["minecraft:deepslate_bricks"], MASONRY),
        default = ["minecraft:deepslate_bricks"], icon = "minecraft:deepslate_bricks"),
    items("floor", offer(["minecraft:spruce_planks"], PLANKS),
        default = ["minecraft:spruce_planks"], icon = "minecraft:spruce_planks"),
]
lang = {
    "en_us": {
        "title": "Japanese shrine",
        "wall": "White walls", "roof": "Roof tiles", "beam": "Timber", "base": "Foundation", "floor": "Floor",
        "error.shrine.size": "Mark a zone at least 13 by 23 blocks",
        "error.material": "Choose material for %s",
    },
    "zh_cn": {
        "title": "日式神社",
        "wall": "粉墙", "roof": "瓦面", "beam": "梁柱", "base": "基座", "floor": "地板",
        "error.shrine.size": "请标记至少 13 × 23 格的区域",
        "error.material": "请为%s选择材料",
    },
    "zh_hk": {
        "title": "日式神社",
        "wall": "粉牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.shrine.size": "請標記至少 13 × 23 格的區域",
        "error.material": "請為%s選擇材料",
    },
    "zh_tw": {
        "title": "日式神社",
        "wall": "粉牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.shrine.size": "請標記至少 13 × 23 格的區域",
        "error.material": "請為%s選擇材料",
    },
}

def draw(site):
    zone = site.zone
    if zone.width < 13 or zone.depth < 23:
        reject("error.shrine.size")
    for name in ["wall", "roof", "beam", "base", "floor"]:
        if not site.items(name):
            reject("error.material", translated(name))
    room = site.settle(zone.sized(width = 13, depth = 13, height = 1,
        anchor = "center", parity = "world_low").at(z = 4), at = "median", offset = 2)
    key = palette(site)
    key.update({
        "L": "minecraft:dark_oak_door[facing=north,half=lower,hinge=left]",
        "U": "minecraft:dark_oak_door[facing=north,half=upper,hinge=left]",
        "l": "minecraft:dark_oak_door[facing=north,half=lower,hinge=right]",
        "u": "minecraft:dark_oak_door[facing=north,half=upper,hinge=right]",
        "f": "minecraft:mangrove_fence[east=true,west=true]",
        "A": "minecraft:polished_andesite",
        "s": "minecraft:spruce_stairs[facing=south]",
    })
    base = room.at(y = -1)
    out = [clear("interior", room.sized(height = 14)), part("base", base, site.items("base"))]
    below = fill_below(base)
    if below != None:
        out.append(part("footing", below, site.items("base")))
    out.append(part("floor", volume(room, 1, -1, 1, width = 11, depth = 11), site.items("floor")))
    out.append(place("front", module(key, [
        ["PWWPWLlWPWWWP"],
        ["PggPWUuWPgggP"],
        ["PggPXXXXPgggP"],
        ["PWWPWWWWPWWWP"],
        ["XXXXXXXXXXXXX"],
    ]), room, 0, 0, 0))
    for turn in [1, 2, 3]:
        face = room.rotate(turn)
        out.append(place("wall", window_wall(key), face, 0, 0, 0))
        out.append(place("lintel", module(key, [["XXXXXXXXXXXXX"]]), face, 0, 4, 0))
    porch = volume(room, 0, -1, -3, width = 13, depth = 3)
    out.append(part("porch", porch, site.items("floor")))
    for x in [0, 3, 9, 12]:
        out.append(part("porch_foot", volume(room, x, -2, -3), site.items("base")))
        out.append(part("porch_post", volume(room, x, 0, -3, height = 5), site.items("beam"), orient = "y"))
    out.append(place("porch_rail", module(key, [["PffP.....PffP"]]), room, 0, 0, -3))
    out.append(place("porch_beam", module(key, [["XXXXXXXXXXXXX"]]), room, 0, 4, -3))
    out.append(place("steps", module(key, [
        ["SSSSS", "BBBBB"], [".....", "SSSSS"],
    ]), room, 4, -2, -5))
    out.append(part("ceiling", volume(room, 0, 5, 0, width = 13, depth = 13), site.items("floor")))
    upper = room.at(y = 1)
    out.append(stamp("rafter", rafter_section(key), volume(upper, -2, 4, -1, width = 17, depth = 15),
        fit = "tile"))
    out.append(stamp("roof", roof_section(key), volume(upper, -2, 5, -1, width = 17, height = 7, depth = 15),
        fit = "tile", labels = ["roof"]))
    for turn in [0, 2]:
        out.append(place("gable", gable_end(key), upper.rotate(turn), -2, 5, -3))
    # A broad, low porch canopy beneath the main tiled gable.
    out.append(place("porch_roof", module(key, [
        ["HNNNNNNNNNNNNNH", "HRRRRRRRRRRRRRH", "..............."],
        ["...............", ".NNNNNNNNNNNNN.", ".RRRRRRRRRRRRR."],
    ]), room, -1, 5, -4))
    # Freestanding torii: stone sockets, vermilion posts, two crossbars and lifted tile ends.
    out.append(place("torii", module(key, [
        ["..B.....B.."], ["..P.....P.."], ["..P.....P.."], ["..P.....P.."],
        [".XXXXXXXXX."], ["..P..P..P.."], ["XXXXXXXXXXX"], ["RHHHHHHHHHR"],
    ]), room, 1, -2, -9))
    out.append(part("approach", volume(room, 4, -3, -10, width = 5, depth = 5), site.items("base")))
    for x in [2, 10]:
        out.append(part("stone_lamp_base", volume(room, x, -2, -6), site.items("base")))
        out.append(fitting("stone_lamp", volume(room, x, -1, -6), "minecraft:lantern"))
    for z in [3, 6, 9]:
        for x in [2, 5, 8, 11]:
            out.append(fitting("chain", volume(room, x, 4, z), "minecraft:chain"))
            out.append(fitting("lamp", volume(room, x, 3, z), "minecraft:lantern[hanging=true]"))
    for z in [3, 6, 9]:
        for x in [2, 8]:
            out.append(place("bench", module(key, [["sss"]]), room, x, 0, z))
    out.append(part("aisle", volume(room, 6, 0, 2, depth = 8), ["minecraft:red_carpet"]))
    out.append(place("altar", module(key, [
        ["AAAAA"], ["..B.."],
    ]), room, 4, 0, 10))
    out.append(fitting("bell", volume(room, 6, 3, 10), "minecraft:bell[attachment=ceiling,facing=north]"))
    out.append(fitting("bell_support", volume(room, 6, 4, 10), site.items("beam")[0] + "[axis=y]"))
    return out

def on_built(b):
    register_all(b)
