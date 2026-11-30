load("@folkways//building", "register_all")
load("folkways_vanilla:house_kit.star", "volume", "fitting")
load("folkways_vanilla:materials.star", "LOGS", "MASONRY", "PLANKS", "ROOFING", "offer")
load("folkways_vanilla:desert/modules.star", "foundation", "shell", "terrace", "lights")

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
        "title": "Adobe raised granary",
        "wall": "Adobe walls", "roof": "Terrace", "beam": "Timber", "base": "Foundation", "floor": "Floor",
        "error.granary.size": "Mark a zone at least 13 by 13 blocks",
        "error.material": "Choose material for %s",
    },
    "zh_cn": {
        "title": "土坯粮仓",
        "wall": "土坯墙", "roof": "平顶", "beam": "梁柱", "base": "基座", "floor": "地板",
        "error.granary.size": "请标记至少 13 × 13 格的区域",
        "error.material": "请为%s选择材料",
    },
    "zh_hk": {
        "title": "土坯糧倉",
        "wall": "土坯牆", "roof": "平頂", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.granary.size": "請標記至少 13 × 13 格的區域",
        "error.material": "請為%s選擇材料",
    },
    "zh_tw": {
        "title": "土坯糧倉",
        "wall": "土坯牆", "roof": "平頂", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.granary.size": "請標記至少 13 × 13 格的區域",
        "error.material": "請為%s選擇材料",
    },
}


def draw(site):
    zone = site.zone
    if zone.width < 13 or zone.depth < 13:
        reject("error.granary.size")
    for key in ["wall", "roof", "beam", "base", "floor"]:
        if not site.items(key):
            reject("error.material", translated(key))
    room = site.settle(zone.sized(width = 13, depth = 13, height = 1,
        anchor = "center", parity = "world_low"), at = "median", offset = 2)
    out = shell(site, room, 6, entry = False)
    out += foundation(site, room, raised = 2)
    out.append(part("floor", volume(room, 1, -1, 1, width = 11, depth = 11), site.items("floor")))
    out += terrace(site, room, 6)
    out += lights(room, 6)
    for turn in range(4):
        face = room.rotate(turn)
        for x in [2, 6, 10]:
            out.append(part("sealed_window", volume(face, x, 2, 0), site.items("wall")))
            out.append(clear("old_sill", volume(face, x, 1, -1)))
            out.append(fitting("vent", volume(face, x, 4, 0), "minecraft:glass_pane[east=true,west=true]"))
        for x in [0, face.width - 1]:
            out.append(part("buttress", volume(face, x, -2, -1, height = 6), site.items("base")))
            below = fill_below(volume(face, x, -2, -1))
            if below != None:
                out.append(part("footing", below, site.items("base")))
            out.append(fitting("buttress_cap", volume(face, x, 4, -1), "minecraft:sandstone_slab"))
    for x in [5, 6]:
        hinge = "left" if x == 5 else "right"
        for y, half in [(0, "lower"), (1, "upper")]:
            out.append(fitting("door", volume(room, x, y, 0),
                "minecraft:acacia_door[facing=north,half=" + half + ",hinge=" + hinge + "]"))
    landing = volume(room, 4, -1, -1, width = 4)
    out.append(part("landing", landing, site.items("base")))
    below = fill_below(landing)
    if below != None:
        out.append(part("footing", below, site.items("base")))
    steps = volume(room, 4, -2, -2, width = 4)
    below = fill_below(steps)
    if below != None:
        out.append(part("footing", below, site.items("base")))
    for x in range(4, 8):
        out.append(fitting("step", volume(room, x, -2, -2), "minecraft:sandstone_stairs[facing=north]"))
    for z in [2, 4, 6, 8, 10]:
        for x in [2, 4, 8, 10]:
            block = "barrel" if x in [2, 10] else ("chest[facing=east]" if x == 4 else "chest[facing=west]")
            out.append(fitting("stock", volume(room, x, 0, z), "minecraft:" + block))
    return out

def on_built(b):
    register_all(b)
