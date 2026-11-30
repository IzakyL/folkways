load("@folkways//building", "register_all")
load("folkways_vanilla:house_kit.star", "volume", "fitting", "strip")
load("folkways_vanilla:materials.star", "LOGS", "MASONRY", "PLANKS", "ROOFING", "offer")
load("folkways_vanilla:tropical/modules.star", "platform", "roof")

accepts = ["zone"]
knobs = [
    items("wall", ["minecraft:stripped_bamboo_block", "minecraft:bamboo_block", "minecraft:bamboo_planks", "minecraft:jungle_planks"],
        default = ["minecraft:bamboo_planks"], icon = "minecraft:bamboo_planks"),
    items("roof", offer(["minecraft:mangrove_planks", "minecraft:bamboo_mosaic"], ROOFING),
        default = ["minecraft:mangrove_planks"], icon = "minecraft:mangrove_planks"),
    items("beam", offer(["minecraft:stripped_mangrove_log"], LOGS),
        default = ["minecraft:stripped_mangrove_log"], icon = "minecraft:stripped_mangrove_log"),
    items("base", offer(["minecraft:mossy_cobblestone"], MASONRY),
        default = ["minecraft:mossy_cobblestone"], icon = "minecraft:mossy_cobblestone"),
    items("floor", offer(["minecraft:jungle_planks"], PLANKS),
        default = ["minecraft:jungle_planks"], icon = "minecraft:jungle_planks"),
]
lang = {
    "en_us": {
        "title": "Tropical raised rice granary",
        "wall": "Bamboo walls", "roof": "Roof tiles", "beam": "Timber", "base": "Foundation", "floor": "Floor",
        "error.granary.size": "Mark a zone at least 13 by 13 blocks",
        "error.material": "Choose material for %s",
    },
    "zh_cn": {
        "title": "干栏粮仓",
        "wall": "竹墙", "roof": "瓦面", "beam": "梁柱", "base": "基座", "floor": "地板",
        "error.granary.size": "请标记至少 13 × 13 格的区域",
        "error.material": "请为%s选择材料",
    },
    "zh_hk": {
        "title": "干欄糧倉",
        "wall": "竹牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.granary.size": "請標記至少 13 × 13 格的區域",
        "error.material": "請為%s選擇材料",
    },
    "zh_tw": {
        "title": "干欄糧倉",
        "wall": "竹牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.granary.size": "請標記至少 13 × 13 格的區域",
        "error.material": "請為%s選擇材料",
    },
}

def draw(site):
    zone = site.zone
    if zone.width < 13 or zone.depth < 13:
        reject("error.granary.size")
    for name in ["wall", "roof", "beam", "base", "floor"]:
        if not site.items(name):
            reject("error.material", translated(name))
    room = site.settle(zone.sized(width = 11, depth = 11, height = 1,
        anchor = "center", parity = "world_low"), at = "max", offset = 6)
    out = platform(site, room, rise = 6)
    # Wide collars below the deck imitate the traditional rat guards on rice barns.
    for z in [-2, 10]:
        for x in [0, 5, 10]:
            for dx, dz in [(-1, 0), (1, 0), (0, -1), (0, 1)]:
                out.append(fitting("rat_guard", volume(room, x + dx, -3, z + dz),
                    "minecraft:jungle_slab[type=top]"))
    out.append(part("wall", hollow(room.sized(height = 6)), site.items("wall")))
    for turn in range(4):
        face = room.rotate(turn)
        for x in [0, 10]:
            out.append(part("corner_post", volume(face, x, 0, 0, height = 6),
                site.items("beam"), orient = "y"))
        out.append(part("waist_beam", volume(face, 0, 2, 0, width = 11), site.items("beam"), orient = "x"))
        for x in [2, 5, 8]:
            out.append(strip("high_vent", volume(face, x, 3, 0, height = 2),
                "minecraft:glass_pane[east=true,west=true]"))
            out.append(strip("vent_lattice", volume(face, x, 3, -1, height = 2),
                "minecraft:bamboo_trapdoor[facing=north,open=true]"))
    for x, hinge in [(5, "left"), (6, "right")]:
        for y, half in [(0, "lower"), (1, "upper")]:
            out.append(fitting("loading_door", volume(room, x, y, 0),
                "minecraft:jungle_door[facing=north,half=" + half + ",hinge=" + hinge + "]"))
    out += roof(site, room, 6)
    # Raised bins and chest rows keep a clear central passage from the loading doors.
    for z in [1, 3, 5, 7, 9]:
        for x in [1, 3, 7, 9]:
            block = "barrel" if x in [1, 9] else ("chest[facing=east]" if x == 3 else "chest[facing=west]")
            out.append(fitting("stock", volume(room, x, 0, z), "minecraft:" + block))
    for z in [2, 5, 8]:
        for x in [2, 5, 8]:
            out.append(fitting("chain", volume(room, x, 4, z), "minecraft:chain[axis=y]"))
            out.append(fitting("lamp", volume(room, x, 3, z), "minecraft:lantern[hanging=true]"))
    for x in [1, 9]:
        out.append(fitting("grain_sample", volume(room, x, 0, -1), "minecraft:hay_block"))
    return out

def on_built(b):
    register_all(b)
