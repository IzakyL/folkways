load("@folkways//building", "register_all", "label_box")
load("folkways_vanilla:house_kit.star", "volume", "furniture", "ladder", "fitting", "strip")
load("folkways_vanilla:materials.star", "LOGS", "MASONRY", "PLANKS", "ROOFING", "offer")
load("folkways_vanilla:timber/modules.star", "palette", "place", "entrance", "stone_wall",
    "side_wall", "timber_panel", "gable_end", "roof_section", "dormer_roof_section", "verge", "dormer",
    "chimney", "brackets", "flower_box", "upper_flower_box")

accepts = ["zone"]
footprint = footprint(width = (17, 48), depth = (17, 48), front = "street")
knobs = [
    choice("occupants", [option("1"), option("2"), option("4")], default = "2", icon = "minecraft:red_bed"),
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
        "title": "Half-timbered cottage",
        "occupants": "Residents", "occupants.1": "One", "occupants.2": "Two", "occupants.4": "Four",
        "wall": "Plaster infill", "roof": "Roof tiles", "beam": "Timber", "base": "Foundation", "floor": "Floor",
        "error.cottage.size": "Mark a zone at least 13 by 13 blocks",
        "error.material": "Choose material for %s",
    },
    "zh_cn": {
        "title": "木筋屋",
        "occupants": "住户数", "occupants.1": "一人", "occupants.2": "两人", "occupants.4": "四人",
        "wall": "灰泥墙", "roof": "瓦面", "beam": "梁柱", "base": "基座", "floor": "地板",
        "error.cottage.size": "请标记至少 13 × 13 格的区域",
        "error.material": "请为%s选择材料",
    },
    "zh_hk": {
        "title": "木筋屋",
        "occupants": "住戶數", "occupants.1": "一人", "occupants.2": "兩人", "occupants.4": "四人",
        "wall": "灰泥牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.cottage.size": "請標記至少 13 × 13 格的區域",
        "error.material": "請為%s選擇材料",
    },
    "zh_tw": {
        "title": "木筋屋",
        "occupants": "住戶數", "occupants.1": "一人", "occupants.2": "兩人", "occupants.4": "四人",
        "wall": "灰泥牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.cottage.size": "請標記至少 13 × 13 格的區域",
        "error.material": "請為%s選擇材料",
    },
}

def draw(site):
    zone = site.zone
    if zone.width < 13 or zone.depth < 13:
        reject("error.cottage.size")
    for name in ["wall", "roof", "beam", "base", "floor"]:
        if not site.items(name):
            reject("error.material", translated(name))
    room = site.settle(zone.sized(width = 13, depth = 13, height = 1,
        anchor = "center", parity = "world_low"), at = "median", offset = 1)
    key = palette(site)
    base = room.at(y = -1)
    out = [clear("interior", room.sized(height = 19)), part("base", base, site.items("base"))]
    below = fill_below(base)
    if below != None:
        out.append(part("footing", below, site.items("base")))
    out.append(part("floor", volume(room, 1, -1, 1, width = 11, depth = 11), site.items("floor")))
    out.append(place("entrance", entrance(key), room, 0, -1, -2, labels = ["entry"]))
    for turn in [1, 2, 3]:
        face = room.rotate(turn)
        out.append(place("stone_wall", stone_wall(key) if turn == 2 else side_wall(key), face, 0, 0, 0))
    for turn in [0, 1, 2, 3]:
        face = room.rotate(turn)
        out.append(place("brackets", brackets(key), face, 0, 2, -1))
        if turn % 2 == 0:
            out.append(place("gable", gable_end(key), face, -1, 4, -1))
            out.append(place("verge", verge(key), face, -2, 7, -2))
        else:
            out.append(stamp("timber", timber_panel(key),
                volume(face, -1, 4, -1, width = 15, height = 4), fit = "tile"))
    deck = volume(room, 0, 4, 0, width = 13, depth = 13)
    out.append(part("upper_floor", subtract(deck, volume(room, 1, 4, 1)), site.items("floor")))
    out.append(part("ladder_support", volume(room, 0, 4, 1, height = 2), site.items("beam"), orient = "y"))
    out.append(ladder(room, 5))
    for z, depth in [(-2, 5), (6, 9)]:
        out.append(stamp("roof", roof_section(key), volume(room, -2, 8, z, width = 17, height = 9, depth = depth),
            fit = "tile", labels = ["roof"]))
    out.append(stamp("roof", dormer_roof_section(key), volume(room, -2, 8, 3, width = 17, height = 9, depth = 3),
        fit = "tile", labels = ["roof"]))
    out.append(place("dormer", dormer(key), room, 8, 10, 2))
    out.append(place("chimney", chimney(key), room, 7, 13, 10))
    out.append(place("planter", flower_box(key), room, 2, 0, -1))
    out.append(place("planter", flower_box(key), room, 9, 0, -1))
    out.append(place("planter", upper_flower_box(key), room, 5, 7, -2))
    for z in [2, 9]:
        out.append(strip("upper_lamp_chain", volume(room, 6, 10, z, height = 6), "minecraft:chain[axis=y]"))
        out.append(fitting("upper_lamp", volume(room, 6, 9, z), "minecraft:lantern[hanging=true]"))
    for x in [0, 12]:
        out.append(fitting("upper_storage", volume(room, x, 5, 9), "minecraft:barrel"))
    style = {
        "bed": "minecraft:red_bed", "storage": "minecraft:barrel", "decoration": "minecraft:bookshelf",
        "table": "minecraft:spruce_fence", "tabletop": "minecraft:spruce_pressure_plate",
        "carpet": "minecraft:red_carpet", "lamp": "minecraft:lantern",
    }
    out += furniture(room.sized(height = 4), style, int(site.choice("occupants")))
    return out

def on_built(b):
    register_all(b)
