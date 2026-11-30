load("@folkways//building", "register_all", "label_box")
load("folkways_vanilla:house_kit.star", "volume", "furniture", "ladder", "fitting")
load("folkways_vanilla:materials.star", "LOGS", "MASONRY", "PLANKS", "ROOFING", "offer")
load("folkways_vanilla:timber/modules.star", "palette", "place", "module", "chimney", "upper_flower_box")

accepts = ["zone"]
footprint = footprint(width = (23, 48), depth = (21, 48), front = "street")
knobs = [
    choice("occupants", [option("1"), option("2")], default = "2", icon = "minecraft:red_bed"),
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
        "title": "Half-timbered street shop",
        "occupants": "Residents", "occupants.1": "One", "occupants.2": "Two",
        "wall": "Plaster infill", "roof": "Roof tiles", "beam": "Timber", "base": "Foundation", "floor": "Floor",
        "error.shop.size": "Mark a zone at least 19 by 13 blocks",
        "error.material": "Choose material for %s",
    },
    "zh_cn": {
        "title": "木筋临街商铺",
        "occupants": "住户数", "occupants.1": "一人", "occupants.2": "两人",
        "wall": "灰泥墙", "roof": "瓦面", "beam": "梁柱", "base": "基座", "floor": "地板",
        "error.shop.size": "请标记至少 19 × 13 格的区域",
        "error.material": "请为%s选择材料",
    },
    "zh_hk": {
        "title": "木筋臨街商鋪",
        "occupants": "住戶數", "occupants.1": "一人", "occupants.2": "兩人",
        "wall": "灰泥牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.shop.size": "請標記至少 19 × 13 格的區域",
        "error.material": "請為%s選擇材料",
    },
    "zh_tw": {
        "title": "木筋臨街商鋪",
        "occupants": "住戶數", "occupants.1": "一人", "occupants.2": "兩人",
        "wall": "灰泥牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.shop.size": "請標記至少 19 × 13 格的區域",
        "error.material": "請為%s選擇材料",
    },
}

