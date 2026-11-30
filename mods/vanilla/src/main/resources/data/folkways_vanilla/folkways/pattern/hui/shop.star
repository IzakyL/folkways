load("@folkways//building", "register_all", "label_box")
load("folkways_vanilla:house_kit.star", "volume", "furniture", "fitting")
load("folkways_vanilla:materials.star", "LOGS", "MASONRY", "PLANKS", "ROOFING", "offer")
load("folkways_vanilla:hui/modules.star", "palette", "place", "wall_section", "window_bay",
    "door_bay", "roof_section", "horse_end", "module")

accepts = ["zone"]
footprint = footprint(width = (19, 48), depth = (19, 48), front = "street")
knobs = [
    choice("occupants", [option("1"), option("2")], default = "2", icon = "minecraft:red_bed"),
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
        "title": "Huizhou shop-house",
        "occupants": "Residents", "occupants.1": "One", "occupants.2": "Two",
        "wall": "White walls", "roof": "Roof tiles", "beam": "Timber", "base": "Foundation", "floor": "Floor",
        "error.shop.size": "Mark a zone at least 15 by 13 blocks",
        "error.material": "Choose material for %s",
    },
    "zh_cn": {
        "title": "徽派商铺",
        "occupants": "住户数", "occupants.1": "一人", "occupants.2": "两人",
        "wall": "粉墙", "roof": "瓦面", "beam": "梁柱", "base": "基座", "floor": "地板",
        "error.shop.size": "请标记至少 15 × 13 格的区域",
        "error.material": "请为%s选择材料",
    },
    "zh_hk": {
        "title": "徽派商舖",
        "occupants": "住戶數", "occupants.1": "一人", "occupants.2": "兩人",
        "wall": "粉牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.shop.size": "請標記至少 15 × 13 格的區域",
        "error.material": "請為%s選擇材料",
    },
    "zh_tw": {
        "title": "徽派商舖",
        "occupants": "住戶數", "occupants.1": "一人", "occupants.2": "兩人",
        "wall": "粉牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.shop.size": "請標記至少 15 × 13 格的區域",
        "error.material": "請為%s選擇材料",
    },
}

def draw(site):
    zone = site.zone
    if zone.width < 15 or zone.depth < 13:
        reject("error.shop.size")
    for key in ["wall", "roof", "beam", "base", "floor"]:
        if not site.items(key):
            reject("error.material", translated(key))
    room = site.settle(zone.sized(width = 15, depth = 13, height = 1,
        anchor = "center", parity = "world_low"), at = "median", offset = 1)
    key = palette(site)
    base = room.at(y = -1)
    out = [clear("interior", room.sized(height = 14)), part("base", base, site.items("base"))]
    below = fill_below(base)
    if below != None:
        out.append(part("footing", below, site.items("base")))
    out.append(part("floor", volume(room, 1, -1, 1, width = 13, depth = 11), site.items("floor")))
    out.append(place("entrance", door_bay(key), room, 1, -1, -2, labels = ["entry"]))
    out.append(place("wall", wall_section(key), room, 1, 0, 0))
    out.append(place("wall", wall_section(key), room, 5, 0, 0))
    out.append(place("wall", wall_section(key), room, 6, 0, 0))
    key["C"] = "minecraft:spruce_planks"
    out.append(place("counter", module(key, [
        ["CCCCCCW"], ["......W"], ["......W"], ["MMMMMMW"], ["WWWWWWW"], ["WWWWWWW"],
    ]), room, 7, 0, 0))
    key["c"] = "minecraft:oak_trapdoor[facing=north,open=true]"
    out.append(place("counter_facing", module(key, [["cccccc"]]), room, 7, 0, -1))
    out.append(fitting("display", volume(room, 8, 1, 0), "minecraft:potted_fern"))
    out.append(fitting("display", volume(room, 11, 1, 0), "minecraft:chest[facing=north]"))
    back = room.rotate(2)
    for x in [1, 10]:
        out.append(place("window", window_bay(key), back, x, 0, 0))
    out.append(stamp("wall", wall_section(key), volume(back, 5, 0, 0, width = 5, height = 6), fit = "tile"))
    out.append(place("partition", module(key, [
        ["WWWWWWLWWWWWW"], ["WWWWWWUWWWWWW"], ["WWWWWWWWWWWWW"],
        ["WWWWWWWWWWWWW"], ["WWWWWWWWWWWWW"],
    ]), room, 1, 0, 5))
    end = horse_end(key)
    out.append(place("gable", end, room, -1, 0, -1))
    out.append(stamp("gable", end, volume(room, 13, 0, -1, end.width, end.height, end.depth).mirror(),
        fit = "exact"))
    for turn in [1, 3]:
        face = room.rotate(turn)
        out.append(place("wall", module(key, [["WW"], ["WW"]]), face, 5, 2, 0))
        for x in [3, 9]:
            out.append(place("side_window", module(key, [["M"], ["M"]]), face, x, 2, 0))
    out.append(stamp("roof", roof_section(key), volume(room, 1, 5, -1, width = 13, height = 6, depth = 15),
        fit = "tile", labels = ["roof"]))
    style = {
        "bed": "minecraft:red_bed", "storage": "minecraft:barrel", "decoration": "minecraft:bookshelf",
        "table": "minecraft:spruce_fence", "tabletop": "minecraft:spruce_pressure_plate",
        "carpet": "minecraft:red_carpet", "lamp": "minecraft:lantern",
    }
    out += furniture(volume(room, 0, 0, 5, width = 15, height = 5, depth = 8), style, int(site.choice("occupants")))
    for x in [2, 5, 8, 11]:
        for z in [2, 4]:
            out.append(fitting("lamp", volume(room, x, 4, z), "minecraft:lantern[hanging=true]"))
    for x in [2, 4, 10, 12]:
        out.append(fitting("stock", volume(room, x, 0, 4), "minecraft:barrel"))
        out.append(fitting("shelf", volume(room, x, 1, 4), "minecraft:bookshelf"))
    out.append(fitting("work", volume(room, 2, 0, 2), "minecraft:crafting_table"))
    return out

def on_built(b):
    register_all(b)
