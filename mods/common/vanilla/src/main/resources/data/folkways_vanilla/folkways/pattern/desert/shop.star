load("@folkways//building", "register_all")
load("folkways_vanilla:house_kit.star", "volume", "furniture", "fitting", "door")
load("folkways_vanilla:materials.star", "LOGS", "MASONRY", "PLANKS", "ROOFING", "offer")
load("folkways_vanilla:desert/modules.star", "shell", "terrace", "awning", "FURNITURE")

accepts = ["zone"]
footprint = footprint(width = (19, 48), depth = (19, 48), front = "street")
knobs = [
    choice("occupants", [option("1"), option("2")], default = "2", icon = "minecraft:red_bed"),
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
        "title": "Adobe bazaar shop",
        "occupants": "Residents", "occupants.1": "One", "occupants.2": "Two",
        "wall": "Adobe walls", "roof": "Terrace", "beam": "Timber", "base": "Foundation", "floor": "Floor",
        "error.shop.size": "Mark a zone at least 15 by 13 blocks",
        "error.material": "Choose material for %s",
    },
    "zh_cn": {
        "title": "土坯商铺",
        "occupants": "住户数", "occupants.1": "一人", "occupants.2": "两人",
        "wall": "土坯墙", "roof": "平顶", "beam": "梁柱", "base": "基座", "floor": "地板",
        "error.shop.size": "请标记至少 15 × 13 格的区域",
        "error.material": "请为%s选择材料",
    },
    "zh_hk": {
        "title": "土坯商舖",
        "occupants": "住戶數", "occupants.1": "一人", "occupants.2": "兩人",
        "wall": "土坯牆", "roof": "平頂", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.shop.size": "請標記至少 15 × 13 格的區域",
        "error.material": "請為%s選擇材料",
    },
    "zh_tw": {
        "title": "土坯商舖",
        "occupants": "住戶數", "occupants.1": "一人", "occupants.2": "兩人",
        "wall": "土坯牆", "roof": "平頂", "beam": "樑柱", "base": "基座", "floor": "地板",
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
    out = shell(site, room, 5)
    out += terrace(site, room, 5)
    out += awning(site, room, 1, 13, depth = 4)
    out.append(part("partition", volume(room, 1, 0, 5, width = 13, height = 5), site.items("wall")))
    out.append(door(volume(room, 7, 0, 5, height = 2), {"door": "minecraft:acacia_door"}))
    out += furniture(volume(room, 0, 0, 5, width = 15, height = 5, depth = 8),
        FURNITURE, int(site.choice("occupants")))
    for x in [2, 4, 10, 12]:
        out.append(fitting("stock", volume(room, x, 0, 4), "minecraft:barrel"))
        out.append(fitting("shelf", volume(room, x, 1, 4), "minecraft:bookshelf"))
        out.append(fitting("lamp", volume(room, x, 4, 2), "minecraft:lantern[hanging=true]"))
    for x in [3, 4, 5, 9, 10, 11]:
        out.append(fitting("counter", volume(room, x, 0, 2), "minecraft:cut_sandstone"))
    out.append(fitting("work", volume(room, 2, 0, 2), "minecraft:crafting_table"))
    out.append(fitting("display", volume(room, 4, 1, 2), "minecraft:flower_pot"))
    out.append(fitting("display", volume(room, 10, 1, 2), "minecraft:chest[facing=north]"))
    out.append(fitting("sign", volume(room, 7, 4, -1), "minecraft:yellow_wall_banner[facing=north]"))
    return out

def on_built(b):
    register_all(b)
