load("@folkways//building", "register_all", "label_box")
load("folkways_vanilla:house_kit.star", "volume", "fitting", "strip")
load("folkways_vanilla:materials.star", "LOGS", "PLANKS", "ROOFING", "offer")
load("folkways_vanilla:med/modules.star", "palette", "place", "module")

accepts = ["zone"]
knobs = [
    items("wall", ["minecraft:sandstone", "minecraft:stone_bricks", "minecraft:calcite"],
        default = ["minecraft:sandstone"], icon = "minecraft:sandstone"),
    items("roof", offer(["minecraft:bricks"], ROOFING),
        default = ["minecraft:bricks"], icon = "minecraft:bricks"),
    items("beam", offer(["minecraft:stripped_spruce_log"], LOGS),
        default = ["minecraft:stripped_spruce_log"], icon = "minecraft:stripped_spruce_log"),
    items("stone", ["minecraft:smooth_sandstone", "minecraft:sandstone", "minecraft:red_sandstone"],
        default = ["minecraft:smooth_sandstone"], icon = "minecraft:smooth_sandstone"),
    items("floor", offer(["minecraft:spruce_planks"], PLANKS),
        default = ["minecraft:spruce_planks"], icon = "minecraft:spruce_planks"),
]
lang = {
    "en_us": {
        "title": "Mediterranean parish chapel",
        "wall": "Masonry walls", "roof": "Roof tiles", "beam": "Timber", "stone": "Sandstone", "floor": "Floor",
        "error.chapel.size": "Mark a zone at least 13 by 19 blocks",
        "error.material": "Choose material for %s",
    },
    "zh_cn": {
        "title": "地中海石砌小教堂",
        "wall": "石墙", "roof": "瓦面", "beam": "梁柱", "stone": "砂岩", "floor": "地板",
        "error.chapel.size": "请标记至少 13 × 19 格的区域",
        "error.material": "请为%s选择材料",
    },
    "zh_hk": {
        "title": "地中海石砌小教堂",
        "wall": "石牆", "roof": "瓦面", "beam": "樑柱", "stone": "砂岩", "floor": "地板",
        "error.chapel.size": "請標記至少 13 × 19 格的區域",
        "error.material": "請為%s選擇材料",
    },
    "zh_tw": {
        "title": "地中海石砌小教堂",
        "wall": "石牆", "roof": "瓦面", "beam": "樑柱", "stone": "砂岩", "floor": "地板",
        "error.chapel.size": "請標記至少 13 × 19 格的區域",
        "error.material": "請為%s選擇材料",
    },
}

def draw(site):
    zone = site.zone
    if zone.width < 13 or zone.depth < 19:
        reject("error.chapel.size")
    for slot in ["wall", "roof", "beam", "stone", "floor"]:
        if not site.items(slot):
            reject("error.material", translated(slot))
    room = site.settle(zone.sized(width = 11, depth = 17, height = 1,
        anchor = "center", parity = "world_low"), at = "median", offset = 1)
    key = palette(site)
    key.update({
        "g": "minecraft:glass_pane[east=true,west=true]",
        "c": "minecraft:chiseled_sandstone",
        "b": "minecraft:bell[attachment=ceiling,facing=north]",
        "t": "minecraft:gold_block",
    })
    base = room.at(y = -1)
    out = [clear("interior", room.sized(height = 19)), part("base", base, site.items("stone"))]
    below = fill_below(base)
    if below != None:
        out.append(part("footing", below, site.items("stone")))
    out.append(part("floor", volume(room, 1, -1, 1, 9, 1, 15), site.items("floor")))
    for turn in range(4):
        face = room.rotate(turn)
        out.append(part("wall", face.sized(height = 6, depth = 1), site.items("wall")))
        out.append(part("cornice", face.at(y = 6).sized(depth = 1), site.items("stone")))
        if turn in [1, 3]:
            for x in [2, 7, 12]:
                out.append(place("arched_window", module(key, [
                    ["SSS"], ["ggg"], ["ggg"], ["<g>"], ["SSS"],
                ]), face, x, 1, 0))
                out.append(place("sill", module(key, [["CCC"]]), face, x, 0, -1))
            for x in [0, 5, 10, 16]:
                pier = volume(face, x, -1, -1, height = 5)
                out.append(part("buttress", pier, site.items("stone")))
                below = fill_below(pier.sized(height = 1))
                if below != None:
                    out.append(part("footing", below, site.items("stone")))
                out.append(fitting("buttress_cap", volume(face, x, 4, -1), key["N"]))
    # Carved round-headed portal and a small circular window above it.
    out.append(place("portal", module(key, [
        ["SLS"], ["SUS"], ["SSS"],
    ]), room, 4, 0, 0))
    out.append(place("portal_frame", module(key, [
        ["S...S"], ["S...S"], ["S...S"], [".S.S."], ["..c.."],
    ]), room, 3, -1, -1))
    out.append(place("steps", module(key, [["NNNNN", "SSSSS"]]), room, 3, -1, -2))
    out.append(place("rose_window", module(key, [
        ["SgS"], ["ggg"], ["SgS"],
    ]), room, 4, 3, 0))
    back = room.rotate(2)
    out.append(place("sanctuary_window", module(key, [
        ["SSS"], ["ggg"], ["ggg"], ["<g>"], ["SSS"],
    ]), back, 4, 1, 0))
    out.append(part("ceiling", room.at(y = 6), site.items("floor")))
    for turn in [0, 2]:
        out.append(place("gable", module(key, [
            ["SSSSSSSSSSS"], [".SSSSSSSSS."], ["...SSSSS..."],
        ]), room.rotate(turn), 0, 7, 0))
    out.append(stamp("roof", module(key, [
        ["HBBB.....BBBH"],
        ["..HBBBBBBBH.."],
        ["....HBBBH...."],
        ["......H......"],
    ]), volume(room, -1, 7, 1, 13, 4, 17), fit = "tile", labels = ["roof"]))
    # The stone bell wall rises directly from the front gable, rather than a separate tower.
    out.append(place("bell_wall", module(key, [
        ["SSSSS"], ["SSSSS"], ["SSSSS"], ["SSSSS"],
        ["S...S"], ["S.b.S"], ["SSSSS"], [".SSS."], ["..S.."],
    ]), room, 3, 7, 0))
    out.append(place("bell_coping", module(key, [
        ["CCCCC"],
    ]), room, 3, 13, -1))
    out.append(place("cross", module(key, [
        [".t."], ["ttt"], [".t."],
    ]), room, 4, 16, 0))
    for z in [2, 5, 8, 11, 14]:
        out.append(part("tie_beam", volume(room, 1, 5, z, width = 9), site.items("beam"), orient = "x"))
        for x in [2, 5, 8]:
            out.append(fitting("chain", volume(room, x, 4, z), "minecraft:chain[axis=y]"))
            out.append(fitting("lamp", volume(room, x, 3, z), "minecraft:lantern[hanging=true]"))
    for z in [4, 7, 10, 13]:
        for x in [2, 7]:
            out.append(strip("pew", volume(room, x, 0, z, width = 2),
                "minecraft:spruce_stairs[facing=south]"))
    out.append(part("aisle", volume(room, 5, 0, 2, depth = 12), ["minecraft:red_carpet"]))
    out.append(part("altar", volume(room, 4, 0, 14, width = 3), site.items("stone")))
    for x in [4, 6]:
        out.append(fitting("altar_lamp", volume(room, x, 1, 14), "minecraft:lantern"))
    return out

def on_built(b):
    register_all(b)
