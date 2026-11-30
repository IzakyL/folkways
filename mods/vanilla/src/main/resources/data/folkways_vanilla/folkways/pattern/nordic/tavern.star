load("@folkways//building", "register_all", "label_box")
load("folkways_vanilla:house_kit.star", "volume", "fitting")
load("folkways_vanilla:materials.star", "LOGS", "MASONRY", "PLANKS", "ROOFING", "offer")
load("folkways_vanilla:nordic/modules.star", "palette", "place", "module", "side_lamp", "finial")

accepts = ["zone"]
footprint = footprint(width = (25, 48), depth = (19, 48), front = "street")
knobs = [
    items("dining_table", ["kaleidoscope_cookery:table_spruce", "minecraft:spruce_planks"],
        default = ["kaleidoscope_cookery:table_spruce"]),
    items("dining_chair", ["kaleidoscope_cookery:chair_spruce", "minecraft:spruce_stairs"],
        default = ["kaleidoscope_cookery:chair_spruce"]),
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
        "dining_table": "Dining table", "dining_chair": "Dining chair",
        "title": "Nordic feast hall",
        "wall": "Log walls", "roof": "Roof tiles", "beam": "Timber", "base": "Foundation", "floor": "Floor",
        "error.tavern.size": "Mark a zone at least 21 by 13 blocks",
        "error.material": "Choose material for %s",
    },
    "zh_cn": {
        "dining_table": "餐桌", "dining_chair": "餐椅",
        "title": "北地宴会厅",
        "wall": "原木墙", "roof": "瓦面", "beam": "梁柱", "base": "基座", "floor": "地板",
        "error.tavern.size": "请标记至少 21 × 13 格的区域",
        "error.material": "请为%s选择材料",
    },
    "zh_hk": {
        "dining_table": "餐桌", "dining_chair": "餐椅",
        "title": "北地宴會廳",
        "wall": "原木牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.tavern.size": "請標記至少 21 × 13 格的區域",
        "error.material": "請為%s選擇材料",
    },
    "zh_tw": {
        "dining_table": "餐桌", "dining_chair": "餐椅",
        "title": "北地宴會廳",
        "wall": "原木牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.tavern.size": "請標記至少 21 × 13 格的區域",
        "error.material": "請為%s選擇材料",
    },
}

def draw(site):
    if not site.items("dining_table") or not site.items("dining_chair"):
        reject("error.material", translated("dining_table"))
    zone = site.zone
    if zone.width < 21 or zone.depth < 13:
        reject("error.tavern.size")
    for name in ["wall", "roof", "beam", "base", "floor"]:
        if not site.items(name):
            reject("error.material", translated(name))
    room = site.settle(zone.sized(width = 21, depth = 13, height = 1,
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
    out.append(part("floor", volume(room, 1, -1, 1, width = 19, depth = 11), site.items("floor"), labels = ["hall"]))
    front = module(key, [
        ["PWWWWPWWWLdWWWPWWWWWP"],
        ["PGGGWPWGGUvGGWPWGGGWP"],
        ["PGGGWPWGGWWGGWPWGGGWP"],
        ["PWWWWPWWWWWWWWPWWWWWP"],
        ["PXXXXXXXXXXXXXXXXXXXP"],
    ])
    out.append(place("front", front, room, 0, 0, 0))
    back = module(key, [
        ["PWWWWPWWWWWWWWPWWWWWP"],
        ["PGGGWPWGGWWGGWPWGGGWP"],
        ["PGGGWPWGGWWGGWPWGGGWP"],
        ["PWWWWPWWWWWWWWPWWWWWP"],
        ["PXXXXXXXXXXXXXXXXXXXP"],
    ])
    out.append(place("back", back, room, 0, 0, 12))
    side = module(key, [
        ["PWWWWWWWWWWWP"],
        ["PWGGGWWWGGGWP"],
        ["PWGGGWWWGGGWP"],
        ["PWWWWWWWWWWWP"],
        ["PXXXXXXXXXXXP"],
        ["PPPPPPPPPPPPP"],
        [".PPPPPPPPPPP."],
        ["..PPPPPPPPP.."],
        ["...PPPPPPP..."],
        ["....PPPPP...."],
        [".....PPP....."],
        ["......P......"],
    ])
    for turn in [1, 3]:
        out.append(place("gable", side, room.rotate(turn), 0, 0, 0))
    roof = module(key, [
        ["<FFFFFFFFFFFFF>"],
        [".<...........>."],
        ["..<.........>.."],
        ["...<.......>..."],
        ["....<.....>...."],
        [".....<...>....."],
        ["......<.>......"],
        [".......R......."],
    ])
    out.append(stamp("roof", roof, volume(room.rotate(1), -1, 5, -1, width = 15, height = 8, depth = 23), fit = "tile"))
    for x in [4, 5, 6, 7, 13, 14, 15, 16]:
        out.append(fitting("table", volume(room, x, 0, 6), site.items("dining_table")[0]))
        out.append(fitting("seat", volume(room, x, 0, 5), site.items("dining_chair")[0] + "[facing=south]"))
        out.append(fitting("seat", volume(room, x, 0, 7), site.items("dining_chair")[0] + "[facing=north]"))
    out.append(fitting("storage", volume(room, 2, 0, 11), "minecraft:barrel"))
    out.append(fitting("sign", volume(room, 10, 4, -2), "minecraft:red_wall_banner[facing=north]"))
    for x in range(2, 20, 3):
        for z in range(2, 12, 3):
            out.append(fitting("lamp", volume(room, x, 4, z), "minecraft:lantern[hanging=true]"))
    threshold = volume(room, 1, -1, -1, width = 19)
    out.append(part("threshold", threshold, site.items("base"), labels = ["entry"]))
    below = fill_below(threshold)
    if below != None:
        out.append(part("footing", below, site.items("base")))
    for x in [2, 3, 4, 16, 17, 18]:
        out.append(fitting("street_bench", volume(room, x, 0, -1), site.items("dining_chair")[0] + "[facing=north]"))
    for x in [1, 5, 15, 19]:
        out.append(place("lamp", side_lamp(key), room, x, 3, -1))
    out.append(part("runner", volume(room, 9, 0, 2, width = 3, depth = 9), ["minecraft:red_carpet"]))
    for turn in [1, 3]:
        out.append(place("finial", finial(key), room.rotate(turn), 3, 12, -1))
    for x in [8, 12]:
        out.append(place("entry_post", module(key, [["B"], ["P"], ["P"], ["P"], ["P"]]), room, x, -1, -1))
    out.append(place("entry_beam", module(key, [["qXXXr"]]), room, 8, 4, -1))
    return out

def on_built(b):
    register_all(b)
    if not b.find(block = "kaleidoscope_cookery:table_spruce"):
        return
    hall = label_box(b, "hall")
    low = hall["min"]
    high = hall["max"]
    set("facilities/" + b.name + "-hall", {"kind": "folkways_vanilla:dining", "dimension": b.dim,
        "from": {"x": low[0], "y": low[1], "z": low[2]},
        "to": {"x": high[0], "y": high[1], "z": high[2]}})
