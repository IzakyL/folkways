load("@folkways//building", "register_all", "label_box")
load("folkways_vanilla:house_kit.star", "volume", "ladder", "fitting", "strip")
load("folkways_vanilla:materials.star", "LOGS", "MASONRY", "PLANKS", "ROOFING", "offer")
load("folkways_vanilla:timber/modules.star", "palette", "place", "stone_wall", "gable_end",
    "roof_section", "verge", "chimney", "brackets",
    "upper_flower_box", "long_stone_wall", "tavern_panel", "module")

accepts = ["zone"]
footprint = footprint(width = (25, 48), depth = (25, 48), front = "street", turns = 1)
knobs = [
    items("dining_table", ["kaleidoscope_cookery:table_dark_oak", "minecraft:dark_oak_planks"],
        default = ["kaleidoscope_cookery:table_dark_oak"]),
    items("dining_chair", ["kaleidoscope_cookery:chair_dark_oak", "minecraft:dark_oak_stairs"],
        default = ["kaleidoscope_cookery:chair_dark_oak"]),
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
        "dining_table": "Dining table", "dining_chair": "Dining chair",
        "title": "Half-timbered tavern",
        "wall": "Plaster infill", "roof": "Roof tiles", "beam": "Timber", "base": "Foundation", "floor": "Floor",
        "error.tavern.size": "Mark a zone at least 25 by 25 blocks",
        "error.material": "Choose material for %s",
    },
    "zh_cn": {
        "dining_table": "餐桌", "dining_chair": "餐椅",
        "title": "木筋酒馆",
        "wall": "灰泥墙", "roof": "瓦面", "beam": "梁柱", "base": "基座", "floor": "地板",
        "error.tavern.size": "请标记至少 25 × 25 格的区域",
        "error.material": "请为%s选择材料",
    },
    "zh_hk": {
        "dining_table": "餐桌", "dining_chair": "餐椅",
        "title": "木筋酒館",
        "wall": "灰泥牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.tavern.size": "請標記至少 25 × 25 格的區域",
        "error.material": "請為%s選擇材料",
    },
    "zh_tw": {
        "dining_table": "餐桌", "dining_chair": "餐椅",
        "title": "木筋酒館",
        "wall": "灰泥牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.tavern.size": "請標記至少 25 × 25 格的區域",
        "error.material": "請為%s選擇材料",
    },
}

