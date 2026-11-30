load("@folkways//building", "register_all", "label_box")
load("folkways_vanilla:house_kit.star", "volume", "fitting")
load("folkways_vanilla:materials.star", "LOGS", "PLANKS", "ROOFING", "offer")
load("folkways_vanilla:med/modules.star", "palette", "place", "module")

accepts = ["zone"]
knobs = [
    items("wall", ["minecraft:smooth_quartz", "minecraft:calcite", "minecraft:white_terracotta"],
        default = ["minecraft:smooth_quartz"], icon = "minecraft:smooth_quartz"),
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
        "title": "Mediterranean granary",
        "wall": "White walls", "roof": "Roof tiles", "beam": "Timber", "stone": "Sandstone", "floor": "Floor",
        "error.granary.size": "Mark a zone at least 13 by 13 blocks",
        "error.material": "Choose material for %s",
    },
    "zh_cn": {
        "title": "地中海粮仓",
        "wall": "白墙", "roof": "瓦面", "beam": "梁柱", "stone": "砂岩", "floor": "地板",
        "error.granary.size": "请标记至少 13 × 13 格的区域",
        "error.material": "请为%s选择材料",
    },
    "zh_hk": {
        "title": "地中海糧倉",
        "wall": "白牆", "roof": "瓦面", "beam": "樑柱", "stone": "砂岩", "floor": "地板",
        "error.granary.size": "請標記至少 13 × 13 格的區域",
        "error.material": "請為%s選擇材料",
    },
    "zh_tw": {
        "title": "地中海糧倉",
        "wall": "白牆", "roof": "瓦面", "beam": "樑柱", "stone": "砂岩", "floor": "地板",
        "error.granary.size": "請標記至少 13 × 13 格的區域",
        "error.material": "請為%s選擇材料",
    },
}

def draw(site):
    zone = site.zone
    if zone.width < 13 or zone.depth < 13:
        reject("error.granary.size")
    for slot in ["wall", "roof", "beam", "stone", "floor"]:
        if not site.items(slot):
            reject("error.material", translated(slot))
    room = site.settle(zone.sized(width = 13, depth = 13, height = 1,
        anchor = "center", parity = "world_low"), at = "median", offset = 2)
    key = palette(site)
    key.update({
        "l": "minecraft:spruce_door[facing=north,half=lower,hinge=right]",
        "u": "minecraft:spruce_door[facing=north,half=upper,hinge=right]",
        "g": "minecraft:iron_bars[east=true,west=true]",
    })
    base = room.at(y = -2).sized(height = 2)
    out = [clear("interior", room.sized(height = 12)), part("base", base, site.items("stone"))]
    below = fill_below(base.sized(height = 1))
    if below != None:
        out.append(part("footing", below, site.items("stone")))
    out.append(part("floor", volume(room, 1, -1, 1, 11, 1, 11), site.items("floor")))
    # Thick sandstone piers and small high ventilation openings.
    for turn in range(4):
        face = room.rotate(turn)
        rows = [
            "SWWWWWWWWWWWS", "SWWWWWWWWWWWS", "SWWWWWWWWWWWS",
            "SWWggWWWggWWS", "SWWWWWWWWWWWS", "SSSSSSSSSSSSS",
        ]
        if turn == 0:
            rows = [
                "SWWWSLlSWWWWS",
                "SWWWSUuSWWWWS",
                "SWWWSSSSSWWWS", "SWWggWWWggWWS", "SWWWWWWWWWWWS", "SSSSSSSSSSSSS",
            ]
        out.append(place("wall", module(key, [[row] for row in rows]), face, 0, 0, 0))
        for x in [0, 12]:
            pier = volume(face, x, -2, -1, height = 6)
            out.append(part("buttress", pier, site.items("stone")))
            below = fill_below(pier.sized(height = 1))
            if below != None:
                out.append(part("footing", below, site.items("stone")))
            out.append(fitting("buttress_cap", volume(face, x, 4, -1), key["N"]))
    out.append(place("steps", module(key, [
        ["NNNN", "SSSS"], ["....", "NNNN"],
    ]), room, 4, -2, -2))
    out.append(part("ceiling", room.at(y = 6), site.items("floor")))
    # A low terracotta gable, with solid plaster ends and exposed timber eaves.
    for turn in [0, 2]:
        out.append(place("gable", module(key, [
            ["WWWWWWWWWWWWW"], [".WWWWWWWWWWW."], ["...WWWWWWW..."], [".....WWW....."],
        ]), room.rotate(turn), 0, 7, 0))
    out.append(stamp("roof", module(key, [
        ["HBBB.......BBBH"],
        ["..HBBB...BBBH.."],
        ["....HBBBBBH...."],
        ["......HBH......"],
    ]), volume(room, -1, 7, -1, 15, 4, 15), fit = "tile", labels = ["roof"]))
    for x in [0, 12]:
        for z in range(1, 12, 2):
            out.append(fitting("rafter", volume(room, x - 1 if x == 0 else x + 1, 6, z), key["P"]))
    for z in [2, 5, 8, 11]:
        for x in [2, 5, 8, 11]:
            out.append(part("chain", volume(room, x, 4, z, height = 2), ["minecraft:chain"]))
            out.append(fitting("lamp", volume(room, x, 3, z), "minecraft:lantern[hanging=true]"))
    for z in [2, 4, 6, 8, 10]:
        for x in [2, 4, 8, 10]:
            block = "barrel" if x in [2, 10] else ("chest[facing=east]" if x == 4 else "chest[facing=west]")
            out.append(fitting("stock", volume(room, x, 0, z), "minecraft:" + block))
    return out

def on_built(b):
    register_all(b)
