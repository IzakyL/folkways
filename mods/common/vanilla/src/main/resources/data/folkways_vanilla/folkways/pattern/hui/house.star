load("@folkways//building", "register_all", "label_box")
load("folkways_vanilla:house_kit.star", "volume", "furniture", "fitting", "ladder")
load("folkways_vanilla:materials.star", "LOGS", "MASONRY", "PLANKS", "ROOFING", "offer")
load("folkways_vanilla:hui/modules.star", "palette", "place", "wall_section", "window_bay",
    "door_bay", "roof_section", "horse_end", "lower_end", "module")

accepts = ["zone"]
footprint = footprint(width = (19, 48), depth = (19, 48), front = "street")
knobs = [
    choice("occupants", [option("2"), option("4")], default = "2", icon = "minecraft:red_bed"),
    items("wall", ["minecraft:white_concrete", "minecraft:calcite", "minecraft:smooth_quartz"],
        default = ["minecraft:white_concrete"], icon = "minecraft:white_concrete"),
    items("roof", offer(["minecraft:deepslate_tiles"], ROOFING),
        default = ["minecraft:deepslate_tiles"], icon = "minecraft:deepslate_tiles"),
    items("beam", offer(["minecraft:stripped_dark_oak_log"], LOGS),
        default = ["minecraft:stripped_dark_oak_log"], icon = "minecraft:stripped_dark_oak_log"),
    items("base", offer(["minecraft:stone_bricks"], MASONRY),
        default = ["minecraft:stone_bricks"], icon = "minecraft:stone_bricks"),
    items("floor", offer(["minecraft:spruce_planks"], PLANKS),
        default = ["minecraft:spruce_planks"], icon = "minecraft:spruce_planks"),
]
lang = {
    "en_us": {
        "title": "Huizhou two-storey house",
        "occupants": "Residents", "occupants.1": "One", "occupants.2": "Two", "occupants.4": "Four",
        "wall": "White walls", "roof": "Roof tiles", "beam": "Timber", "base": "Foundation", "floor": "Floor",
        "error.house.size": "Mark a zone at least 15 by 13 blocks",
        "error.material": "Choose material for %s",
    },
    "zh_cn": {
        "title": "徽派两层民居",
        "occupants": "住户数", "occupants.1": "一人", "occupants.2": "两人", "occupants.4": "四人",
        "wall": "粉墙", "roof": "瓦面", "beam": "梁柱", "base": "基座", "floor": "地板",
        "error.house.size": "请标记至少 15 × 13 格的区域",
        "error.material": "请为%s选择材料",
    },
    "zh_hk": {
        "title": "徽派兩層民居",
        "occupants": "住戶數", "occupants.1": "一人", "occupants.2": "兩人", "occupants.4": "四人",
        "wall": "粉牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.house.size": "請標記至少 15 × 13 格的區域",
        "error.material": "請為%s選擇材料",
    },
    "zh_tw": {
        "title": "徽派兩層民居",
        "occupants": "住戶數", "occupants.1": "一人", "occupants.2": "兩人", "occupants.4": "四人",
        "wall": "粉牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.house.size": "請標記至少 15 × 13 格的區域",
        "error.material": "請為%s選擇材料",
    },
}

