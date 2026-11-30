load("@folkways//building", "register_all")
load("folkways_vanilla:house_kit.star", "volume", "furniture", "fitting", "strip", "ladder")
load("folkways_vanilla:materials.star", "LOGS", "MASONRY", "PLANKS", "ROOFING", "offer")
load("folkways_vanilla:tropical/modules.star", "platform", "walls", "roof", "home_style")

accepts = ["zone"]
footprint = footprint(width = (19, 48), depth = (29, 48), front = "street")
knobs = [
    choice("occupants", [option("2"), option("4")], default = "2", icon = "minecraft:red_bed"),
    items("wall", ["minecraft:stripped_bamboo_block", "minecraft:bamboo_block", "minecraft:bamboo_planks", "minecraft:jungle_planks"],
        default = ["minecraft:stripped_bamboo_block"], icon = "minecraft:stripped_bamboo_block"),
    items("roof", offer(["minecraft:bamboo_mosaic"], ROOFING),
        default = ["minecraft:bamboo_mosaic"], icon = "minecraft:bamboo_mosaic"),
    items("beam", offer(["minecraft:stripped_mangrove_log"], LOGS),
        default = ["minecraft:stripped_mangrove_log"], icon = "minecraft:stripped_mangrove_log"),
    items("base", offer(["minecraft:mossy_cobblestone"], MASONRY),
        default = ["minecraft:mossy_cobblestone"], icon = "minecraft:mossy_cobblestone"),
    items("floor", offer(["minecraft:jungle_planks"], PLANKS),
        default = ["minecraft:jungle_planks"], icon = "minecraft:jungle_planks"),
]
lang = {
    "en_us": {
        "title": "Tropical two-storey stilt house",
        "occupants": "Residents", "occupants.1": "One", "occupants.2": "Two", "occupants.4": "Four",
        "wall": "Bamboo walls", "roof": "Roof tiles", "beam": "Timber", "base": "Foundation", "floor": "Floor",
        "error.house.size": "Mark a zone at least 15 by 13 blocks",
        "error.material": "Choose material for %s",
    },
    "zh_cn": {
        "title": "干栏两层民居",
        "occupants": "住户数", "occupants.1": "一人", "occupants.2": "两人", "occupants.4": "四人",
        "wall": "竹墙", "roof": "瓦面", "beam": "梁柱", "base": "基座", "floor": "地板",
        "error.house.size": "请标记至少 15 × 13 格的区域",
        "error.material": "请为%s选择材料",
    },
    "zh_hk": {
        "title": "干欄兩層民居",
        "occupants": "住戶數", "occupants.1": "一人", "occupants.2": "兩人", "occupants.4": "四人",
        "wall": "竹牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.house.size": "請標記至少 15 × 13 格的區域",
        "error.material": "請為%s選擇材料",
    },
    "zh_tw": {
        "title": "干欄兩層民居",
        "occupants": "住戶數", "occupants.1": "一人", "occupants.2": "兩人", "occupants.4": "四人",
        "wall": "竹牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.house.size": "請標記至少 15 × 13 格的區域",
        "error.material": "請為%s選擇材料",
    },
}

def draw(site):
    zone = site.zone
    if zone.width < 15 or zone.depth < 13:
        reject("error.house.size")
    for name in ["wall", "roof", "beam", "base", "floor"]:
        if not site.items(name):
            reject("error.material", translated(name))
    room = site.settle(zone.sized(width = 13, depth = 11, height = 1,
        anchor = "center", parity = "world_low"), at = "max", offset = 5)
    upper = room.at(y = 5)
    out = platform(site, room, porch = 3, rise = 5)
    out += walls(site, room, 5)
    out += walls(site, upper, 5)
    deck = volume(room, -1, 4, -3, width = 15, depth = 15)
    out.append(part("upper_deck", subtract(deck, volume(room, 1, 4, 1)), site.items("floor")))
    out.append(part("ladder_support", volume(room, 0, 4, 1), site.items("beam")))
    out.append(ladder(room, 6))
    # Keep the bedroom separate from the ladder landing.
    out.append(part("partition", volume(upper, 2, 0, 1, height = 4, depth = 3), site.items("wall")))
    out.append(part("partition", volume(upper, 1, 0, 3, height = 4), site.items("wall")))
    out.append(fitting("door", volume(upper, 2, 0, 2), "minecraft:jungle_door[facing=east,half=lower]"))
    out.append(fitting("door", volume(upper, 2, 1, 2), "minecraft:jungle_door[facing=east,half=upper]"))
    for x in [0, 12]:
        out.append(part("balcony_support", volume(room, x, 0, -3, height = 4), site.items("beam"), orient = "y"))
        out.append(strip("balcony_side", volume(upper, x, 0, -3, depth = 3), "minecraft:mangrove_fence"))
    out.append(strip("balcony_rail", volume(upper, 1, 0, -3, width = 11), "minecraft:mangrove_fence"))
    out += roof(site, upper, 5, porch = 3)
    out += furniture(upper.sized(height = 4), home_style(), int(site.choice("occupants")))
    for z in [2, 5, 8]:
        for x in [2, 5, 8, 11]:
            out.append(fitting("hall_lamp", volume(room, x, 3, z), "minecraft:lantern[hanging=true]"))
    for x in [4, 8]:
        out.append(fitting("seat", volume(room, x, 0, 5), "minecraft:jungle_stairs[facing=north]"))
    out.append(fitting("table", volume(room, 6, 0, 6), "minecraft:bamboo_fence"))
    out.append(fitting("tabletop", volume(room, 6, 1, 6), "minecraft:bamboo_pressure_plate"))
    out.append(part("mat", volume(room, 5, 0, 7, width = 3, depth = 2), ["minecraft:yellow_carpet"]))
    out.append(fitting("storage", volume(room, 2, 0, 9), "minecraft:barrel"))
    return out

def on_built(b):
    register_all(b)
