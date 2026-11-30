load("@folkways//building", "register_all", "label_box")
load("folkways_vanilla:house_kit.star", "volume", "furniture")
load("folkways_vanilla:materials.star", "LOGS", "PLANKS", "ROOFING", "offer")
load("folkways_vanilla:med/modules.star", "palette", "place", "wall_section", "window_bay",
    "entrance", "arcade", "arcade_roof", "rail_short", "rail_front", "rail_long", "rail_stair",
    "outside_stair", "pergola", "upper_front", "upper_door", "terrace_seating", "arcade_seating")

accepts = ["zone"]
footprint = footprint(width = (20, 48), depth = (24, 48), front = "street")
knobs = [
    choice("occupants", [option("1"), option("2"), option("4")], default = "2", icon = "minecraft:red_bed"),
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
        "title": "Mediterranean cottage",
        "occupants": "Residents", "occupants.1": "One", "occupants.2": "Two", "occupants.4": "Four",
        "wall": "White walls", "roof": "Roof tiles", "beam": "Timber", "stone": "Sandstone", "floor": "Floor",
        "error.cottage.size": "Mark a zone at least 16 by 16 blocks",
        "error.material": "Choose material for %s",
    },
    "zh_cn": {
        "title": "地中海民居",
        "occupants": "住户数", "occupants.1": "一人", "occupants.2": "两人", "occupants.4": "四人",
        "wall": "白墙", "roof": "瓦面", "beam": "梁柱", "stone": "砂岩", "floor": "地板",
        "error.cottage.size": "请标记至少 16 × 16 格的区域",
        "error.material": "请为%s选择材料",
    },
    "zh_hk": {
        "title": "地中海民居",
        "occupants": "住戶數", "occupants.1": "一人", "occupants.2": "兩人", "occupants.4": "四人",
        "wall": "白牆", "roof": "瓦面", "beam": "樑柱", "stone": "砂岩", "floor": "地板",
        "error.cottage.size": "請標記至少 16 × 16 格的區域",
        "error.material": "請為%s選擇材料",
    },
    "zh_tw": {
        "title": "地中海民居",
        "occupants": "住戶數", "occupants.1": "一人", "occupants.2": "兩人", "occupants.4": "四人",
        "wall": "白牆", "roof": "瓦面", "beam": "樑柱", "stone": "砂岩", "floor": "地板",
        "error.cottage.size": "請標記至少 16 × 16 格的區域",
        "error.material": "請為%s選擇材料",
    },
}

def draw(site):
    zone = site.zone
    if zone.width < 16 or zone.depth < 16:
        reject("error.cottage.size")
    for slot in ["wall", "roof", "beam", "stone", "floor"]:
        if not site.items(slot):
            reject("error.material", translated(slot))
    plot = site.settle(zone.sized(width = 16, depth = 16, height = 1,
        anchor = "center", parity = "world_low"), at = "median", offset = 1)
    room = volume(plot, 0, 0, 5, 13, 1, 11)
    key = palette(site)
    base = room.at(y = -1)
    out = [clear("interior", plot.sized(height = 12)), part("base", base, site.items("stone"))]
    for footing in [base, volume(room, 0, -1, -4, 7, 1, 4),
            volume(room, 13, -1, -2, 3, 1, 7), volume(room, 6, -1, -2, 3, 1, 2)]:
        below = fill_below(footing)
        if below != None:
            out.append(part("footing", below, site.items("stone")))
    out.append(part("floor", volume(room, 1, -1, 1, 11, 1, 9), site.items("floor")))
    for turn in range(4):
        face = room.rotate(turn)
        out.append(stamp("wall", wall_section(key), face.sized(height = 4, depth = 1), fit = "tile"))
        if turn == 0:
            out.append(place("window", window_bay(key), face, 1, 0, -1))
            out.append(place("entrance", entrance(key), face, 6, -1, -2, labels = ["entry"]))
            out.append(place("window", window_bay(key), face, 9, 0, -1))
        else:
            out.append(place("window", window_bay(key), face, 3, 0, -1))
    out.append(part("deck", room.at(y = 4), site.items("stone")))
    out.append(place("arcade", arcade(key), room, 0, -1, -4))
    out.append(stamp("tiles", arcade_roof(key), volume(room, 0, 2, -5, 7, 4, 5), fit = "tile"))
    upper = volume(room, 0, 5, 0, 6, 1, 11)
    for turn in range(4):
        face = upper.rotate(turn)
        out.append(part("upper_wall", face.sized(height = 4, depth = 1), site.items("wall")))
    out.append(place("upper_window", upper_front(key), upper, 0, 0, -1))
    out.append(place("upper_door", upper_door(key), upper.rotate(3), 3, 0, 0))
    out.append(part("upper_roof", upper.at(y = 4), site.items("stone")))
    out.append(place("parapet", rail_short(key), upper, 0, 5, 0))
    out.append(place("parapet", rail_short(key), upper.rotate(2), 0, 5, 0))
    for turn in [1, 3]:
        out.append(place("parapet", rail_long(key), upper.rotate(turn), 0, 5, 0))
    out.append(place("parapet", rail_front(key), room, 6, 5, 0))
    out.append(place("parapet", rail_front(key), room.rotate(2), 0, 5, 0))
    out.append(place("parapet", rail_stair(key), room.rotate(3), 0, 5, 0))
    out.append(place("stairs", outside_stair(key), room, 13, -1, -2))
    out.append(place("pergola", pergola(key), room, 6, 5, 3))
    out.append(place("terrace_seating", terrace_seating(key), room, 7, 5, 4))
    out.append(place("arcade_seating", arcade_seating(key), room, 1, 0, -3))
    style = {
        "bed": "minecraft:red_bed", "storage": "minecraft:barrel", "decoration": "minecraft:bookshelf",
        "table": "minecraft:spruce_fence", "tabletop": "minecraft:spruce_pressure_plate",
        "carpet": "minecraft:orange_carpet", "lamp": "minecraft:lantern",
    }
    out += furniture(room.sized(height = 4), style, int(site.choice("occupants")))
    return out

def on_built(b):
    register_all(b)
