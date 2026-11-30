load("@folkways//building", "register_all", "label_box")
load("folkways_vanilla:house_kit.star", "volume", "furniture", "fitting")
load("folkways_vanilla:materials.star", "LOGS", "PLANKS", "ROOFING", "offer")
load("folkways_vanilla:med/modules.star", "palette", "place", "module", "wall_section",
    "window_bay", "entrance", "market_arcade", "arcade_roof")

accepts = ["zone"]
footprint = footprint(width = (19, 48), depth = (25, 48), front = "street")
knobs = [
    choice("occupants", [option("1"), option("2")], default = "2", icon = "minecraft:red_bed"),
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
        "title": "Mediterranean shop",
        "occupants": "Residents", "occupants.1": "One", "occupants.2": "Two",
        "wall": "White walls", "roof": "Roof tiles", "beam": "Timber", "stone": "Sandstone", "floor": "Floor",
        "error.shop.size": "Mark a zone at least 15 by 17 blocks",
        "error.material": "Choose material for %s",
    },
    "zh_cn": {
        "title": "地中海商铺",
        "occupants": "住户数", "occupants.1": "一人", "occupants.2": "两人",
        "wall": "白墙", "roof": "瓦面", "beam": "梁柱", "stone": "砂岩", "floor": "地板",
        "error.shop.size": "请标记至少 15 × 17 格的区域",
        "error.material": "请为%s选择材料",
    },
    "zh_hk": {
        "title": "地中海商舖",
        "occupants": "住戶數", "occupants.1": "一人", "occupants.2": "兩人",
        "wall": "白牆", "roof": "瓦面", "beam": "樑柱", "stone": "砂岩", "floor": "地板",
        "error.shop.size": "請標記至少 15 × 17 格的區域",
        "error.material": "請為%s選擇材料",
    },
    "zh_tw": {
        "title": "地中海商舖",
        "occupants": "住戶數", "occupants.1": "一人", "occupants.2": "兩人",
        "wall": "白牆", "roof": "瓦面", "beam": "樑柱", "stone": "砂岩", "floor": "地板",
        "error.shop.size": "請標記至少 15 × 17 格的區域",
        "error.material": "請為%s選擇材料",
    },
}

def draw(site):
    zone = site.zone
    if zone.width < 15 or zone.depth < 17:
        reject("error.shop.size")
    for slot in ["wall", "roof", "beam", "stone", "floor"]:
        if not site.items(slot):
            reject("error.material", translated(slot))
    plot = site.settle(zone.sized(width = 15, depth = 17, height = 1,
        anchor = "center", parity = "world_low"), at = "median", offset = 1)
    hall = volume(plot, 0, 0, 4, 15, 1, 13)
    key = palette(site)
    base = plot.at(y = -1)
    out = [clear("interior", plot.sized(height = 10)), part("base", base, site.items("stone"))]
    below = fill_below(base)
    if below != None:
        out.append(part("footing", below, site.items("stone")))
    out.append(part("floor", volume(hall, 1, -1, 1, 13, 1, 11), site.items("floor")))
    for turn in range(4):
        face = hall.rotate(turn)
        out.append(stamp("wall", wall_section(key), face.sized(height = 4, depth = 1), fit = "tile"))
        if turn != 0:
            for x in [2, face.width - 6]:
                out.append(place("window", window_bay(key), face, x, 0, -1))
    key["g"] = "minecraft:glass_pane[east=true,west=true]"
    out.append(place("facade", module(key, [
        ["WFFFFFWLWFFFFFW"],
        ["WgggggWUWgggggW"],
        ["WgggggWWWgggggW"],
        ["WWWWWWWWWWWWWWW"],
    ]), hall, 0, 0, 0, labels = ["entry"]))
    out.append(stamp("approach", module(key, [["N"]]), volume(hall, 6, -1, -5, 3), fit = "tile"))
    out.append(place("arcade", market_arcade(key), hall, 2, -1, -4))
    out.append(stamp("awning", arcade_roof(key), volume(hall, 2, 2, -5, 11, 4, 5), fit = "tile"))
    out.append(part("ceiling", hall.at(y = 4), site.items("floor")))
    out.append(place("partition", module(key, [
        ["WWWWWWLWWWWWW"], ["WWWWWWUWWWWWW"], ["WWWWWWWWWWWWW"], ["WWWWWWWWWWWWW"],
    ]), hall, 1, 0, 5))
    for turn in range(4):
        face = hall.rotate(turn)
        out.append(part("parapet", face.at(y = 5).sized(depth = 1), site.items("wall")))
        out.append(part("coping", face.at(y = 6).sized(depth = 1), site.items("roof")))
    for x in [2, 5, 9, 12]:
        out.append(fitting("stock", volume(hall, x, 0, 4), "minecraft:barrel"))
        for z in [2, 4]:
            out.append(fitting("lamp", volume(hall, x, 3, z), "minecraft:lantern[hanging=true]"))
    for x in [2, 3, 4, 10, 11, 12]:
        out.append(fitting("counter", volume(hall, x, 0, 2), "minecraft:spruce_planks"))
    out.append(fitting("display", volume(hall, 3, 1, 2), "minecraft:potted_fern"))
    out.append(fitting("display", volume(hall, 11, 1, 2), "minecraft:chest[facing=north]"))
    for x in [3, 11]:
        out.append(fitting("pot", volume(hall, x, 0, -2), "minecraft:decorated_pot"))
    style = {
        "bed": "minecraft:red_bed", "storage": "minecraft:barrel", "decoration": "minecraft:bookshelf",
        "table": "minecraft:spruce_fence", "tabletop": "minecraft:spruce_pressure_plate",
        "carpet": "minecraft:orange_carpet", "lamp": "minecraft:lantern",
    }
    out += furniture(volume(hall, 0, 0, 5, 15, 4, 8), style, int(site.choice("occupants")))
    return out

def on_built(b):
    register_all(b)
