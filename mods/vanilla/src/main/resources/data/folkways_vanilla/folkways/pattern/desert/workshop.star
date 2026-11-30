load("@folkways//building", "register_all")
load("folkways_vanilla:house_kit.star", "volume", "fitting")
load("folkways_vanilla:materials.star", "LOGS", "MASONRY", "PLANKS", "ROOFING", "offer")
load("folkways_vanilla:desert/modules.star", "shell", "terrace", "lights")

accepts = ["zone"]
knobs = [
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
        "title": "Adobe artisan workshop",
        "wall": "Adobe walls", "roof": "Terrace", "beam": "Timber", "base": "Foundation", "floor": "Floor",
        "error.workshop.size": "Mark a zone at least 17 by 13 blocks",
        "error.material": "Choose material for %s",
    },
    "zh_cn": {
        "title": "土坯作坊",
        "wall": "土坯墙", "roof": "平顶", "beam": "梁柱", "base": "基座", "floor": "地板",
        "error.workshop.size": "请标记至少 17 × 13 格的区域",
        "error.material": "请为%s选择材料",
    },
    "zh_hk": {
        "title": "土坯作坊",
        "wall": "土坯牆", "roof": "平頂", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.workshop.size": "請標記至少 17 × 13 格的區域",
        "error.material": "請為%s選擇材料",
    },
    "zh_tw": {
        "title": "土坯作坊",
        "wall": "土坯牆", "roof": "平頂", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.workshop.size": "請標記至少 17 × 13 格的區域",
        "error.material": "請為%s選擇材料",
    },
}


def draw(site):
    zone = site.zone
    if zone.width < 17 or zone.depth < 13:
        reject("error.workshop.size")
    for key in ["wall", "roof", "beam", "base", "floor"]:
        if not site.items(key):
            reject("error.material", translated(key))
    room = site.settle(zone.sized(width = 17, depth = 13, height = 1,
        anchor = "center", parity = "world_low"), at = "median", offset = 1)
    out = shell(site, room, 5, entry = False)
    out += terrace(site, room, 5)
    out += lights(room, 5)
    porch = volume(room, 0, -1, -3, width = 17, depth = 3)
    out.append(part("porch", porch, site.items("base")))
    below = fill_below(porch)
    if below != None:
        out.append(part("footing", below, site.items("base")))
    out.append(part("arcade_roof", volume(room, 0, 4, -3, width = 17, depth = 3), site.items("roof")))
    for x in [0, 5, 11, 16]:
        out.append(part("pier", volume(room, x, 0, -3, height = 4), site.items("wall")))
        out.append(fitting("capital", volume(room, x, 3, -2), "minecraft:cut_sandstone"))
    for x in [2, 7, 13]:
        out.append(clear("door_approach", volume(room, x, 0, -1, width = 2, height = 2)))
        for dx in [0, 1]:
            hinge = "left" if dx == 0 else "right"
            for y, half in [(0, "lower"), (1, "upper")]:
                out.append(fitting("door", volume(room, x + dx, y, 0),
                    "minecraft:acacia_door[facing=north,half=" + half + ",hinge=" + hinge + "]"))
        out.append(part("lintel", volume(room, x - 1, 2, 0, width = 4), site.items("base")))
    for x, block in [(2, "crafting_table"), (4, "furnace[facing=south]"), (6, "anvil"),
        (8, "stonecutter"), (10, "smithing_table"), (12, "barrel"), (14, "blast_furnace[facing=south]")]:
        out.append(fitting("workstation", volume(room, x, 0, 10), "minecraft:" + block))
    for x in [4, 12]:
        out.append(part("chimney", volume(room, x, 6, 10, height = 3), ["minecraft:terracotta"]))
        out.append(fitting("chimney_cap", volume(room, x, 9, 10), "minecraft:sandstone_wall"))
    out.append(fitting("water_jar", volume(room, 1, 0, 2), "minecraft:water_cauldron[level=3]"))
    return out

def on_built(b):
    register_all(b)
