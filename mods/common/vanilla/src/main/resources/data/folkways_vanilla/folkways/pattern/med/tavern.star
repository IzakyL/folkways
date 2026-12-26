load("@folkways//building", "register_all", "label_box")
load("folkways_vanilla:house_kit.star", "volume", "fitting")
load("folkways_vanilla:materials.star", "LOGS", "PLANKS", "ROOFING", "offer")
load("folkways_vanilla:med/modules.star", "palette", "place", "wall_section", "window_bay",
    "entrance", "market_arcade", "market_roof", "rail_front", "pergola", "upper_door")

accepts = ["zone"]
footprint = footprint(width = (19, 48), depth = (23, 48), front = "street")
knobs = [
    items("dining_table", ["kaleidoscope_cookery:table_acacia", "minecraft:acacia_planks"],
        default = ["kaleidoscope_cookery:table_acacia"]),
    items("dining_chair", ["kaleidoscope_cookery:chair_acacia", "minecraft:acacia_stairs"],
        default = ["kaleidoscope_cookery:chair_acacia"]),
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
        "dining_table": "Dining table", "dining_chair": "Dining chair",
        "title": "Mediterranean tavern",
        "wall": "White walls", "roof": "Roof tiles", "beam": "Timber", "stone": "Sandstone", "floor": "Floor",
        "error.tavern.size": "Mark a zone at least 15 by 15 blocks",
        "error.material": "Choose material for %s",
    },
    "zh_cn": {
        "dining_table": "餐桌", "dining_chair": "餐椅",
        "title": "地中海拱廊餐馆",
        "wall": "白墙", "roof": "瓦面", "beam": "梁柱", "stone": "砂岩", "floor": "地板",
        "error.tavern.size": "请标记至少 15 × 15 格的区域",
        "error.material": "请为%s选择材料",
    },
    "zh_hk": {
        "dining_table": "餐桌", "dining_chair": "餐椅",
        "title": "地中海拱廊餐館",
        "wall": "白牆", "roof": "瓦面", "beam": "樑柱", "stone": "砂岩", "floor": "地板",
        "error.tavern.size": "請標記至少 15 × 15 格的區域",
        "error.material": "請為%s選擇材料",
    },
    "zh_tw": {
        "dining_table": "餐桌", "dining_chair": "餐椅",
        "title": "地中海拱廊餐館",
        "wall": "白牆", "roof": "瓦面", "beam": "樑柱", "stone": "砂岩", "floor": "地板",
        "error.tavern.size": "請標記至少 15 × 15 格的區域",
        "error.material": "請為%s選擇材料",
    },
}

def draw(site):
    if not site.items("dining_table") or not site.items("dining_chair"):
        reject("error.material", translated("dining_table"))
    zone = site.zone
    if zone.width < 15 or zone.depth < 15:
        reject("error.tavern.size")
    for slot in ["wall", "roof", "beam", "stone", "floor"]:
        if not site.items(slot):
            reject("error.material", translated(slot))
    room = site.settle(zone.sized(width = 15, depth = 15, height = 1,
        anchor = "center", parity = "world_low"), at = "median", offset = 1)
    key = palette(site)
    base = room.at(y = -1)
    out = [clear("interior", room.sized(height = 14)), part("base", base, site.items("stone"))]
    below = fill_below(base)
    if below != None:
        out.append(part("footing", below, site.items("stone")))
    hall = volume(room, 0, 0, 6, 15, 1, 9)
    for turn in range(4):
        face = hall.rotate(turn)
        out.append(stamp("wall", wall_section(key), face.sized(height = 4, depth = 1), fit = "tile"))
        out.append(place("window", window_bay(key), face, 3, 0, -1))
    out.append(place("entrance", entrance(key), hall, 12, -1, -2, labels = ["entry"]))
    out.append(part("floor", volume(hall, 1, -1, 1, 13, 1, 7), site.items("floor"), labels = ["hall"]))
    out.append(part("deck", hall.at(y = 4), site.items("stone")))
    out.append(place("arcade", market_arcade(key), hall, 0, -1, -4))
    out.append(stamp("tiles", market_roof(key), volume(hall, 0, 3, -5, 11, 4, 5), fit = "tile"))
    out.append(fitting("pot", volume(hall, 11, 0, -2), "minecraft:decorated_pot"))
    out.append(fitting("pot", volume(hall, 0, 0, -2), "minecraft:decorated_pot"))
    for z in [2, 5, 7]:
        for x in [2, 5, 8, 11, 13]:
            out.append(fitting("lamp", volume(hall, x, 3, z), "minecraft:lantern[hanging=true]"))
    for z in [2, 5]:
        for x in [3, 7, 11]:
            out.append(fitting("table", volume(hall, x, 0, z), site.items("dining_table")[0]))
            out.append(fitting("seat", volume(hall, x - 1, 0, z), site.items("dining_chair")[0] + "[facing=east]"))
            out.append(fitting("seat", volume(hall, x + 1, 0, z), site.items("dining_chair")[0] + "[facing=west]"))
    out.append(fitting("kitchen", volume(hall, 2, 0, 7), "minecraft:smoker[facing=north]"))
    out.append(fitting("storage", volume(hall, 4, 0, 7), "minecraft:barrel"))
    for x in [2, 8]:
        out.append(fitting("table", volume(hall, x, 0, -2), site.items("dining_table")[0]))
        out.append(fitting("seat", volume(hall, x - 1, 0, -2), site.items("dining_chair")[0] + "[facing=east]"))
        out.append(fitting("seat", volume(hall, x + 1, 0, -2), site.items("dining_chair")[0] + "[facing=west]"))
        out.append(fitting("arcade_lamp", volume(hall, x, 3, -3), "minecraft:lantern[hanging=true]"))
    upper = volume(hall, 8, 5, 2, 7, 1, 7)
    for turn in range(4):
        face = upper.rotate(turn)
        out.append(part("upper_wall", face.sized(height = 4, depth = 1), site.items("wall")))
    out.append(place("window", window_bay(key), upper, 1, 0, -1))
    out.append(part("upper_roof", upper.at(y = 4), site.items("stone")))
    out.append(place("parapet", rail_front(key), upper, 0, 5, 0))
    out.append(place("parapet", rail_front(key), upper.rotate(2), 0, 5, 0))
    out.append(place("parapet", rail_front(key), upper.rotate(1), 0, 5, 0))
    out.append(place("parapet", rail_front(key), upper.rotate(3), 0, 5, 0))
    out.append(place("pergola", pergola(key), hall, 0, 5, 2))
    out.append(place("parapet", rail_front(key), hall, 8, 5, 0))
    out.append(place("upper_door", upper_door(key), upper.rotate(1), 2, 0, 0))
    return out

def on_built(b):
    register_all(b)
    if not b.find(block = "kaleidoscope_cookery:table_acacia"):
        return
    hall = label_box(b, "hall")
    low = hall["min"]
    high = hall["max"]
    set("facilities/" + b.name + "-hall", {"kind": "folkways_vanilla:dining", "dimension": b.dim,
        "from": {"x": low[0], "y": low[1], "z": low[2]},
        "to": {"x": high[0], "y": high[1], "z": high[2]}})
