load("@folkways//building", "register_all")
load("folkways_vanilla:house_kit.star", "furniture")
load("folkways_vanilla:materials.star", "LOGS", "MASONRY", "PLANKS", "ROOFING", "offer")
load("folkways_vanilla:tropical/modules.star", "platform", "walls", "roof", "home_style")

accepts = ["zone"]
footprint = footprint(width = (17, 48), depth = (29, 48), front = "street")
knobs = [
    choice("occupants", [option("1"), option("2"), option("4")], default = "2", icon = "minecraft:red_bed"),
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
        "title": "Tropical stilt cottage",
        "occupants": "Residents", "occupants.1": "One", "occupants.2": "Two", "occupants.4": "Four",
        "wall": "Bamboo walls", "roof": "Roof tiles", "beam": "Timber", "base": "Foundation", "floor": "Floor",
        "error.cottage.size": "Mark a zone at least 13 by 13 blocks",
        "error.material": "Choose material for %s",
    },
    "zh_cn": {
        "title": "干栏民居",
        "occupants": "住户数", "occupants.1": "一人", "occupants.2": "两人", "occupants.4": "四人",
        "wall": "竹墙", "roof": "瓦面", "beam": "梁柱", "base": "基座", "floor": "地板",
        "error.cottage.size": "请标记至少 13 × 13 格的区域",
        "error.material": "请为%s选择材料",
    },
    "zh_hk": {
        "title": "干欄民居",
        "occupants": "住戶數", "occupants.1": "一人", "occupants.2": "兩人", "occupants.4": "四人",
        "wall": "竹牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.cottage.size": "請標記至少 13 × 13 格的區域",
        "error.material": "請為%s選擇材料",
    },
    "zh_tw": {
        "title": "干欄民居",
        "occupants": "住戶數", "occupants.1": "一人", "occupants.2": "兩人", "occupants.4": "四人",
        "wall": "竹牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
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
    room = site.settle(zone.sized(width = 11, depth = 9, height = 1,
        anchor = "center", parity = "world_low"), at = "max", offset = 5)
    out = platform(site, room, rise = 5)
    out += walls(site, room, 5)
    out += roof(site, room, 5)
    out += furniture(room.sized(height = 4), home_style(), int(site.choice("occupants")))
    return out

def on_built(b):
    register_all(b)
