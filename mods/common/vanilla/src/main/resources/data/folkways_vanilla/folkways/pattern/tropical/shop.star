load("@folkways//building", "register_all")
load("folkways_vanilla:house_kit.star", "volume", "bed", "fitting", "strip", "door")
load("folkways_vanilla:materials.star", "LOGS", "MASONRY", "PLANKS", "ROOFING", "offer")
load("folkways_vanilla:tropical/modules.star", "platform", "walls", "roof", "home_style")

accepts = ["zone"]
footprint = footprint(width = (19, 48), depth = (29, 48), front = "street")
knobs = [
    choice("occupants", [option("1"), option("2")], default = "2", icon = "minecraft:red_bed"),
    items("wall", ["minecraft:stripped_bamboo_block", "minecraft:bamboo_block", "minecraft:bamboo_planks", "minecraft:jungle_planks"],
        default = ["minecraft:stripped_bamboo_block"], icon = "minecraft:stripped_bamboo_block"),
    items("roof", offer(["minecraft:jungle_planks", "minecraft:bamboo_mosaic"], ROOFING),
        default = ["minecraft:jungle_planks"], icon = "minecraft:jungle_planks"),
    items("beam", offer(["minecraft:stripped_mangrove_log"], LOGS),
        default = ["minecraft:stripped_mangrove_log"], icon = "minecraft:stripped_mangrove_log"),
    items("base", offer(["minecraft:mossy_cobblestone"], MASONRY),
        default = ["minecraft:mossy_cobblestone"], icon = "minecraft:mossy_cobblestone"),
    items("floor", offer(["minecraft:bamboo_planks"], PLANKS),
        default = ["minecraft:bamboo_planks"], icon = "minecraft:bamboo_planks"),
]
lang = {
    "en_us": {
        "title": "Tropical stilt shop-house",
        "occupants": "Residents", "occupants.1": "One", "occupants.2": "Two",
        "wall": "Bamboo walls", "roof": "Roof tiles", "beam": "Timber", "base": "Foundation", "floor": "Floor",
        "error.shop.size": "Mark a zone at least 15 by 13 blocks",
        "error.material": "Choose material for %s",
    },
    "zh_cn": {
        "title": "干栏商铺",
        "occupants": "住户数", "occupants.1": "一人", "occupants.2": "两人",
        "wall": "竹墙", "roof": "瓦面", "beam": "梁柱", "base": "基座", "floor": "地板",
        "error.shop.size": "请标记至少 15 × 13 格的区域",
        "error.material": "请为%s选择材料",
    },
    "zh_hk": {
        "title": "干欄商舖",
        "occupants": "住戶數", "occupants.1": "一人", "occupants.2": "兩人",
        "wall": "竹牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.shop.size": "請標記至少 15 × 13 格的區域",
        "error.material": "請為%s選擇材料",
    },
    "zh_tw": {
        "title": "干欄商舖",
        "occupants": "住戶數", "occupants.1": "一人", "occupants.2": "兩人",
        "wall": "竹牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.shop.size": "請標記至少 15 × 13 格的區域",
        "error.material": "請為%s選擇材料",
    },
}

def draw(site):
    zone = site.zone
    if zone.width < 15 or zone.depth < 13:
        reject("error.shop.size")
    for name in ["wall", "roof", "beam", "base", "floor"]:
        if not site.items(name):
            reject("error.material", translated(name))
    room = site.settle(zone.sized(width = 13, depth = 11, height = 1,
        anchor = "center", parity = "world_low"), at = "max", offset = 4)
    out = platform(site, room, porch = 3, rise = 4)
    out += walls(site, room, 5)
    out += roof(site, room, 5, porch = 3)
    # The covered veranda is the customer side of a wide service counter.
    out.append(clear("service_window", volume(room, 8, 1, -1, width = 4, height = 2, depth = 2)))
    out.append(part("counter", volume(room, 8, 0, 0, width = 4), ["minecraft:mangrove_planks"]))
    out.append(strip("counter_front", volume(room, 8, 0, -1, width = 4),
        "minecraft:bamboo_trapdoor[facing=north,open=true]"))
    for x in [8, 9, 10, 11]:
        out.append(part("awning", volume(room, x, 3, -2, depth = 2),
            ["minecraft:yellow_wool" if x % 2 == 0 else "minecraft:green_wool"]))
    out.append(fitting("display", volume(room, 8, 1, 0), "minecraft:potted_fern"))
    out.append(fitting("display", volume(room, 11, 1, 0), "minecraft:potted_bamboo"))
    out.append(fitting("scale", volume(room, 10, 1, 0), "minecraft:heavy_weighted_pressure_plate"))
    for z in [2, 4]:
        out.append(fitting("stock", volume(room, 11, 0, z), "minecraft:barrel"))
        out.append(fitting("stock", volume(room, 1, 0, z), "minecraft:chest[facing=east]"))
    out.append(fitting("worktop", volume(room, 2, 0, 2), "minecraft:crafting_table"))
    out.append(part("partition", volume(room, 1, 0, 5, width = 11, height = 4), site.items("wall")))
    out.append(door(volume(room, 6, 0, 5, height = 2), {"door": "minecraft:jungle_door"}))
    for i in range(int(site.choice("occupants"))):
        out.append(bed(volume(room, 4 + i * 3, 0, 8), home_style()))
    out.append(fitting("storage", volume(room, 1, 0, 9), "minecraft:barrel"))
    out.append(fitting("books", volume(room, 11, 0, 9), "minecraft:bookshelf"))
    out.append(part("mat", volume(room, 5, 0, 7, width = 3, depth = 1), ["minecraft:lime_carpet"]))
    for z in [2, 4, 7, 9]:
        for x in [2, 5, 8, 11]:
            out.append(fitting("lamp", volume(room, x, 3, z), "minecraft:lantern[hanging=true]"))
    return out

def on_built(b):
    register_all(b)
