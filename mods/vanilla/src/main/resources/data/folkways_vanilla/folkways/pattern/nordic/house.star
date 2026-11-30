load("@folkways//building", "register_all", "label_box")
load("folkways_vanilla:house_kit.star", "volume", "furniture", "fitting", "ladder")
load("folkways_vanilla:materials.star", "LOGS", "MASONRY", "PLANKS", "ROOFING", "offer")
load("folkways_vanilla:nordic/modules.star", "palette", "place", "module", "side_lamp", "finial")

accepts = ["zone"]
footprint = footprint(width = (17, 48), depth = (17, 48), front = "street")
knobs = [
    choice("occupants", [option("2"), option("4")], default = "2", icon = "minecraft:red_bed"),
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
        "title": "Nordic balcony house",
        "occupants": "Residents", "occupants.2": "Two", "occupants.4": "Four",
        "wall": "Log walls", "roof": "Roof tiles", "beam": "Timber", "base": "Foundation", "floor": "Floor",
        "error.house.size": "Mark a zone at least 13 by 11 blocks",
        "error.material": "Choose material for %s",
    },
    "zh_cn": {
        "title": "北地外廊住宅",
        "occupants": "住户数", "occupants.2": "两人", "occupants.4": "四人",
        "wall": "原木墙", "roof": "瓦面", "beam": "梁柱", "base": "基座", "floor": "地板",
        "error.house.size": "请标记至少 13 × 11 格的区域",
        "error.material": "请为%s选择材料",
    },
    "zh_hk": {
        "title": "北地外廊住宅",
        "occupants": "住戶數", "occupants.2": "兩人", "occupants.4": "四人",
        "wall": "原木牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.house.size": "請標記至少 13 × 11 格的區域",
        "error.material": "請為%s選擇材料",
    },
    "zh_tw": {
        "title": "北地外廊住宅",
        "occupants": "住戶數", "occupants.2": "兩人", "occupants.4": "四人",
        "wall": "原木牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.house.size": "請標記至少 13 × 11 格的區域",
        "error.material": "請為%s選擇材料",
    },
}

