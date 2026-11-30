load("@folkways//building", "register_all", "label_box")
load("folkways_vanilla:house_kit.star", "volume", "furniture")
load("folkways_vanilla:materials.star", "LOGS", "MASONRY", "PLANKS", "ROOFING", "offer")
load("folkways_vanilla:nordic/modules.star", "palette", "place", "wall_section", "window_bay",
    "roof_section", "gable", "rear_gable", "finial", "porch", "woodpile", "roof_end", "side_lamp", "foundation")

accepts = ["zone"]
footprint = footprint(width = (15, 48), depth = (25, 48), front = "street")
knobs = [
    choice("occupants", [option("1"), option("2"), option("4")], default = "2", icon = "minecraft:red_bed"),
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
        "title": "Nordic longhouse",
        "occupants": "Residents", "occupants.1": "One", "occupants.2": "Two", "occupants.4": "Four",
        "wall": "Log walls", "roof": "Roof tiles", "beam": "Timber", "base": "Foundation", "floor": "Floor",
        "error.cottage.size": "Mark a zone at least 11 by 19 blocks",
        "error.material": "Choose material for %s",
    },
    "zh_cn": {
        "title": "北地长屋",
        "occupants": "住户数", "occupants.1": "一人", "occupants.2": "两人", "occupants.4": "四人",
        "wall": "原木墙", "roof": "瓦面", "beam": "梁柱", "base": "基座", "floor": "地板",
        "error.cottage.size": "请标记至少 11 × 19 格的区域",
        "error.material": "请为%s选择材料",
    },
    "zh_hk": {
        "title": "北地長屋",
        "occupants": "住戶數", "occupants.1": "一人", "occupants.2": "兩人", "occupants.4": "四人",
        "wall": "原木牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.cottage.size": "請標記至少 11 × 19 格的區域",
        "error.material": "請為%s選擇材料",
    },
    "zh_tw": {
        "title": "北地長屋",
        "occupants": "住戶數", "occupants.1": "一人", "occupants.2": "兩人", "occupants.4": "四人",
        "wall": "原木牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.cottage.size": "請標記至少 11 × 19 格的區域",
        "error.material": "請為%s選擇材料",
    },
}

def draw(site):
    zone = site.zone
    if zone.width < 11 or zone.depth < 19:
        reject("error.cottage.size")
    for key in ["wall", "roof", "beam", "base", "floor"]:
        if not site.items(key):
            reject("error.material", translated(key))
    room = site.settle(zone.sized(width = 11, depth = 19, height = 1,
        anchor = "center", parity = "world_low"), at = "median", offset = 1)
    key = palette(site)
    base = room.at(y = -1)
    out = [clear("interior", room.sized(height = 14)), place("base", foundation(key), room, 0, -1, 0)]
    below = fill_below(base)
    if below != None:
        out.append(part("footing", below, site.items("base")))
    for turn in [1, 3]:
        face = room.rotate(turn)
        for x, width in [(1, 2), (8, 5)]:
            out.append(stamp("wall", wall_section(key), volume(face, x, 0, 0, width = width, height = 4),
                fit = "tile"))
        for x in [3, 13]:
            out.append(place("window", window_bay(key), face, x, 0, -1))
    out.append(place("gable", gable(key), room, 0, 0, 0))
    out.append(place("gable", rear_gable(key), room, 0, 0, 18))
    out.append(stamp("roof", roof_section(key), volume(room, -1, 4, 0, width = 13, height = 8, depth = 19),
        fit = "tile", labels = ["roof"]))
    for z in [-1, 19]:
        out.append(place("roof", roof_end(key), room, -1, 4, z))
        out.append(place("finial", finial(key), room, 2, 10, z))
    out.append(place("porch", porch(key), room, 3, -1, -3, labels = ["entry"]))
    out.append(place("woodpile", woodpile(key), room.rotate(3), 8, -1, -2))
    for turn in [1, 3]:
        for x in [1, 17]:
            out.append(place("lamp", side_lamp(key), room.rotate(turn), x, 2, -1))
    style = {
        "bed": "minecraft:red_bed", "storage": "minecraft:barrel", "decoration": "minecraft:bookshelf",
        "table": "minecraft:spruce_fence", "tabletop": "minecraft:spruce_pressure_plate",
        "carpet": "minecraft:red_carpet", "lamp": "minecraft:lantern",
    }
    out += furniture(room.sized(height = 4), style, int(site.choice("occupants")))
    return out

def on_built(b):
    register_all(b)