def draw(site):
    zone = site.zone
    if zone.width < 15 or zone.depth < 13:
        reject("error.house.size")
    for key in ["wall", "roof", "beam", "base", "floor"]:
        if not site.items(key):
            reject("error.material", translated(key))
    room = site.settle(zone.sized(width = 15, depth = 13, height = 1,
        anchor = "center", parity = "world_low"), at = "median", offset = 1)
    key = palette(site)
    base = room.at(y = -1)
    out = [clear("interior", room.sized(height = 20)), part("base", base, site.items("base"))]
    below = fill_below(base)
    if below != None:
        out.append(part("footing", below, site.items("base")))
    out.append(part("floor", volume(room, 1, -1, 1, width = 13, depth = 11), site.items("floor")))
    upper = room.at(y = 5)
    for turn in [0, 2]:
        face = room.rotate(turn)
        for x in [1, 10]:
            out.append(place("window", window_bay(key), face, x, 0, 0))
        if turn == 0:
            out.append(place("wall", wall_section(key), face, 5, 0, 0))
            out.append(place("wall", wall_section(key), face, 9, 0, 0))
            out.append(place("entrance", door_bay(key), face, 5, -1, -2, labels = ["entry"]))
        else:
            out.append(stamp("wall", wall_section(key), volume(face, 5, 0, 0, width = 5, height = 6),
                fit = "tile"))
        face = upper.rotate(turn)
        out.append(place("window", module(key, [
            ["WWWWWWWWWWWWW"], ["WWWWWWWWWWWWW"],
            ["WMWMWWMWWMWMW"], ["WMWMWWMWWMWMW"],
            ["WWWWWWWWWWWWW"], ["WWWWWWWWWWWWW"],
        ]), face, 1, 0, 0))
        out.append(stamp("waist_eave", module(key, [["H"]]), volume(face, 1, -1, -1, width = 13), fit = "tile"))
    for turn in [1, 3]:
        face = upper.rotate(turn)
        out.append(stamp("waist_eave", module(key, [["H"]]), volume(face, 0, -1, -1, width = 13), fit = "tile"))
    end = lower_end(key)
    out.append(place("wall", end, room, 0, 0, 0))
    out.append(stamp("wall", end, volume(room, 14, 0, 0, end.width, end.height, end.depth).mirror(), fit = "exact"))
    end = horse_end(key)
    out.append(place("gable", end, upper, -1, 0, -1))
    out.append(stamp("gable", end, volume(upper, 13, 0, -1, end.width, end.height, end.depth).mirror(),
        fit = "exact"))
    for z in [3, 9]:
        side = module(key, [["m"], ["m"]])
        for level in [room, upper]:
            out.append(place("side_window", side, level, 0, 2, z))
            out.append(stamp("side_window", side, volume(level, 14, 2, z, height = 2).mirror(), fit = "exact"))
    out.append(stamp("roof", roof_section(key), volume(upper, 1, 5, -1, width = 13, height = 6, depth = 15),
        fit = "tile", labels = ["roof"]))
    out.append(part("floor", subtract(volume(room, 1, 4, 1, width = 13, depth = 11),
        volume(room, 1, 4, 1)), site.items("floor")))
    out.append(ladder(room, 6))
    out.append(part("partition", volume(upper, 2, 0, 1, height = 5, depth = 3), site.items("wall")))
    out.append(part("partition", volume(upper, 1, 0, 3, height = 5), site.items("wall")))
    out.append(fitting("door", volume(upper, 2, 0, 2), "minecraft:spruce_door[facing=east,half=lower]"))
    out.append(fitting("door", volume(upper, 2, 1, 2), "minecraft:spruce_door[facing=east,half=upper]"))
    style = {
        "bed": "minecraft:red_bed", "storage": "minecraft:barrel", "decoration": "minecraft:bookshelf",
        "table": "minecraft:spruce_fence", "tabletop": "minecraft:spruce_pressure_plate",
        "carpet": "minecraft:red_carpet", "lamp": "minecraft:lantern",
    }
    out += furniture(upper.sized(height = 5), style, int(site.choice("occupants")))
    out.append(fitting("table", volume(room, 6, 0, 6), "minecraft:spruce_fence"))
    out.append(fitting("tabletop", volume(room, 6, 1, 6), "minecraft:spruce_pressure_plate"))
    out.append(part("hall_carpet", volume(room, 5, 0, 7, width = 3, depth = 3), ["minecraft:red_carpet"]))
    for x in [4, 8]:
        out.append(fitting("seat", volume(room, x, 0, 6), "minecraft:spruce_stairs[facing=north]"))
    out.append(fitting("cabinet", volume(room, 2, 0, 10), "minecraft:barrel"))
    for z in [2, 5, 8, 11]:
        for x in [2, 5, 8, 11, 13]:
            out.append(fitting("lamp", volume(room, x, 3, z), "minecraft:lantern[hanging=true]"))
    return out

def on_built(b):
    register_all(b)