def draw(site):
    zone = site.zone
    if zone.width < 13 or zone.depth < 11:
        reject("error.house.size")
    for name in ["wall", "roof", "beam", "base", "floor"]:
        if not site.items(name):
            reject("error.material", translated(name))
    room = site.settle(zone.sized(width = 13, depth = 11, height = 1,
        anchor = "center", parity = "world_low"), at = "median", offset = 1)
    key = palette(site)
    base = room.at(y = -1)
    out = [clear("interior", room.sized(height = 20)), part("base", base, site.items("base"))]
    below = fill_below(base)
    if below != None:
        out.append(part("footing", below, site.items("base")))
    out.append(part("floor", volume(room, 1, -1, 1, width = 11, depth = 9), site.items("floor")))
    front = module(key, [
        ["PWWWWWLWWWWWP"],
        ["PGGWWWUWWWGGP"],
        ["PGGWWWWWWWGGP"],
        ["PXXXXXXXXXXXP"],
        ["PFFFFFFFFFFFP"],
        ["PWWWWWLWWWWWP"],
        ["PGGWWWUWWWGGP"],
        ["PGGWWWWWWWGGP"],
        ["PXXXXXXXXXXXP"],
    ])
    out.append(place("front", front, room, 0, 0, 0))
    back = module(key, [
        ["PWWWWWWWWWWWP"],
        ["PGGWWGGGWWGGP"],
        ["PGGWWWWWWWGGP"],
        ["PXXXXXXXXXXXP"],
        ["PFFFFFFFFFFFP"],
        ["PWWWWWWWWWWWP"],
        ["PGGWWGGGWWGGP"],
        ["PGGWWWWWWWGGP"],
        ["PXXXXXXXXXXXP"],
    ])
    out.append(place("back", back, room, 0, 0, 10))
    side = module(key, [
        ["PWWWWWWWWWP"],
        ["PWGGWWWGGWP"],
        ["PWWWWWWWWWP"],
        ["PXXXXXXXXXP"],
        ["PFFFFFFFFFP"],
        ["PWWWWWWWWWP"],
        ["PWGGWWWGGWP"],
        ["PWGGWWWGGWP"],
        ["PXXXXXXXXXP"],
        ["PPPPPPPPPPP"],
        [".PPPPPPPPP."],
        ["..PPPPPPP.."],
        ["...PPPPP..."],
        ["....PPP...."],
        [".....P....."],
    ])
    for turn in [1, 3]:
        out.append(place("gable", side, room.rotate(turn), 0, 0, 0))
    balcony = module(key, [
        ["FFFFFFFFFFFFF", "FFFFFFFFFFFFF"],
        ["PHHHHHHHHHHHP", "I...........I"],
        ["P...........P", "............."],
        ["P...........P", "............."],
        ["RRRRRRRRRRRRR", "RRRRRRRRRRRRR"],
    ])
    out.append(place("balcony", balcony, room, 0, 4, -2))
    roof = module(key, [
        ["<FFFFFFFFFFF>"],
        [".<.........>."],
        ["..<.......>.."],
        ["...<.....>..."],
        ["....<...>...."],
        [".....<.>....."],
        ["......R......"],
    ])
    out.append(stamp("roof", roof, volume(room.rotate(1), -1, 9, -1, width = 13, height = 7, depth = 15), fit = "tile"))
    out.append(part("upper_floor", subtract(volume(room, 1, 4, 1, width = 11, depth = 9),
        volume(room, 1, 4, 1)), site.items("floor")))
    out.append(ladder(room, 5))
    for x in [0, 6, 12]:
        out.append(place("balcony_post", module(key, [["P"], ["P"], ["P"], ["P"]]), room, x, 0, -2))
    style = {
        "bed": "minecraft:red_bed", "storage": "minecraft:barrel", "decoration": "minecraft:bookshelf",
        "table": "minecraft:spruce_fence", "tabletop": "minecraft:spruce_pressure_plate",
        "carpet": "minecraft:red_carpet", "lamp": "minecraft:lantern",
    }
    out += furniture(room.sized(height = 4), style, int(site.choice("occupants")))
    out.append(fitting("upper_storage", volume(room, 3, 5, 7), "minecraft:barrel"))
    for x in [3, 6, 9]:
        for z in [3, 7]:
            out.append(fitting("upper_lamp", volume(room, x, 8, z), "minecraft:lantern[hanging=true]"))
    out.append(part("upper_rug", volume(room, 5, 5, 4, width = 3, depth = 3), ["minecraft:red_carpet"]))
    out.append(fitting("reading_table", volume(room, 9, 5, 6), "minecraft:lectern[facing=west]"))
    out.append(fitting("bookshelf", volume(room, 10, 5, 8), "minecraft:bookshelf"))
    for x in [4, 8]:
        out.append(fitting("seat", volume(room, x, 5, 7), "minecraft:spruce_stairs[facing=north]"))
    threshold = volume(room, 1, -1, -1, width = 11)
    out.append(part("threshold", threshold, site.items("base"), labels = ["entry"]))
    below = fill_below(threshold)
    if below != None:
        out.append(part("footing", below, site.items("base")))
    for x in [0, 6, 12]:
        out.append(place("post_foot", module(key, [["B"]]), room, x, -1, -2))
        below = fill_below(volume(room, x, -1, -2))
        if below != None:
            out.append(part("footing", below, site.items("base")))
    for x in [2, 5, 8, 11]:
        out.append(place("lamp", side_lamp(key), room, x, 7, -1))
    for turn in [1, 3]:
        face = room.rotate(turn)
        out.append(place("finial", finial(key), face, 2, 15, -1))
    return out

def on_built(b):
    register_all(b)
