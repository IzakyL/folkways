load("@folkways//building", "register_all", "label_box")
load("folkways_vanilla:house_kit.star", "volume", "fitting", "ladder")
load("folkways_vanilla:materials.star", "LOGS", "MASONRY", "PLANKS", "ROOFING", "offer")
load("folkways_vanilla:hui/modules.star", "palette", "place", "wall_section", "window_bay",
    "double_door_bay", "roof_section", "horse_end", "lower_end", "module")

accepts = ["zone"]
footprint = footprint(width = (21, 48), depth = (19, 48), front = "street")
knobs = [
    items("dining_table", ["kaleidoscope_cookery:table_dark_oak", "minecraft:dark_oak_planks"],
        default = ["kaleidoscope_cookery:table_dark_oak"]),
    items("dining_chair", ["kaleidoscope_cookery:chair_dark_oak", "minecraft:dark_oak_stairs"],
        default = ["kaleidoscope_cookery:chair_dark_oak"]),
    items("wall", ["minecraft:white_concrete", "minecraft:calcite", "minecraft:smooth_quartz"],
        default = ["minecraft:white_concrete"], icon = "minecraft:white_concrete"),
    items("roof", offer(["minecraft:deepslate_tiles"], ROOFING),
        default = ["minecraft:deepslate_tiles"], icon = "minecraft:deepslate_tiles"),
    items("beam", offer(["minecraft:stripped_dark_oak_log"], LOGS),
        default = ["minecraft:stripped_dark_oak_log"], icon = "minecraft:stripped_dark_oak_log"),
    items("base", offer(["minecraft:stone_bricks"], MASONRY),
        default = ["minecraft:stone_bricks"], icon = "minecraft:stone_bricks"),
    items("floor", offer(["minecraft:spruce_planks"], PLANKS),
        default = ["minecraft:spruce_planks"], icon = "minecraft:spruce_planks"),
]
lang = {
    "en_us": {
        "dining_table": "Dining table", "dining_chair": "Dining chair",
        "title": "Huizhou tavern",
        "wall": "White walls", "roof": "Roof tiles", "beam": "Timber", "base": "Foundation", "floor": "Floor",
        "error.tavern.size": "Mark a zone at least 17 by 13 blocks",
        "error.material": "Choose material for %s",
    },
    "zh_cn": {
        "dining_table": "餐桌", "dining_chair": "餐椅",
        "title": "徽派酒楼",
        "wall": "粉墙", "roof": "瓦面", "beam": "梁柱", "base": "基座", "floor": "地板",
        "error.tavern.size": "请标记至少 17 × 13 格的区域",
        "error.material": "请为%s选择材料",
    },
    "zh_hk": {
        "dining_table": "餐桌", "dining_chair": "餐椅",
        "title": "徽派酒樓",
        "wall": "粉牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.tavern.size": "請標記至少 17 × 13 格的區域",
        "error.material": "請為%s選擇材料",
    },
    "zh_tw": {
        "dining_table": "餐桌", "dining_chair": "餐椅",
        "title": "徽派酒樓",
        "wall": "粉牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.tavern.size": "請標記至少 17 × 13 格的區域",
        "error.material": "請為%s選擇材料",
    },
}

