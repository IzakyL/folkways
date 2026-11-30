load("@folkways//building", "register_all", "label_box")
load("folkways_vanilla:house_kit.star", "volume", "fitting", "strip", "door")
load("folkways_vanilla:materials.star", "LOGS", "MASONRY", "PLANKS", "ROOFING", "offer")
load("folkways_vanilla:tropical/modules.star", "platform", "walls", "roof")

accepts = ["zone"]
footprint = footprint(width = (21, 48), depth = (29, 48), front = "street")
knobs = [
    items("dining_table", ["kaleidoscope_cookery:table_dark_oak", "minecraft:dark_oak_planks"],
        default = ["kaleidoscope_cookery:table_dark_oak"]),
    items("dining_chair", ["kaleidoscope_cookery:chair_dark_oak", "minecraft:dark_oak_stairs"],
        default = ["kaleidoscope_cookery:chair_dark_oak"]),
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
        "dining_table": "Dining table", "dining_chair": "Dining chair",
        "title": "Tropical stilt longhouse tavern",
        "wall": "Bamboo walls", "roof": "Roof tiles", "beam": "Timber", "base": "Foundation", "floor": "Floor",
        "error.tavern.size": "Mark a zone at least 17 by 13 blocks",
        "error.material": "Choose material for %s",
    },
    "zh_cn": {
        "dining_table": "餐桌", "dining_chair": "餐椅",
        "title": "干栏长屋酒楼",
        "wall": "竹墙", "roof": "瓦面", "beam": "梁柱", "base": "基座", "floor": "地板",
        "error.tavern.size": "请标记至少 17 × 13 格的区域",
        "error.material": "请为%s选择材料",
    },
    "zh_hk": {
        "dining_table": "餐桌", "dining_chair": "餐椅",
        "title": "干欄長屋酒樓",
        "wall": "竹牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.tavern.size": "請標記至少 17 × 13 格的區域",
        "error.material": "請為%s選擇材料",
    },
    "zh_tw": {
        "dining_table": "餐桌", "dining_chair": "餐椅",
        "title": "干欄長屋酒樓",
        "wall": "竹牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.tavern.size": "請標記至少 17 × 13 格的區域",
        "error.material": "請為%s選擇材料",
    },
}

def draw(site):
    zone = site.zone
    if zone.width < 17 or zone.depth < 13:
        reject("error.tavern.size")
    for name in ["wall", "roof", "beam", "base", "floor", "dining_table", "dining_chair"]:
        if not site.items(name):
            reject("error.material", translated(name))
    room = site.settle(zone.sized(width = 15, depth = 11, height = 1,
        anchor = "center", parity = "world_low"), at = "max", offset = 5)
    out = platform(site, room, porch = 3, rise = 5)
    out += walls(site, room, 6)
    # Turn the ridge along the long side, so the roof shelters the whole street veranda.
    out += roof(site, room.rotate(1), 6, porch = 0, eaves = 3, veranda = False)
    out.append(part("hall", room.at(y = -1), site.items("floor"), labels = ["hall"]))
    for x in [0, 5, 9, 14]:
        out.append(part("veranda_post", volume(room, x, 0, -3, height = 6),
            site.items("beam"), orient = "y"))
    out.append(part("veranda_beam", volume(room, 0, 5, -3, width = 15),
        site.items("beam"), orient = "x"))
    for x in [3, 11]:
        out.append(fitting("sign", volume(room, x, 4, -4), "minecraft:red_wall_banner[facing=north]"))
        out.append(part("sign_back", volume(room, x, 4, -3), site.items("beam")))
        out.append(fitting("veranda_lamp", volume(room, x, 3, -3), "minecraft:lantern[hanging=true]"))
    # Side entrance bays serve the two rows of dining tables.
    for x in [4, 10]:
        out.append(door(volume(room, x, 0, 0, height = 2), {"door": "minecraft:jungle_door"}))
        out.append(clear("entry", volume(room, x, 0, -1, height = 2)))
    for z in [3, 7]:
        for x in [3, 7, 11]:
            out.append(fitting("table", volume(room, x, 0, z), site.items("dining_table")[0]))
            out.append(fitting("seat", volume(room, x - 1, 0, z),
                site.items("dining_chair")[0] + "[facing=east]"))
            out.append(fitting("seat", volume(room, x + 1, 0, z),
                site.items("dining_chair")[0] + "[facing=west]"))
    # Vanilla tables remain in the hall even without the dining integration.
    for x in [3, 11]:
        out.append(fitting("hall_table", volume(room, x, 0, 5), "minecraft:bamboo_fence"))
        out.append(fitting("hall_top", volume(room, x, 1, 5), "minecraft:bamboo_pressure_plate"))
        for z, direction in [(4, "south"), (6, "north")]:
            out.append(fitting("hall_seat", volume(room, x, 0, z),
                "minecraft:jungle_stairs[facing=" + direction + "]"))
    # Vanilla bench and serving tables also furnish the veranda.
    for x in [2, 12]:
        out.append(fitting("veranda_table", volume(room, x, 0, -2), "minecraft:bamboo_fence"))
        out.append(fitting("veranda_top", volume(room, x, 1, -2), "minecraft:bamboo_pressure_plate"))
        out.append(fitting("veranda_seat", volume(room, x, 0, -1), "minecraft:jungle_stairs[facing=north]"))
    for z in [2, 5, 8]:
        for x in [2, 5, 8, 11, 13]:
            out.append(fitting("chain", volume(room, x, 4, z), "minecraft:chain[axis=y]"))
            out.append(fitting("lamp", volume(room, x, 3, z), "minecraft:lantern[hanging=true]"))
    out.append(part("runner", volume(room, 5, 0, 1, width = 1, depth = 8), ["minecraft:red_carpet"]))
    for x, block in [(2, "smoker[facing=south]"), (4, "barrel"), (6, "barrel"), (8, "furnace[facing=south]")]:
        out.append(fitting("kitchen", volume(room, x, 0, 9), "minecraft:" + block))
    return out

def on_built(b):
    register_all(b)
    if not b.find(block = "kaleidoscope_cookery:table_dark_oak"):
        return
    hall = label_box(b, "hall")
    low = hall["min"]
    high = hall["max"]
    set("facilities/" + b.name + "-hall", {"kind": "folkways_vanilla:dining", "dimension": b.dim,
        "from": {"x": low[0], "y": low[1], "z": low[2]},
        "to": {"x": high[0], "y": high[1], "z": high[2]}})
