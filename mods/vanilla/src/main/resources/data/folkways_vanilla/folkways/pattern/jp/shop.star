load("@folkways//building", "register_all", "label_box")
load("folkways_vanilla:house_kit.star", "volume", "fitting", "furniture")
load("folkways_vanilla:materials.star", "LOGS", "MASONRY", "PLANKS", "ROOFING", "offer")
load("folkways_vanilla:jp/modules.star", "palette", "place", "window_wall",
    "veranda", "roof_section", "gable_end", "rafter_section", "window_hood", "module")

accepts = ["zone"]
footprint = footprint(width = (17, 48), depth = (21, 48), front = "street")
knobs = [
    choice("occupants", [option("1"), option("2")], default = "2", icon = "minecraft:red_bed"),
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
        "title": "Japanese machiya shop",
        "occupants": "Residents", "occupants.1": "One", "occupants.2": "Two",
        "wall": "White walls", "roof": "Roof tiles", "beam": "Timber", "base": "Foundation", "floor": "Floor",
        "error.shop.size": "Mark a zone at least 13 by 13 blocks",
        "error.material": "Choose material for %s",
    },
    "zh_cn": {
        "title": "日式町屋商铺",
        "occupants": "住户数", "occupants.1": "一人", "occupants.2": "两人",
        "wall": "粉墙", "roof": "瓦面", "beam": "梁柱", "base": "基座", "floor": "地板",
        "error.shop.size": "请标记至少 13 × 13 格的区域",
        "error.material": "请为%s选择材料",
    },
    "zh_hk": {
        "title": "日式町屋商舖",
        "occupants": "住戶數", "occupants.1": "一人", "occupants.2": "兩人",
        "wall": "粉牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.shop.size": "請標記至少 13 × 13 格的區域",
        "error.material": "請為%s選擇材料",
    },
    "zh_tw": {
        "title": "日式町屋商舖",
        "occupants": "住戶數", "occupants.1": "一人", "occupants.2": "兩人",
        "wall": "粉牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.shop.size": "請標記至少 13 × 13 格的區域",
        "error.material": "請為%s選擇材料",
    },
}

def draw(site):
    zone = site.zone
    if zone.width < 13 or zone.depth < 13:
        reject("error.shop.size")
    for key in ["wall", "roof", "beam", "base", "floor"]:
        if not site.items(key):
            reject("error.material", translated(key))
    room = site.settle(zone.sized(width = 13, depth = 13, height = 1,
        anchor = "center", parity = "world_low"), at = "median", offset = 2)
    key = palette(site)
    base = room.at(y = -1)
    out = [clear("interior", room.sized(height = 12)), part("base", base, site.items("base"))]
    below = fill_below(base)
    if below != None:
        out.append(part("footing", below, site.items("base")))
    out.append(part("floor", volume(room, 1, -1, 1, width = 11, depth = 11), site.items("floor")))
    key.update({
        "c": "minecraft:spruce_planks",
        "G": "minecraft:glass_pane[east=true,west=true]",
    })
    out.append(place("shopfront", module(key, [
        ["PccccPLlPcccP"],
        ["PGGGGPUuPGGGP"],
        ["PggggPXXPgggP"],
        ["XXXXXXXXXXXXX"],
    ]), room, 0, 0, 0))
    for turn in [1, 2, 3]:
        out.append(place("wall", window_wall(key), room.rotate(turn), 0, 0, 0))
    out.append(place("engawa", veranda(key), room, 0, -2, -4, labels = ["entry"]))
    out.append(place("shop_awning", module(key, [
        ["HNNNNNNNNNNNH", "HRRRRRRRRRRRH"],
    ]), room, 0, 4, -2))
    out.append(place("partition", module(key, [
        ["WWWWWLWWWWW"], ["WWWWWUWWWWW"], ["WWWWWWWWWWW"], ["XXXXXXXXXXX"],
    ]), room, 1, 0, 5))
    out.append(part("ceiling", volume(room, 0, 4, 0, width = 13, depth = 13), site.items("floor")))
    out.append(stamp("rafter", rafter_section(key), volume(room, -2, 4, -1, width = 17, depth = 15),
        fit = "tile"))
    out.append(stamp("roof", roof_section(key), volume(room, -2, 5, -1, width = 17, height = 7, depth = 15),
        fit = "tile", labels = ["roof"]))
    for turn in [0, 2]:
        out.append(place("gable", gable_end(key), room.rotate(turn), -2, 5, -3))
    for x in [2, 5, 8, 11]:
        for z in [2, 4]:
            out.append(fitting("lamp", volume(room, x, 3, z), "minecraft:lantern[hanging=true]"))
        out.append(fitting("stock", volume(room, x, 0, 4), "minecraft:barrel"))
    for x in [2, 3, 4, 8, 9, 10]:
        out.append(fitting("counter", volume(room, x, 0, 2), "minecraft:spruce_planks"))
    out.append(fitting("display", volume(room, 3, 1, 2), "minecraft:potted_fern"))
    out.append(fitting("display", volume(room, 9, 1, 2), "minecraft:chest[facing=north]"))
    style = {
        "bed": "minecraft:red_bed", "storage": "minecraft:barrel", "decoration": "minecraft:bookshelf",
        "table": "minecraft:spruce_fence", "tabletop": "minecraft:spruce_pressure_plate",
        "carpet": "minecraft:white_carpet", "lamp": "minecraft:lantern",
    }
    out += furniture(volume(room, 0, 0, 5, width = 13, height = 4, depth = 8),
        style, int(site.choice("occupants")))
    return out

def on_built(b):
    register_all(b)
