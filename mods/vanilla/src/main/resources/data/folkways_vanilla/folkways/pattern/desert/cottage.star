load("@folkways//building", "register_all")
load("folkways_vanilla:house_kit.star", "volume", "furniture", "fitting")
load("folkways_vanilla:materials.star", "LOGS", "MASONRY", "PLANKS", "ROOFING", "offer")
load("folkways_vanilla:desert/modules.star", "shell", "terrace", "awning", "FURNITURE")

accepts = ["zone"]
footprint = footprint(width = (17, 48), depth = (19, 48), front = "street")
knobs = [
    choice("occupants", [option("1"), option("2"), option("4")], default = "2", icon = "minecraft:red_bed"),
    items("wall", ["minecraft:mud_bricks", "minecraft:packed_mud", "minecraft:terracotta"],
        default = ["minecraft:mud_bricks"], icon = "minecraft:mud_bricks"),
    items("roof", offer(["minecraft:smooth_sandstone"], ROOFING),
        default = ["minecraft:smooth_sandstone"], icon = "minecraft:smooth_sandstone"),
    items("beam", offer(["minecraft:stripped_acacia_log"], LOGS),
        default = ["minecraft:stripped_acacia_log"], icon = "minecraft:stripped_acacia_log"),
    items("base", offer(["minecraft:sandstone"], MASONRY),
        default = ["minecraft:sandstone"], icon = "minecraft:sandstone"),
    items("floor", offer(["minecraft:acacia_planks"], PLANKS),
        default = ["minecraft:acacia_planks"], icon = "minecraft:acacia_planks"),
]
lang = {
    "en_us": {
        "title": "Adobe cottage",
        "occupants": "Residents", "occupants.1": "One", "occupants.2": "Two", "occupants.4": "Four",
        "wall": "Adobe walls", "roof": "Terrace", "beam": "Timber", "base": "Foundation", "floor": "Floor",
        "error.cottage.size": "Mark a zone at least 13 by 13 blocks",
        "error.material": "Choose material for %s",
    },
    "zh_cn": {
        "title": "土坯民居",
        "occupants": "住户数", "occupants.1": "一人", "occupants.2": "两人", "occupants.4": "四人",
        "wall": "土坯墙", "roof": "平顶", "beam": "梁柱", "base": "基座", "floor": "地板",
        "error.cottage.size": "请标记至少 13 × 13 格的区域",
        "error.material": "请为%s选择材料",
    },
    "zh_hk": {
        "title": "土坯民居",
        "occupants": "住戶數", "occupants.1": "一人", "occupants.2": "兩人", "occupants.4": "四人",
        "wall": "土坯牆", "roof": "平頂", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.cottage.size": "請標記至少 13 × 13 格的區域",
        "error.material": "請為%s選擇材料",
    },
    "zh_tw": {
        "title": "土坯民居",
        "occupants": "住戶數", "occupants.1": "一人", "occupants.2": "兩人", "occupants.4": "四人",
        "wall": "土坯牆", "roof": "平頂", "beam": "樑柱", "base": "基座", "floor": "地板",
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
    out = shell(site, room, 5)
    out += terrace(site, room, 5)
    out += awning(site, room, 4, 5)
    out += furniture(room.sized(height = 5), FURNITURE, int(site.choice("occupants")))
    out.append(fitting("water_jar", volume(room, 1, 0, 2), "minecraft:water_cauldron[level=3]"))
    return out

def on_built(b):
    register_all(b)