def draw(site):
    if not site.items("dining_table") or not site.items("dining_chair"):
        reject("error.material", translated("dining_table"))
    zone = site.zone
    if zone.width < 17 or zone.depth < 13:
        reject("error.tavern.size")
    for key in ["wall", "roof", "beam", "base", "floor"]:
        if not site.items(key):
            reject("error.material", translated(key))
    room = site.settle(zone.sized(width = 17, depth = 13, height = 1,
        anchor = "center", parity = "world_low"), at = "median", offset = 1)
    key = palette(site)
    base = room.at(y = -1)
    out = [clear("interior", room.sized(height = 20)), part("base", base, site.items("base"))]
    below = fill_below(base)
    if below != None:
        out.append(part("footing", below, site.items("base")))
    out.append(part("floor", volume(room, 1, -1, 1, width = 15, depth = 11), site.items("floor"), labels = ["hall"]))
    key.update({
        "L": "minecraft:oak_door[facing=north,half=lower,open=true]",
        "U": "minecraft:oak_door[facing=north,half=upper,open=true]",
        "l": "minecraft:oak_door[facing=north,half=lower,open=true,hinge=right]",
        "u": "minecraft:oak_door[facing=north,half=upper,open=true,hinge=right]",
    })
    for x in [1, 6, 11]:
        out.append(place("entrance", double_door_bay(key), room, x, -1, -2, labels = ["entry"]))
    for x in [5, 10, 15]:
        out.append(place("wall", wall_section(key), room, x, 0, 0))
    back = room.rotate(2)
    for x in [1, 12]:
        out.append(place("window", window_bay(key), back, x, 0, 0))
    out.append(stamp("wall", wall_section(key), volume(back, 5, 0, 0, width = 7, height = 6), fit = "tile"))
    upper = room.at(y = 6)
    for turn in [0, 2]:
        face = upper.rotate(turn)
        out.append(place("upper_windows", module(key, [
            ["WWWWWWWWWWWWWWW"], ["WWWWWWWWWWWWWWW"],
            ["WMMWWWMMMWWWMMW"], ["WMMWWWMMMWWWMMW"],
            ["WWWWWWWWWWWWWWW"], ["WWWWWWWWWWWWWWW"],
        ]), face, 1, 0, 0))
        out.append(stamp("waist_eave", module(key, [["H"]]), volume(face, 1, -1, -1, width = 15), fit = "tile"))
    end = lower_end(key)
    out.append(place("wall", end, room, 0, 0, 0))
    out.append(stamp("wall", end, volume(room, 16, 0, 0, end.width, end.height, end.depth).mirror(), fit = "exact"))
    end = horse_end(key)
    out.append(place("gable", end, upper, -1, 0, -1))
    out.append(stamp("gable", end, volume(upper, 15, 0, -1, end.width, end.height, end.depth).mirror(), fit = "exact"))
    out.append(stamp("roof", roof_section(key), volume(upper, 1, 5, -1, width = 15, height = 6, depth = 15),
        fit = "tile", labels = ["roof"]))
    out.append(part("floor", subtract(volume(room, 1, 5, 1, width = 15, depth = 11),
        volume(room, 1, 5, 1)), site.items("floor")))
    out.append(ladder(room, 7))
    out.append(fitting("sign", volume(room, 8, 7, -1), "minecraft:red_wall_banner[facing=south]"))
    for level in [room, upper]:
        for z in [2, 5, 8, 11]:
            for x in [2, 5, 8, 11, 14]:
                out.append(fitting("lamp", volume(level, x, 4, z), "minecraft:lantern[hanging=true]"))
        for z in [4, 8]:
            for x in [4, 9, 13]:
                out.append(fitting("table", volume(level, x, 0, z), site.items("dining_table")[0]))
                out.append(fitting("seat", volume(level, x - 1, 0, z), site.items("dining_chair")[0] + "[facing=east]"))
                out.append(fitting("seat", volume(level, x + 1, 0, z), site.items("dining_chair")[0] + "[facing=west]"))
    out.append(part("runner", volume(room, 7, 0, 2, depth = 8), ["minecraft:red_carpet"]))
    out.append(part("runner", volume(upper, 6, 0, 2, depth = 8), ["minecraft:red_carpet"]))
    out.append(part("partition", volume(upper, 7, 0, 1, height = 5, depth = 11), site.items("wall")))
    out.append(fitting("door", volume(upper, 7, 0, 6), "minecraft:spruce_door[facing=east,half=lower]"))
    out.append(fitting("door", volume(upper, 7, 1, 6), "minecraft:spruce_door[facing=east,half=upper]"))
    for x, block in [(2, "smoker[facing=south]"), (4, "barrel"), (6, "barrel")]:
        out.append(fitting("kitchen", volume(room, x, 0, 11), "minecraft:" + block))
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
