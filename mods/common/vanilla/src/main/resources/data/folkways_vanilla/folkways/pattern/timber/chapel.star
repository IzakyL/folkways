load("@folkways//building", "register_all", "label_box")
load("folkways_vanilla:house_kit.star", "volume", "fitting", "strip")
load("folkways_vanilla:materials.star", "LOGS", "MASONRY", "PLANKS", "ROOFING", "offer")
load("folkways_vanilla:timber/modules.star", "palette", "place", "module")

accepts = ["zone"]
knobs = [
    items("wall", ["minecraft:white_concrete", "minecraft:calcite", "minecraft:smooth_quartz"],
        default = ["minecraft:white_concrete"], icon = "minecraft:white_concrete"),
    items("roof", offer(["minecraft:bricks"], ROOFING),
        default = ["minecraft:bricks"], icon = "minecraft:bricks"),
    items("beam", offer(["minecraft:stripped_dark_oak_log"], LOGS),
        default = ["minecraft:stripped_dark_oak_log"], icon = "minecraft:stripped_dark_oak_log"),
    items("base", offer(["minecraft:cobblestone"], MASONRY),
        default = ["minecraft:cobblestone"], icon = "minecraft:cobblestone"),
    items("floor", offer(["minecraft:spruce_planks"], PLANKS),
        default = ["minecraft:spruce_planks"], icon = "minecraft:spruce_planks"),
]
lang = {
    "en_us": {
        "title": "Half-timbered bell chapel",
        "wall": "Plaster infill", "roof": "Roof tiles", "beam": "Timber", "base": "Foundation", "floor": "Floor",
        "error.chapel.size": "Mark a zone at least 13 by 19 blocks",
        "error.material": "Choose material for %s",
    },
    "zh_cn": {
        "title": "木筋钟楼教堂",
        "wall": "灰泥墙", "roof": "瓦面", "beam": "梁柱", "base": "基座", "floor": "地板",
        "error.chapel.size": "请标记至少 13 × 19 格的区域",
        "error.material": "请为%s选择材料",
    },
    "zh_hk": {
        "title": "木筋鐘樓教堂",
        "wall": "灰泥牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.chapel.size": "請標記至少 13 × 19 格的區域",
        "error.material": "請為%s選擇材料",
    },
    "zh_tw": {
        "title": "木筋鐘樓教堂",
        "wall": "灰泥牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.chapel.size": "請標記至少 13 × 19 格的區域",
        "error.material": "請為%s選擇材料",
    },
}


