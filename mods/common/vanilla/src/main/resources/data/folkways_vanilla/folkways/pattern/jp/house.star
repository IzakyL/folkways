load("@folkways//building", "register_all", "label_box")
load("folkways_vanilla:house_kit.star", "volume", "furniture", "fitting", "ladder")
load("folkways_vanilla:materials.star", "LOGS", "MASONRY", "PLANKS", "ROOFING", "offer")
load("folkways_vanilla:jp/modules.star", "palette", "place", "front_wall", "window_wall",
    "veranda", "roof_section", "gable_end", "rafter_section", "window_hood", "module")

accepts = ["zone"]
footprint = footprint(width = (17, 48), depth = (21, 48), front = "street")
knobs = [
    choice("occupants", [option("1"), option("2"), option("4")], default = "2", icon = "minecraft:red_bed"),
    items("wall", ["minecraft:white_concrete", "minecraft:calcite", "minecraft:smooth_quartz"],
        default = ["minecraft:white_concrete"], icon = "minecraft:white_concrete"),
    items("roof", offer(["minecraft:deepslate_tiles"], ROOFING),
        default = ["minecraft:deepslate_tiles"], icon = "minecraft:deepslate_tiles"),
    items("beam", offer(["minecraft:stripped_dark_oak_log"], LOGS),
        default = ["minecraft:stripped_dark_oak_log"], icon = "minecraft:stripped_dark_oak_log"),
    items("base", offer(["minecraft:deepslate_bricks"], MASONRY),
        default = ["minecraft:deepslate_bricks"], icon = "minecraft:deepslate_bricks"),
    items("floor", offer(["minecraft:spruce_planks"], PLANKS),
        default = ["minecraft:spruce_planks"], icon = "minecraft:spruce_planks"),
]
lang = {
    "en_us": {
        "title": "Japanese two-storey machiya",
        "occupants": "Residents", "occupants.1": "One", "occupants.2": "Two", "occupants.4": "Four",
        "wall": "White walls", "roof": "Roof tiles", "beam": "Timber", "base": "Foundation", "floor": "Floor",
        "error.house.size": "Mark a zone at least 13 by 13 blocks",
        "error.material": "Choose material for %s",
    },
    "zh_cn": {
        "title": "日式两层町屋",
        "occupants": "住户数", "occupants.1": "一人", "occupants.2": "两人", "occupants.4": "四人",
        "wall": "粉墙", "roof": "瓦面", "beam": "梁柱", "base": "基座", "floor": "地板",
        "error.house.size": "请标记至少 13 × 13 格的区域",
        "error.material": "请为%s选择材料",
    },
    "zh_hk": {
        "title": "日式兩層町屋",
        "occupants": "住戶數", "occupants.1": "一人", "occupants.2": "兩人", "occupants.4": "四人",
        "wall": "粉牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.house.size": "請標記至少 13 × 13 格的區域",
        "error.material": "請為%s選擇材料",
    },
    "zh_tw": {
        "title": "日式兩層町屋",
        "occupants": "住戶數", "occupants.1": "一人", "occupants.2": "兩人", "occupants.4": "四人",
        "wall": "粉牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.house.size": "請標記至少 13 × 13 格的區域",
        "error.material": "請為%s選擇材料",
    },
}

def draw(site):
    zone = site.zone
    if zone.width < 13 or zone.depth < 13:
        reject("error.house.size")
    for key in ["wall", "roof", "beam", "base", "floor"]:
        if not site.items(key):
            reject("error.material", translated(key))
    room = site.settle(zone.sized(width = 13, depth = 13, height = 1,
        anchor = "center", parity = "world_low"), at = "median", offset = 2)
    key = palette(site)
    base = room.at(y = -1)
    out = [clear("interior", room.sized(height = 17)), part("base", base, site.items("base"))]
    below = fill_below(base)
    if below != None:
        out.append(part("footing", below, site.items("base")))
    out.append(part("floor", volume(room, 1, -1, 1, width = 11, depth = 11), site.items("floor")))
    out.append(place("front", front_wall(key), room, 0, 0, 0))
    for turn in [1, 2, 3]:
        out.append(place("wall", window_wall(key), room.rotate(turn), 0, 0, 0))
    for turn in [1, 3]:
        out.append(place("window_hood", window_hood(key), room.rotate(turn), 0, 3, -1))
    out.append(place("engawa", veranda(key), room, 0, -2, -4, labels = ["entry"]))
    upper = room.at(y = 5)
    out.append(part("upper_floor", subtract(volume(room, 0, 4, 0, width = 13, depth = 13),
        volume(room, 1, 4, 1)), site.items("floor")))
    out.append(ladder(room, 6))
    for turn in [0, 1, 2, 3]:
        face = upper.rotate(turn)
        out.append(place("upper_wall", window_wall(key), face, 0, 0, 0))
        out.append(place("waist_eave", module(key, [["RHHHHHHHHHHHR"]]), face, 0, -1, -1))
    out.append(place("front_waist_roof", module(key, [
        ["HNNNNNNNNNNNNNH", "HRRRRRRRRRRRRRH", "..............."],
        ["...............", "...............", ".HHHHHHHHHHHHH."],
    ]), room, -1, 5, -3))
    out.append(part("ceiling", volume(upper, 0, 4, 0, width = 13, depth = 13), site.items("floor")))
    out.append(part("landing_wall", volume(upper, 2, 0, 1, height = 4, depth = 3), site.items("wall")))
    out.append(part("landing_wall", volume(upper, 1, 0, 3, height = 4), site.items("wall")))
    out.append(fitting("landing_door", volume(upper, 2, 0, 2), "minecraft:birch_door[facing=east,half=lower]"))
    out.append(fitting("landing_door", volume(upper, 2, 1, 2), "minecraft:birch_door[facing=east,half=upper]"))
    for z in [2, 5, 8, 11]:
        for x in [2, 5, 8, 11]:
            out.append(fitting("lamp", volume(room, x, 3, z), "minecraft:lantern[hanging=true]"))
    out.append(fitting("cabinet", volume(room, 2, 0, 10), "minecraft:barrel"))
    out.append(fitting("table", volume(room, 6, 0, 6), "minecraft:spruce_fence"))
    out.append(fitting("tabletop", volume(room, 6, 1, 6), "minecraft:spruce_pressure_plate"))
    out.append(part("mat", volume(room, 5, 0, 7, width = 3, depth = 2), ["minecraft:white_carpet"]))
    out.append(stamp("rafter", rafter_section(key), volume(upper, -2, 4, -1, width = 17, depth = 15),
        fit = "tile"))
    out.append(stamp("roof", roof_section(key), volume(upper, -2, 5, -1, width = 17, height = 7, depth = 15),
        fit = "tile", labels = ["roof"]))
    for turn in [0, 2]:
        out.append(place("gable", gable_end(key), upper.rotate(turn), -2, 5, -3))
    style = {
        "bed": "minecraft:red_bed", "storage": "minecraft:barrel", "decoration": "minecraft:bookshelf",
        "table": "minecraft:spruce_fence", "tabletop": "minecraft:spruce_pressure_plate",
        "carpet": "minecraft:white_carpet", "lamp": "minecraft:lantern",
    }
    out += furniture(upper.sized(height = 4), style, int(site.choice("occupants")))
    return out

def on_built(b):
    register_all(b)
