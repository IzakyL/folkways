load("@folkways//building", "register_all", "label_box")
load("folkways_vanilla:house_kit.star", "volume", "furniture")
load("folkways_vanilla:materials.star", "LOGS", "MASONRY", "PLANKS", "ROOFING", "offer")
load("folkways_vanilla:hui/modules.star", "palette", "place", "wall_section", "window_bay",
    "door_bay", "roof_section", "horse_end")

accepts = ["zone"]
footprint = footprint(width = (17, 48), depth = (19, 48), front = "street")
knobs = [
    choice("occupants", [option("1"), option("2"), option("4")], default = "2", icon = "minecraft:red_bed"),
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
        "title": "Huizhou cottage",
        "occupants": "Residents", "occupants.1": "One", "occupants.2": "Two", "occupants.4": "Four",
        "wall": "White walls", "roof": "Roof tiles", "beam": "Timber", "base": "Foundation", "floor": "Floor",
        "error.cottage.size": "Mark a zone at least 13 by 13 blocks",
        "error.material": "Choose material for %s",
    },
    "zh_cn": {
        "title": "徽派民居",
        "occupants": "住户数", "occupants.1": "一人", "occupants.2": "两人", "occupants.4": "四人",
        "wall": "粉墙", "roof": "瓦面", "beam": "梁柱", "base": "基座", "floor": "地板",
        "error.cottage.size": "请标记至少 13 × 13 格的区域",
        "error.material": "请为%s选择材料",
    },
    "zh_hk": {
        "title": "徽派民居",
        "occupants": "住戶數", "occupants.1": "一人", "occupants.2": "兩人", "occupants.4": "四人",
        "wall": "粉牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.cottage.size": "請標記至少 13 × 13 格的區域",
        "error.material": "請為%s選擇材料",
    },
    "zh_tw": {
        "title": "徽派民居",
        "occupants": "住戶數", "occupants.1": "一人", "occupants.2": "兩人", "occupants.4": "四人",
        "wall": "粉牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.cottage.size": "請標記至少 13 × 13 格的區域",
        "error.material": "請為%s選擇材料",
    },
}

def draw(site):
    zone = site.zone
    if zone.width < 13 or zone.depth < 13:
        reject("error.cottage.size")
    for key in ["wall", "roof", "beam", "base", "floor"]:
        if not site.items(key):
            reject("error.material", translated(key))
    room = site.settle(zone.sized(width = 13, depth = 13, height = 1,
        anchor = "center", parity = "world_low"), at = "median", offset = 1)
    key = palette(site)
    base = room.at(y = -1)
    out = [clear("interior", room.sized(height = 14)), part("base", base, site.items("base"))]
    below = fill_below(base)
    if below != None:
        out.append(part("footing", below, site.items("base")))
    out.append(part("floor", volume(room, 1, -1, 1, width = 11, depth = 11), site.items("floor")))
    for turn in [0, 2]:
        face = room.rotate(turn)
        for x in [1, 5, 8]:
            if x == 5 and turn == 0:
                out.append(place("entrance", door_bay(key), face, x - 1, -1, -2, labels = ["entry"]))
            elif x == 5:
                out.append(stamp("wall", wall_section(key), volume(face, x, 0, 0, width = 3, height = 6),
                    fit = "tile"))
            else:
                out.append(place("window", window_bay(key), face, x, 0, 0))
    end = horse_end(key)
    out.append(place("gable", end, room, -1, 0, -1))
    out.append(stamp("gable", end, volume(room, 11, 0, -1, end.width, end.height, end.depth).mirror(),
        fit = "exact"))
    out.append(stamp("roof", roof_section(key), volume(room, 1, 5, -1, width = 11, height = 6, depth = 15),
        fit = "tile", labels = ["roof"]))
    style = {
        "bed": "minecraft:red_bed", "storage": "minecraft:barrel", "decoration": "minecraft:bookshelf",
        "table": "minecraft:spruce_fence", "tabletop": "minecraft:spruce_pressure_plate",
        "carpet": "minecraft:red_carpet", "lamp": "minecraft:lantern",
    }
    out += furniture(room.sized(height = 5), style, int(site.choice("occupants")))
    return out

def on_built(b):
    register_all(b)
