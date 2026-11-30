load("@folkways//building", "register_all", "label_box")
load("folkways_vanilla:house_kit.star", "volume", "furniture", "fitting")
load("folkways_vanilla:materials.star", "LOGS", "PLANKS", "ROOFING", "offer")
load("folkways_vanilla:med/modules.star", "module", "palette", "place", "wall_section", "window_bay",
    "entrance", "outside_stair", "upper_door")

accepts = ["zone"]
footprint = footprint(width = (23, 48), depth = (27, 48), front = "street")
knobs = [
    choice("occupants", [option("2"), option("4")], default = "2", icon = "minecraft:red_bed"),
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
        "title": "Mediterranean courtyard house",
        "occupants": "Residents", "occupants.2": "Two", "occupants.4": "Four",
        "wall": "White walls", "roof": "Roof tiles", "beam": "Timber", "stone": "Sandstone", "floor": "Floor",
        "error.house.size": "Mark a zone at least 19 by 19 blocks",
        "error.material": "Choose material for %s",
    },
    "zh_cn": {
        "title": "地中海内院住宅",
        "occupants": "住户数", "occupants.2": "两人", "occupants.4": "四人",
        "wall": "白墙", "roof": "瓦面", "beam": "梁柱", "stone": "砂岩", "floor": "地板",
        "error.house.size": "请标记至少 19 × 19 格的区域",
        "error.material": "请为%s选择材料",
    },
    "zh_hk": {
        "title": "地中海內院住宅",
        "occupants": "住戶數", "occupants.2": "兩人", "occupants.4": "四人",
        "wall": "白牆", "roof": "瓦面", "beam": "樑柱", "stone": "砂岩", "floor": "地板",
        "error.house.size": "請標記至少 19 × 19 格的區域",
        "error.material": "請為%s選擇材料",
    },
    "zh_tw": {
        "title": "地中海內院住宅",
        "occupants": "住戶數", "occupants.2": "兩人", "occupants.4": "四人",
        "wall": "白牆", "roof": "瓦面", "beam": "樑柱", "stone": "砂岩", "floor": "地板",
        "error.house.size": "請標記至少 19 × 19 格的區域",
        "error.material": "請為%s選擇材料",
    },
}

def draw(site):
    zone = site.zone
    if zone.width < 19 or zone.depth < 19:
        reject("error.house.size")
    for slot in ["wall", "roof", "beam", "stone", "floor"]:
        if not site.items(slot):
            reject("error.material", translated(slot))
    room = site.settle(zone.sized(width = 19, depth = 19, height = 1,
        anchor = "center", parity = "world_low"), at = "median", offset = 1)
    key = palette(site)
    base = room.at(y = -1)
    out = [clear("interior", room.sized(height = 14)), part("base", base, site.items("stone"))]
    below = fill_below(base)
    if below != None:
        out.append(part("footing", below, site.items("stone")))
    hall = volume(room, 0, 0, 8, 19, 1, 11)
    for turn in range(4):
        face = hall.rotate(turn)
        out.append(stamp("wall", wall_section(key), face.sized(height = 4, depth = 1), fit = "tile"))
        out.append(place("window", window_bay(key), face, 3, 0, -1))
    out.append(place("entrance", entrance(key), hall, 8, -1, -2, labels = ["entry"]))
    out.append(part("floor", volume(hall, 1, -1, 1, 17, 1, 9), site.items("floor")))
    out.append(part("deck", hall.at(y = 4), site.items("stone")))
    upper = hall.at(y = 5)
    for turn in range(4):
        face = upper.rotate(turn)
        out.append(stamp("wall", wall_section(key), face.sized(height = 4, depth = 1), fit = "tile"))
        out.append(place("window", window_bay(key), face, 3, 0, -1))
    out.append(part("roof", upper.at(y = 4), site.items("stone")))
    for turn in range(4):
        out.append(part("roof_trim", upper.rotate(turn).at(y = 5).sized(depth = 1), site.items("roof")))
    out.append(part("landing", volume(room, 11, 4, 6, 3, 1, 3), site.items("stone")))
    out.append(place("upper_door", upper_door(key), upper, 11, 0, 0))
    # Two fixed front wings frame an open courtyard.
    key.update({
        "j": key["<"].replace("east", "south"),
        "k": key[">"].replace("west", "north"),
    })
    wing = module(key, [
        ["BBBBX", "B....", "B....", "B...X", "B....", "B....", "BBLBX"],
        ["WGGWS", "W....", "W....", "W...S", "W....", "W....", "WWUWS"],
        ["WGGWS", "W...j", "W...k", "W...S", "W...j", "W...k", "WWWWS"],
        ["WWWWS", "W...S", "W...S", "W...S", "W...S", "W...S", "WWWWS"],
        ["SSSSS", "SSSSS", "SSSSS", "SSSSS", "SSSSS", "SSSSS", "SSSSS"],
        ["WWWWX", "W..WG", "W..WG", "W..WX", "W..WG", "W..WG", "WWLWX"],
        ["WGGWC", "W..WC", "W..WC", "W..WC", "W..WC", "W..WC", "WWUWC"],
        ["WGGW.", "W..W.", "W..W.", "W..W.", "W..W.", "W..W.", "WWWW."],
        ["WWWW.", "W..W.", "W..W.", "W..W.", "W..W.", "W..W.", "WWWW."],
        ["SSSSS", "SSSSS", "SSSSS", "SSSSS", "SSSSS", "SSSSS", "SSSSS"],
        ["HHHHH", "HBBBH", "HBBBH", "HBBBH", "HBBBH", "HBBBH", "HHHHH"],
        [".HHH.", ".HHH.", ".HHH.", ".HHH.", ".HHH.", ".HHH.", ".HHH."],
    ])
    out.append(place("wing", wing, room, 0, 0, 0))
    out.append(stamp("wing", wing, volume(room, 14, 0, 0, wing.width, wing.height, wing.depth).mirror(),
        fit = "exact"))
    for x in [0, 14]:
        out.append(part("bridge", volume(room, x, 4, 7, 5, 1, 1), site.items("stone")))
        out.append(place("upper_door", upper_door(key), upper, x + 1, 0, 0))
        out.append(fitting("pot", volume(room, x + 2, 0, 7), "minecraft:decorated_pot"))
    out.append(place("stairs", outside_stair(key), room, 11, -1, 0))
    key.update({"v": "minecraft:water"})
    out.append(place("fountain", module(key, [
        ["SSS", "SvS", "SSS"],
    ]), room, 6, 0, 2))
    style = {
        "bed": "minecraft:red_bed", "storage": "minecraft:barrel", "decoration": "minecraft:bookshelf",
        "table": "minecraft:spruce_fence", "tabletop": "minecraft:spruce_pressure_plate",
        "carpet": "minecraft:orange_carpet", "lamp": "minecraft:lantern",
    }
    out += furniture(hall.sized(height = 4), style, int(site.choice("occupants")))
    return out

def on_built(b):
    register_all(b)
