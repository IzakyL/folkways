load("@folkways//building", "register_all")
load("folkways_vanilla:house_kit.star", "volume", "fitting", "strip", "door")
load("folkways_vanilla:materials.star", "LOGS", "MASONRY", "PLANKS", "ROOFING", "ROOF_FAMILIES", "offer")
load("folkways_vanilla:tropical/modules.star", "platform", "walls", "roof")

accepts = ["zone"]
knobs = [
    items("wall", ["minecraft:stripped_bamboo_block", "minecraft:bamboo_block", "minecraft:bamboo_planks", "minecraft:jungle_planks"],
        default = ["minecraft:bamboo_block"], icon = "minecraft:bamboo_block"),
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
        "title": "Tropical stilt workshop",
        "wall": "Bamboo walls", "roof": "Roof tiles", "beam": "Timber", "base": "Foundation", "floor": "Floor",
        "error.workshop.size": "Mark a zone at least 17 by 13 blocks",
        "error.material": "Choose material for %s",
    },
    "zh_cn": {
        "title": "干栏作坊",
        "wall": "竹墙", "roof": "瓦面", "beam": "梁柱", "base": "基座", "floor": "地板",
        "error.workshop.size": "请标记至少 17 × 13 格的区域",
        "error.material": "请为%s选择材料",
    },
    "zh_hk": {
        "title": "干欄作坊",
        "wall": "竹牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.workshop.size": "請標記至少 17 × 13 格的區域",
        "error.material": "請為%s選擇材料",
    },
    "zh_tw": {
        "title": "干欄作坊",
        "wall": "竹牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.workshop.size": "請標記至少 17 × 13 格的區域",
        "error.material": "請為%s選擇材料",
    },
}

def draw(site):
    zone = site.zone
    if zone.width < 17 or zone.depth < 13:
        reject("error.workshop.size")
    for name in ["wall", "roof", "beam", "base", "floor"]:
        if not site.items(name):
            reject("error.material", translated(name))
    room = site.settle(zone.sized(width = 15, depth = 9, height = 1,
        anchor = "center", parity = "world_low"), at = "max", offset = 4)
    out = platform(site, room, porch = 3, rise = 4)
    out += walls(site, room, 6)
    out += roof(site, room.rotate(1), 6, porch = 0, eaves = 1, veranda = False)
    # A separate lean-to roof shades the outdoor bench and loading veranda.
    tile = "minecraft:" + ROOF_FAMILIES[site.items("roof")[0]]
    for i in range(3):
        out.append(strip("work_canopy", volume(room, -1, 4 + i, -3 + i, width = 17),
            tile + "_stairs[facing=north]"))
    for x in [0, 5, 9, 14]:
        out.append(part("canopy_post", volume(room, x, 0, -3, height = 4),
            site.items("beam"), orient = "y"))
    out.append(part("canopy_beam", volume(room, 0, 3, -3, width = 15), site.items("beam"), orient = "x"))
    for x in [4, 10]:
        out.append(door(volume(room, x, 0, 0, height = 2), {"door": "minecraft:jungle_door"}))
        out.append(clear("entry", volume(room, x, 0, -1, height = 2)))
    for x, block in [(2, "crafting_table"), (4, "furnace[facing=south]"), (6, "anvil"), (8, "stonecutter"),
        (10, "loom[facing=south]"), (12, "barrel")]:
        out.append(fitting("workstation", volume(room, x, 0, 7), "minecraft:" + block))
    for x in [2, 12]:
        out.append(fitting("porch_bench", volume(room, x, 0, -1), "minecraft:crafting_table"))
        out.append(fitting("porch_stock", volume(room, x, 0, -2), "minecraft:barrel"))
        out.append(fitting("porch_lamp", volume(room, x, 2, -3), "minecraft:lantern[hanging=true]"))
    for z in [2, 5, 7]:
        for x in [2, 5, 8, 11, 13]:
            out.append(fitting("chain", volume(room, x, 4, z), "minecraft:chain[axis=y]"))
            out.append(fitting("lamp", volume(room, x, 3, z), "minecraft:lantern[hanging=true]"))
    return out

def on_built(b):
    register_all(b)