def draw(site):
    if not site.items("dining_table") or not site.items("dining_chair"):
        reject("error.material", translated("dining_table"))
    zone = site.zone
    if zone.width < 25 or zone.depth < 25:
        reject("error.tavern.size")
    for name in ["wall", "roof", "beam", "base", "floor"]:
        if not site.items(name):
            reject("error.material", translated(name))
    room = site.settle(zone.sized(width = 13, depth = 19, height = 1,
        anchor = "center", parity = "world_low"), at = "median", offset = 2)
    key = palette(site)
    key["l"] = "minecraft:dark_oak_door[facing=north,half=lower,hinge=right]"
    key["u"] = "minecraft:dark_oak_door[facing=north,half=upper,hinge=right]"
    key["r"] = "minecraft:red_wool"
    key["w"] = "minecraft:white_wool"
    base = room.at(y = -2).sized(height = 2)
    out = [clear("interior", room.sized(height = 19)), part("base", base, site.items("base"))]
    below = fill_below(base.sized(height = 1))
    if below != None:
        out.append(part("footing", below, site.items("base")))
    out.append(part("floor", volume(room, 1, -1, 1, width = 11, depth = 17), site.items("floor"), labels = ["hall"]))
    for turn in [0, 2]:
        face = room.rotate(turn)
        out.append(place("stone_wall", stone_wall(key), face, 0, 0, 0))
        out.append(place("brackets", brackets(key), face, 0, 2, -1))
        out.append(place("gable", gable_end(key), face, -1, 4, -1))
        out.append(place("verge", verge(key), face, -2, 7, -2))
    for turn in [1, 3]:
        face = room.rotate(turn)
        out.append(place("stone_wall", module(key, [[row] for row in [
            "CBBBBBBBLlBBBBBBBBC", "CBGGGGBBUuBGGGGBBBC",
            "CBGGGGBGGGGBGGGGBBC", "CBCCCCBHHHHBCCCCBBC",
        ]]) if turn == 3 else long_stone_wall(key), face, 0, 0, 0))
        out.append(stamp("timber", tavern_panel(key),
            volume(face, -1, 4, -1, width = 21, height = 4), fit = "tile"))
        for x in [0, 6, 12]:
            out.append(place("brackets", brackets(key), face, x, 2, -1) if x == 0 else
                place("bracket", module(key, [["Q"], ["Q"]]), face, x + 5, 2, -1))
    front = room.rotate(3)
    out.append(place("threshold", module(key, [["SSSSSSS", "CCCCCCC", "CCCCCCC"],
        [".......", "SSSSSSS", "CCCCCCC"]]), front, 6, -2, -3, labels = ["entry"]))
    threshold = volume(front, 6, -2, -3, width = 7, depth = 3)
    below = fill_below(threshold)
    if below != None:
        out.append(part("footing", below, site.items("base")))
    porch = module(key, [["<.....>"], [".<...>."], ["..<.>.."], ["...R..."]])
    out.append(stamp("porch_hood", porch, volume(front, 6, 2, -2, width = 7, height = 4, depth = 2),
        fit = "tile"))
    deck = volume(room, 0, 4, 0, width = 13, depth = 19)
    out.append(part("upper_floor", subtract(deck, volume(room, 1, 4, 1)), site.items("floor")))
    out.append(part("ladder_support", volume(room, 0, 4, 1, height = 2), site.items("beam"), orient = "y"))
    out.append(ladder(room, 5))
    out.append(stamp("main_roof", roof_section(key),
        volume(room, -2, 8, -2, width = 17, height = 9, depth = 23), fit = "tile", labels = ["roof"]))
    # Two broad cross-gables project from the street side rather than sitting on the roof as dormers.
    wing = module(key, [[row] for row in [
        "HHHHHHHHH", "PEWGGGWAP", "PWWGGGWWP", "HHHHHHHHH",
        "PWPGGGPWP", ".WPGGGPW.", "..WPGPW..", "...WPW...", "....P....",
    ]])
    cross_roof = module(key, [[row] for row in [
        "<.........>", ".<.......>.", "..<.....>..", "...<...>...", "....<.>....", ".....R.....",
    ]])
    cross_verge = module(key, [[row] for row in [
        "E.........A", ".E.......A.", "..E.....A..", "...E...A...", "....E.A....", ".....H.....",
    ]])
    for x in [0, 10]:
        out.append(part("wing_deck", volume(front, x, 4, -3, width = 9, depth = 3), site.items("floor")))
        out.append(place("wing_gable", wing, front, x, 4, -3))
        for edge in [x, x + 8]:
            out.append(part("wing_side", volume(front, edge, 4, -2, height = 4, depth = 2), site.items("wall")))
            out.append(part("wing_post", volume(front, edge, 4, -3, height = 4), site.items("beam"), orient = "y"))
        out.append(stamp("cross_roof", cross_roof,
            volume(front, x - 1, 8, -4, width = 11, height = 6, depth = 11), fit = "tile", labels = ["roof"]))
        out.append(place("cross_verge", cross_verge, front, x - 1, 7, -4))
        out.append(place("wing_planter", upper_flower_box(key), front, x + 3, 4, -4))
    for x in [0, 6, 12, 18]:
        pier = volume(front, x, -1, -2, height = 3)
        out.append(part("wing_pier", pier, ["minecraft:stone_bricks"]))
        below = fill_below(pier.sized(height = 1))
        if below != None:
            out.append(part("footing", below, site.items("base")))
        out.append(place("wing_corbel", module(key, [["Q"], ["Q"]]), front, x, 2, -2))
    # A smaller lot keeps the grand hall and its porch; the larger site also has a garden terrace.
    if zone.width >= 35:
        # Lower fenced terrace, with a striped canopy covering the near half and open-air tables beyond.
        patio = volume(front, -3, -2, -11, width = 9, depth = 8)
        out.append(part("patio", patio, site.items("base")))
        below = fill_below(patio)
        if below != None:
            out.append(part("patio_footing", below, site.items("base")))
        for x in [-3, 5]:
            out.append(strip("patio_fence", volume(front, x, -1, -11, depth = 8), "minecraft:dark_oak_fence"))
        out.append(strip("patio_fence", volume(front, -3, -1, -11, width = 9), "minecraft:dark_oak_fence"))
        out.append(strip("patio_fence", volume(front, -3, -1, -4, width = 6), "minecraft:dark_oak_fence"))
        out.append(part("patio_path", volume(front, 3, -2, -3, width = 4, depth = 2), ["minecraft:stone_bricks"]))
        for x in [-3, 5]:
            for z in [-7, -4]:
                out.append(strip("awning_post", volume(front, x, 0, z, height = 3), "minecraft:dark_oak_fence"))
        out.append(place("striped_awning", module(key, [
            ["rwrwrwrwr", ".........", ".........", "........."],
            [".........", "rwrwrwrwr", "rwrwrwrwr", "rwrwrwrwr"],
        ]), front, -3, 3, -7))
        for x in [-1, 3]:
            for z in [-9, -6]:
                out.append(fitting("outdoor_table", volume(front, x, -1, z), site.items("dining_table")[0]))
                out.append(fitting("outdoor_seat", volume(front, x, -1, z - 1), site.items("dining_chair")[0] + "[facing=south]"))
                out.append(fitting("outdoor_seat", volume(front, x, -1, z + 1), site.items("dining_chair")[0] + "[facing=north]"))
        for x in [-2, 4]:
            out.append(fitting("patio_lamp", volume(front, x, 2, -7), "minecraft:lantern[hanging=true]"))
    out.append(place("chimney", chimney(key), room, 7, 13, 17))
    for x in [7, 11]:
        out.append(fitting("entry_lamp", volume(front, x, 1, -1), "minecraft:lantern[hanging=true]"))
    for x in [2, 15]:
        out.append(place("planter", upper_flower_box(key), front, x, 0, -1))
    for turn in [0, 2]:
        out.append(place("planter", upper_flower_box(key), room.rotate(turn), 5, 7, -2))
    for z in [2, 9]:
        out.append(strip("upper_lamp_chain", volume(room, 6, 10, z, height = 6), "minecraft:chain[axis=y]"))
        out.append(fitting("upper_lamp", volume(room, 6, 9, z), "minecraft:lantern[hanging=true]"))
    for x in [0, 12]:
        out.append(fitting("upper_storage", volume(room, x, 5, 9), "minecraft:barrel"))
    for z in [3, 7, 11]:
        for x in [3, 6, 9]:
            out.append(fitting("table", volume(room, x, 0, z), site.items("dining_table")[0]))
            out.append(fitting("seat", volume(room, x, 0, z - 1), site.items("dining_chair")[0] + "[facing=south]"))
            out.append(fitting("seat", volume(room, x, 0, z + 1), site.items("dining_chair")[0] + "[facing=north]"))
    for x, block in [(3, "smoker[facing=south]"), (5, "barrel"), (7, "barrel")]:
        out.append(fitting("kitchen", volume(room, x, 0, 17), "minecraft:" + block))
    out.append(fitting("banner", volume(front, 9, 5, -2), "minecraft:red_wall_banner[facing=south]"))
    for z in [2, 5, 8, 11, 14, 17]:
        for x in [2, 5, 8, 11]:
            out.append(fitting("lamp", volume(room, x, 3, z), "minecraft:lantern[hanging=true]"))
    return out

def on_built(b):
    register_all(b)
    if not b.find(block = "kaleidoscope_cookery:table_dark_oak"):
        return
    hall = label_box(b, "hall")
    low = hall["min"]
    high = hall["max"]
    set("facilities/" + b.name + "-hall", {"kind": "folkways_vanilla:dining", "dimension": b.dim,
        "from": {"x": low[0], "y": low[1], "z": low[2]},
        "to": {"x": high[0], "y": high[1], "z": high[2]}})