def draw(site):
    zone = site.zone
    if zone.width < 13 or zone.depth < 19:
        reject("error.chapel.size")
    for name in ["wall", "roof", "beam", "base", "floor"]:
        if not site.items(name):
            reject("error.material", translated(name))
    room = site.settle(zone.sized(width = 11, depth = 17, height = 1,
        anchor = "center", parity = "world_low"), at = "median", offset = 1)
    key = palette(site)
    key["f"] = "minecraft:dark_oak_fence"
    key["o"] = "minecraft:gold_block"
    base = room.at(y = -1)
    out = [clear("interior", room.sized(height = 30)), part("base", base, site.items("base"))]
    below = fill_below(base)
    if below != None:
        out.append(part("footing", below, site.items("base")))
    out.append(part("floor", volume(room, 1, -1, 1, width = 9, depth = 15), site.items("floor")))
    for turn in [1, 3]:
        face = room.rotate(turn)
        for x in [1, 6, 11]:
            out.append(place("arched_window", module(key, [[row] for row in [
                "CBBBC", "CGGGC", "CGGGC", "CGGGC", "CBGBC", "CBBBC", "CCCCC",
            ]]), face, x, 0, 0))
        for x in [0, 5, 10, 16]:
            out.append(part("buttress", volume(face, x, 0, -1, height = 5, depth = 2), site.items("base")))
            out.append(fitting("buttress_cap", volume(face, x, 5, -1), "minecraft:stone_brick_stairs[facing=north]"))
    for turn in [0, 2]:
        face = room.rotate(turn)
        rows = ["CBBBBBBBBBC", "CBBGGGGGBBC", "CBBGGGGGBBC", "CBBGGGGGBBC",
            "CBBBGGGBBBC", "CBBBBGBBBBC", "CCCCCCCCCCC"]
        if turn == 0:
            rows = ["CBBBLLBBBBC", "CBBBUUBBBBC", "CBBBGGGCBBC", "CBBBBGBBBBC",
                "CBBBBBBBBBC", "CBBBBBBBBBC", "CCCCCCCCCCC"]
        out.append(place("end_wall", module(key, [[row] for row in rows]), face, 0, 0, 0))
        if turn == 0:
            gable = ["BB.......BB", ".B.......B."]
        else:
            gable = ["BBBBBBBBBBB", ".BBBBBBBBB.", "..BBBBBBB..", "...BBBBB...", "....BBB....", ".....B....."]
        out.append(place("stone_gable", module(key, [[row] for row in gable]), face, 0, 7, 0))
    roof = module(key, [[row] for row in [
        "<...........>", ".<.........>.", "..<.......>..", "...<.....>...",
        "....<...>....", ".....<.>.....", "......R......",
    ]])
    out.append(stamp("nave_roof", roof, volume(room, -1, 7, 6, width = 13, height = 7, depth = 12),
        fit = "tile", labels = ["roof"]))
    side_roof = module(key, [[row] for row in [
        "<...........>", ".<.........>.", "..<.......>..", "...<.....>...",
    ]])
    out.append(stamp("side_roof", side_roof, volume(room, -1, 7, -1, width = 13, height = 4, depth = 7),
        fit = "tile", labels = ["roof"]))
    tower = volume(room, 2, 0, -1, width = 7, depth = 7)
    out.append(part("tower_deck", tower.at(y = 7), site.items("floor")))
    for turn in [0, 1, 2, 3]:
        face = tower.rotate(turn)
        out.append(place("tower_wall", module(key, [[row] for row in [
            "HHHHHHH", "PEWGWAP", "PWWGWWP", "HHHHHHH", "HHHHHHH",
            "PfffffP", "P.....P", "PE...AP", "HHHHHHH",
        ]]), face, 0, 7, 0))
    out.append(part("belfry_floor", tower.at(y = 11), site.items("floor")))
    out.append(part("belfry_ceiling", tower.at(y = 15), site.items("beam")))
    out.append(part("bell_crossbar", volume(tower, 0, 14, 1, width = 7), site.items("beam"), orient = "x"))
    out.append(fitting("bell", volume(tower, 3, 13, 1), "minecraft:bell[attachment=ceiling,facing=north]"))
    # Fixed stair-rim courses make the stepped roof read as a narrow spire.
    for offset, y, rim, core in [
        (-1, 16, [".sssssss.", "<RRRRRRR>", "<RRRRRRR>", "<RRRRRRR>", "<RRRRRRR>",
            "<RRRRRRR>", "<RRRRRRR>", "<RRRRRRR>", ".ttttttt."],
            [".RRRRR.", "RRRRRRR", "RRRRRRR", "RRRRRRR", "RRRRRRR", "RRRRRRR", ".RRRRR."]),
        (0, 18, [".sssss.", "<RRRRR>", "<RRRRR>", "<RRRRR>", "<RRRRR>", "<RRRRR>", ".ttttt."],
            [".RRR.", "RRRRR", "RRRRR", "RRRRR", ".RRR."]),
        (1, 20, [".sss.", "<RRR>", "<RRR>", "<RRR>", ".ttt."], [".R.", "RRR", ".R."]),
        (2, 22, [".s.", "<R>", ".t."], ["R"]),
    ]:
        out.append(place("spire_rim", module(key, [rim]), tower, offset, y, offset))
        out.append(place("spire_core", module(key, [core]), tower, offset + 1, y + 1, offset + 1))
    out.append(fitting("spire_tip", volume(tower, 3, 24, 3), site.items("roof")[0]))
    out.append(fitting("spire_cap", volume(tower, 3, 25, 3), "minecraft:stone_bricks"))
    out.append(place("finial", module(key, [[".o."], ["ooo"], [".o."]]), tower, 2, 26, 3))
    out.append(place("stone_portal", module(key, [[row] for row in [
        "C....C", "C....C", "C....C", "CC..CC", ".CCCC.", "..CC..",
    ]]), room, 2, 0, -1))
    out.append(place("steps", module(key, [["SSSSS", "CCCCC"]]), room, 3, -1, -2))
    for x in [2, 8]:
        out.append(fitting("entrance_lamp", volume(room, x, 2, -1), "minecraft:lantern[hanging=true]"))
    for z in [4, 7, 10, 13]:
        for x in [2, 7]:
            out.append(strip("pew", volume(room, x, 0, z, width = 2), "minecraft:spruce_stairs[facing=south]"))
        out.append(fitting("lamp", volume(room, 5, 5, z), "minecraft:lantern[hanging=true]"))
        out.append(strip("lamp_chain", volume(room, 5, 6, z, height = 1 if z == 4 else 7),
            "minecraft:chain[axis=y]"))
    out.append(part("aisle", volume(room, 5, 0, 2, depth = 12), ["minecraft:red_carpet"]))
    out.append(part("altar", volume(room, 4, 0, 14, width = 3), ["minecraft:polished_andesite"]))
    return out

def on_built(b):
    register_all(b)