def draw(site):
    zone = site.zone
    if zone.width < 19 or zone.depth < 13:
        reject("error.shop.size")
    for name in ["wall", "roof", "beam", "base", "floor"]:
        if not site.items(name):
            reject("error.material", translated(name))
    room = site.settle(zone.sized(width = 17, depth = 9, height = 1,
        anchor = "center", parity = "world_low"), at = "median", offset = 1)
    key = palette(site)
    key["r"] = "minecraft:red_wool"
    key["w"] = "minecraft:white_wool"
    base = room.at(y = -1)
    out = [clear("interior", room.outset(x = 1, z = 1).sized(height = 18)),
        part("base", base, site.items("base"))]
    below = fill_below(base)
    if below != None:
        out.append(part("footing", below, site.items("base")))
    out.append(part("floor", volume(room, 1, -1, 1, width = 15, depth = 7), site.items("floor")))
    front = ["PBBBBBBPLPBBBBBBP", "PGGGGGGPUPGGGGGGP", "PGGGGGGPGPGGGGGGP",
        "PGGGGGGPGPGGGGGGP", "HHHHHHHHHHHHHHHHH"]
    out.append(place("shopfront", module(key, [[row] for row in front]), room, 0, 0, 0))
    out.append(place("back", module(key, [[row] for row in [
        "CBBBBBBBBBBBBBBBC", "CBBGGBBBBBBGGBBBC", "CBBGGBBBBBBGGBBBC",
        "CBBBBBBBBBBBBBBBC", "HHHHHHHHHHHHHHHHH",
    ]]), room.rotate(2), 0, 0, 0))
    for turn in [1, 3]:
        face = room.rotate(turn)
        out.append(place("stone_wall", module(key, [[row] for row in [
            "CBBBBBBBC", "CBGGBGGBC", "CBGGBGGBC", "CBBBBBBBC", "HHHHHHHHH",
        ]]), face, 0, 0, 0))
    upper = room.outset(x = 1, z = 1)
    out.append(part("upper_floor", subtract(upper.at(y = 5), volume(room, 1, 5, 1)), site.items("floor")))
    for turn in [0, 2]:
        face = upper.rotate(turn)
        out.append(place("timber", module(key, [[row] for row in [
            "HHHHHHHHHHHHHHHHHHH", "PEWPWWWPWPWPWWWPWAP",
            "PWWPGGGPWPWPGGGPWWP", "PWWPGGGPWPWPGGGPWWP", "HHHHHHHHHHHHHHHHHHH",
        ]]), face, 0, 5, 0))
        for x in [4, 12]:
            out.append(place("planter", upper_flower_box(key), face, x, 5, -1))
    for turn in [1, 3]:
        face = upper.rotate(turn)
        out.append(place("gable", module(key, [[row] for row in [
            "HHHHHHHHHHH", "PEWPWWWPWAP", "PWWPGGGPWWP", "PWWPGGGPWWP", "HHHHHHHHHHH",
            "PEWWWPWWWAP", ".WEWWPWWAW.", "..WEWGWAW..", "...HHHHH...", "....WPW....", ".....P.....",
        ]]), face, 0, 5, 0))
        out.append(place("verge", module(key, [[row] for row in [
            "E...........A", ".E.........A.", "..E.......A..", "...E.....A...",
            "....E...A....", ".....E.A.....", "......H......",
        ]]), face, -1, 9, -1))
    roof = module(key, [[row] for row in [
        "<...........>", ".<.........>.", "..<.......>..", "...<.....>...",
        "....<...>....", ".....<.>.....", "......R......",
    ]])
    out.append(stamp("roof", roof, volume(upper.rotate(1), -1, 10, -1, width = 13, height = 7, depth = 21),
        fit = "tile", labels = ["roof"]))
    out.append(place("chimney", chimney(key), room, 13, 12, 4))
    out.append(part("ceiling", upper.at(y = 10), site.items("floor")))
    out.append(part("ladder_support", volume(room, 0, 5, 1, height = 2), site.items("beam"), orient = "y"))
    out.append(ladder(room, 6))
    out.append(part("partition", volume(room, 3, 6, 0, height = 4, depth = 9), site.items("wall")))
    out.append(fitting("bedroom_door", volume(room, 3, 6, 4), "minecraft:dark_oak_door[facing=east,half=lower]"))
    out.append(fitting("bedroom_door", volume(room, 3, 7, 4), "minecraft:dark_oak_door[facing=east,half=upper]"))
    out.append(place("awning", module(key, [["rwrwrw", "......"], ["......", "rwrwrw"]]), room, 1, 3, -2))
    out.append(place("awning", module(key, [["rwrwrw", "......"], ["......", "rwrwrw"]]), room, 10, 3, -2))
    for x in [0, 6, 10, 16]:
        out.append(place("corbel", module(key, [["Q"], ["Q"]]), room, x, 3, -1))
    out.append(fitting("shop_sign", volume(room, 8, 4, -1), "minecraft:dark_oak_wall_sign[facing=north]"))
    out.append(place("steps", module(key, [["SSS", "CCC"]]), room, 7, -1, -2, labels = ["entry"]))
    paving = volume(room, 0, -2, -2, width = 17, depth = 2)
    out.append(part("street_paving", paving, ["minecraft:stone_bricks"]))
    below = fill_below(paving)
    if below != None:
        out.append(part("footing", below, site.items("base")))
    for x, goods in [(2, "hay_block"), (5, "pumpkin"), (11, "melon"), (14, "cake")]:
        out.append(fitting("display", volume(room, x, 0, 1), "minecraft:barrel"))
        out.append(fitting("wares", volume(room, x, 1, 1), "minecraft:" + goods))
        out.append(fitting("crate", volume(room, x, -1, -1), "minecraft:barrel"))
        out.append(fitting("outdoor_wares", volume(room, x, 0, -1), "minecraft:" + goods))
    for x in [2, 3, 5, 6, 10, 11, 13, 14]:
        out.append(fitting("shelf", volume(room, x, 0, 7), "minecraft:barrel"))
        out.append(fitting("shelf", volume(room, x, 1, 7), "minecraft:bookshelf"))
    out.append(part("counter", volume(room, 6, 0, 4, width = 5), site.items("floor")))
    out.append(fitting("till", volume(room, 8, 1, 4), "minecraft:flower_pot"))
    for x in [2, 5, 8, 11, 14]:
        for z in [2, 5]:
            out.append(fitting("shop_lamp", volume(room, x, 4, z), "minecraft:lantern[hanging=true]"))
    style = {
        "bed": "minecraft:red_bed", "storage": "minecraft:barrel", "decoration": "minecraft:bookshelf",
        "table": "minecraft:spruce_fence", "tabletop": "minecraft:spruce_pressure_plate",
        "carpet": "minecraft:red_carpet", "lamp": "minecraft:lantern",
    }
    out += furniture(volume(room, 3, 6, -1, width = 15, depth = 11, height = 4),
        style, int(site.choice("occupants")))
    for x in [5, 8, 11, 14]:
        for z in [1, 4, 7]:
            out.append(fitting("bedroom_lamp", volume(room, x, 9, z), "minecraft:lantern[hanging=true]"))
    for z in [0, 3, 6, 8]:
        out.append(fitting("bedroom_wall_lamp", volume(room, 4, 7, z), "minecraft:wall_torch[facing=east]"))
        out.append(fitting("bedroom_wall_lamp", volume(room, 16, 7, z), "minecraft:wall_torch[facing=west]"))
    for x in [6, 10, 14]:
        out.append(fitting("bedroom_wall_lamp", volume(room, x, 7, 0), "minecraft:wall_torch[facing=south]"))
        out.append(fitting("bedroom_wall_lamp", volume(room, x, 7, 8), "minecraft:wall_torch[facing=north]"))
    for z in [2, 6]:
        out.append(fitting("landing_lamp", volume(room, 0, 7, z), "minecraft:wall_torch[facing=east]"))
        out.append(fitting("landing_lamp", volume(room, 2, 7, z), "minecraft:wall_torch[facing=west]"))
    return out

def on_built(b):
    register_all(b)
