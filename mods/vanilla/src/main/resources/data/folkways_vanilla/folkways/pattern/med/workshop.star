load("@folkways//building", "register_all", "label_box")
load("folkways_vanilla:house_kit.star", "volume", "fitting")
load("folkways_vanilla:materials.star", "LOGS", "PLANKS", "ROOFING", "offer")
load("folkways_vanilla:med/modules.star", "palette", "place", "wall_section", "window_bay",
    "entrance", "market_arcade", "market_roof", "rail_front")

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
        "title": "Mediterranean workshop",
        "wall": "White walls", "roof": "Roof tiles", "beam": "Timber", "stone": "Sandstone", "floor": "Floor",
        "error.workshop.size": "Mark a zone at least 15 by 15 blocks",
        "error.material": "Choose material for %s",
    },
    "zh_cn": {
        "title": "地中海陶织作坊",
        "wall": "白墙", "roof": "瓦面", "beam": "梁柱", "stone": "砂岩", "floor": "地板",
        "error.workshop.size": "请标记至少 15 × 15 格的区域",
        "error.material": "请为%s选择材料",
    },
    "zh_hk": {
        "title": "地中海陶織作坊",
        "wall": "白牆", "roof": "瓦面", "beam": "樑柱", "stone": "砂岩", "floor": "地板",
        "error.workshop.size": "請標記至少 15 × 15 格的區域",
        "error.material": "請為%s選擇材料",
    },
    "zh_tw": {
        "title": "地中海陶織作坊",
        "wall": "白牆", "roof": "瓦面", "beam": "樑柱", "stone": "砂岩", "floor": "地板",
        "error.workshop.size": "請標記至少 15 × 15 格的區域",
        "error.material": "請為%s選擇材料",
    },
}

def draw(site):
    zone = site.zone
    if zone.width < 15 or zone.depth < 15:
        reject("error.workshop.size")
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
    out.append(place("entrance", entrance(key), hall, 12, -1, -2))
    out.append(part("floor", volume(hall, 1, -1, 1, 13, 1, 7), site.items("floor")))
    out.append(part("deck", hall.at(y = 4), site.items("stone")))
    out.append(place("arcade", market_arcade(key), hall, 0, -1, -4))
    out.append(stamp("tiles", market_roof(key), volume(hall, 0, 3, -5, 11, 4, 5), fit = "tile"))
    out.append(fitting("pot", volume(hall, 11, 0, -2), "minecraft:decorated_pot"))
    out.append(fitting("pot", volume(hall, 0, 0, -2), "minecraft:decorated_pot"))
    for z in [2, 5, 7]:
        for x in [2, 5, 8, 11, 13]:
            out.append(fitting("lamp", volume(hall, x, 3, z), "minecraft:lantern[hanging=true]"))
    for x, block in [(2, "crafting_table"), (4, "furnace"), (6, "loom"), (8, "stonecutter"),
            (10, "barrel"), (12, "decorated_pot")]:
        out.append(fitting("workstation", volume(hall, x, 0, 6), "minecraft:" + block))
    for x, block in [(2, "decorated_pot"), (4, "loom"), (6, "orange_wool"), (8, "decorated_pot")]:
        out.append(fitting("display", volume(hall, x, 0, -2), "minecraft:" + block))
    for x in [2, 5, 8]:
        out.append(fitting("arcade_lamp", volume(hall, x, 3, -3), "minecraft:lantern[hanging=true]"))
    out.append(place("parapet", rail_front(key), hall, 0, 5, 8))
    out.append(part("chimney", volume(hall, 12, 5, 7, height = 3), site.items("wall")))
    out.append(part("chimney_cap", volume(hall, 12, 8, 7), site.items("roof")))
    return out

def on_built(b):
    register_all(b)
