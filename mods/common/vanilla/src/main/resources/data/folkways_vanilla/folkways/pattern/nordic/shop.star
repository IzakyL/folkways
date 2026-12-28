load("@folkways//building", "register_all", "label_box")
load("folkways_vanilla:house_kit.star", "volume", "furniture", "fitting")
load("folkways_vanilla:materials.star", "LOGS", "MASONRY", "PLANKS", "ROOFING", "offer")
load("folkways_vanilla:nordic/modules.star", "palette", "place", "module", "finial")

accepts = ["zone"]
footprint = footprint(width = (19, 48), depth = (23, 48), front = "street")
knobs = [
    choice("occupants", [option("1"), option("2")], default = "2", icon = "minecraft:red_bed"),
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
        "title": "Nordic trading house",
        "occupants": "Residents", "occupants.1": "One", "occupants.2": "Two",
        "wall": "Log walls", "roof": "Roof tiles", "beam": "Timber", "base": "Foundation", "floor": "Floor",
        "error.shop.size": "Mark a zone at least 15 by 17 blocks",
        "error.material": "Choose material for %s",
    },
    "zh_cn": {
        "title": "北地商铺",
        "occupants": "住户数", "occupants.1": "一人", "occupants.2": "两人",
        "wall": "原木墙", "roof": "瓦面", "beam": "梁柱", "base": "基座", "floor": "地板",
        "error.shop.size": "请标记至少 15 × 17 格的区域",
        "error.material": "请为%s选择材料",
    },
    "zh_hk": {
        "title": "北地商舖",
        "occupants": "住戶數", "occupants.1": "一人", "occupants.2": "兩人",
        "wall": "原木牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.shop.size": "請標記至少 15 × 17 格的區域",
        "error.material": "請為%s選擇材料",
    },
    "zh_tw": {
        "title": "北地商舖",
        "occupants": "住戶數", "occupants.1": "一人", "occupants.2": "兩人",
        "wall": "原木牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.shop.size": "請標記至少 15 × 17 格的區域",
        "error.material": "請為%s選擇材料",
    },
}

def draw(site):
    zone = site.zone
    if zone.width < 15 or zone.depth < 17:
        reject("error.shop.size")
    for slot in ["wall", "roof", "beam", "base", "floor"]:
        if not site.items(slot):
            reject("error.material", translated(slot))
    plot = site.settle(zone.sized(width = 15, depth = 17, height = 1,
        anchor = "center", parity = "world_low"), at = "median", offset = 1)
    hall = volume(plot, 0, 0, 4, 15, 1, 13)
    key = palette(site)
    base = plot.at(y = -1)
    out = [clear("interior", plot.sized(height = 16)), part("base", base, site.items("base"))]
    below = fill_below(base)
    if below != None:
        out.append(part("footing", below, site.items("base")))
    out.append(part("floor", volume(hall, 1, -1, 1, 13, 1, 11), site.items("floor")))
    out.append(place("front", module(key, [
        ["PWWWWWPLPWWWWWP"],
        ["PGGGGGPUPGGGGGP"],
        ["PGGGGGPWPGGGGGP"],
        ["PXXXXXXXXXXXXXP"],
    ]), hall, 0, 0, 0, labels = ["entry"]))
    out.append(place("rear", module(key, [
        ["PWWWWWWPWWWWWWP"],
        ["PWGGGWWPWWGGGWP"],
        ["PWWWWWWPWWWWWWP"],
        ["PXXXXXXXXXXXXXP"],
    ]), hall, 0, 0, 12))
    for turn in [1, 3]:
        face = hall.rotate(turn)
        out.append(place("side", module(key, [
            ["PWWWWWPWWWWWP"],
            ["PWGGGWPWGGGWP"],
            ["PWWWWWPWWWWWP"],
            ["PXXXXXXXXXXXP"],
        ]), face, 0, 0, 0))
    out.append(part("ceiling", hall.at(y = 4), site.items("floor")))
    for turn in [0, 2]:
        out.append(place("gable", module(key, [
            ["PPPPPPPPPPPPPPP"],
            [".PPPPPPPPPPPPP."],
            ["..PPPPPPPPPPP.."],
            ["...PPPPPPPPP..."],
            ["....PPPPPPP...."],
            [".....PPPPP....."],
            ["......PPP......"],
            [".......P......."],
        ]), hall.rotate(turn), 0, 4, 0))
    roof = module(key, [
        ["<FFFFFFFFFFFFFFF>"],
        [".<.............>."],
        ["..<...........>.."],
        ["...<.........>..."],
        ["....<.......>...."],
        [".....<.....>....."],
        ["......<...>......"],
        [".......<.>......."],
        ["........R........"],
    ])
    out.append(stamp("roof", roof, volume(hall, -1, 4, -1, 17, 9, 15), fit = "tile", labels = ["roof"]))
    for turn in [0, 2]:
        out.append(place("finial", finial(key), hall.rotate(turn), 4, 12, -1))
    # The sheltered market deck spans the shopfront.
    out.append(part("deck", volume(hall, 0, -1, -3, 15, 1, 3), site.items("floor")))
    for x in [0, 5, 9, 14]:
        out.append(place("market_post", module(key, [["P"], ["P"], ["P"]]), hall, x, 0, -3))
    out.append(place("market_beam", module(key, [["XXXXXXXXXXXXXXX"]]), hall, 0, 3, -3))
    for z in [-3, -2, -1]:
        out.append(part("awning", volume(hall, 0, 4 if z == -1 else 3, z, width = 15), site.items("roof")))
    for x in [2, 12]:
        out.append(fitting("market_lamp", volume(hall, x, 2, -3), "minecraft:lantern[hanging=true]"))
    out.append(fitting("sign", volume(hall, 7, 3, -4), "minecraft:red_wall_banner[facing=north]"))
    out.append(place("partition", module(key, [
        ["WWWWWWLWWWWWW"], ["WWWWWWUWWWWWW"], ["WWWWWWWWWWWWW"], ["WWWWWWWWWWWWW"],
    ]), hall, 1, 0, 5))
    for x in [2, 5, 9, 12]:
        out.append(fitting("stock", volume(hall, x, 0, 4), "minecraft:barrel"))
        out.append(fitting("shelf", volume(hall, x, 1, 4), "minecraft:bookshelf"))
        for z in [2, 4]:
            out.append(fitting("lamp", volume(hall, x, 3, z), "minecraft:lantern[hanging=true]"))
    for x in [2, 3, 4, 10, 11, 12]:
        out.append(fitting("counter", volume(hall, x, 0, 2), "minecraft:spruce_planks"))
    out.append(fitting("display", volume(hall, 3, 1, 2), "minecraft:potted_fern"))
    out.append(fitting("display", volume(hall, 11, 1, 2), "minecraft:chest[facing=north]"))
    style = {
        "bed": "minecraft:red_bed", "storage": "minecraft:barrel", "decoration": "minecraft:bookshelf",
        "table": "minecraft:spruce_fence", "tabletop": "minecraft:spruce_pressure_plate",
        "carpet": "minecraft:red_carpet", "lamp": "minecraft:lantern",
    }
    out += furniture(volume(hall, 0, 0, 5, 15, 4, 8), style, int(site.choice("occupants")))
    return out

def on_built(b):
    register_all(b)
