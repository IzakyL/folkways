load("@folkways//building", "register_all", "label_box")
load("folkways_vanilla:house_kit.star", "volume", "fitting")
load("folkways_vanilla:materials.star", "LOGS", "MASONRY", "PLANKS", "ROOFING", "offer")
load("folkways_vanilla:jp/modules.star", "palette", "place", "window_wall",
    "veranda", "roof_section", "gable_end", "rafter_section", "window_hood", "module")

accepts = ["zone"]
footprint = footprint(width = (17, 48), depth = (21, 48), front = "street")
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
    items("base", offer(["minecraft:deepslate_bricks"], MASONRY),
        default = ["minecraft:deepslate_bricks"], icon = "minecraft:deepslate_bricks"),
    items("floor", offer(["minecraft:spruce_planks"], PLANKS),
        default = ["minecraft:spruce_planks"], icon = "minecraft:spruce_planks"),
]
lang = {
    "en_us": {
        "dining_table": "Dining table", "dining_chair": "Dining chair",
        "title": "Japanese izakaya",
        "wall": "White walls", "roof": "Roof tiles", "beam": "Timber", "base": "Foundation", "floor": "Floor",
        "error.tavern.size": "Mark a zone at least 13 by 13 blocks",
        "error.material": "Choose material for %s",
    },
    "zh_cn": {
        "dining_table": "餐桌", "dining_chair": "餐椅",
        "title": "日式居酒屋",
        "wall": "粉墙", "roof": "瓦面", "beam": "梁柱", "base": "基座", "floor": "地板",
        "error.tavern.size": "请标记至少 13 × 13 格的区域",
        "error.material": "请为%s选择材料",
    },
    "zh_hk": {
        "dining_table": "餐桌", "dining_chair": "餐椅",
        "title": "日式居酒屋",
        "wall": "粉牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.tavern.size": "請標記至少 13 × 13 格的區域",
        "error.material": "請為%s選擇材料",
    },
    "zh_tw": {
        "dining_table": "餐桌", "dining_chair": "餐椅",
        "title": "日式居酒屋",
        "wall": "粉牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.tavern.size": "請標記至少 13 × 13 格的區域",
        "error.material": "請為%s選擇材料",
    },
}

def draw(site):
    if not site.items("dining_table") or not site.items("dining_chair"):
        reject("error.material", translated("dining_table"))
    zone = site.zone
    if zone.width < 13 or zone.depth < 13:
        reject("error.tavern.size")
    for key in ["wall", "roof", "beam", "base", "floor"]:
        if not site.items(key):
            reject("error.material", translated(key))
    room = site.settle(zone.sized(width = 13, depth = 13, height = 1,
        anchor = "center", parity = "world_low"), at = "median", offset = 2)
    key = palette(site)
    base = room.at(y = -1)
    out = [clear("interior", room.sized(height = 12)), part("base", base, site.items("base"))]
    below = fill_below(base)
    if below != None:
        out.append(part("footing", below, site.items("base")))
    out.append(part("floor", volume(room, 1, -1, 1, width = 11, depth = 11), site.items("floor"), labels = ["hall"]))
    out.append(place("front", module(key, [
        ["PXXXXPWLlPXXP"],
        ["PggggPWUuPggP"],
        ["PggggPXXXPggP"],
        ["XXXXXXXXXXXXX"],
    ]), room, 0, 0, 0))
    for turn in [1, 2, 3]:
        out.append(place("wall", window_wall(key), room.rotate(turn), 0, 0, 0))
    for turn in [1, 3]:
        out.append(place("window_hood", window_hood(key), room.rotate(turn), 0, 3, -1))
    out.append(place("engawa", veranda(key), room, 0, -2, -4, labels = ["entry"]))
    out.append(part("ceiling", volume(room, 0, 4, 0, width = 13, depth = 13), site.items("floor")))
    out.append(stamp("rafter", rafter_section(key), volume(room, -2, 4, -1, width = 17, depth = 15),
        fit = "tile"))
    out.append(stamp("roof", roof_section(key), volume(room, -2, 5, -1, width = 17, height = 7, depth = 15),
        fit = "tile", labels = ["roof"]))
    for turn in [0, 2]:
        out.append(place("gable", gable_end(key), room.rotate(turn), -2, 5, -3))
    for z in [2, 5, 8, 11]:
        for x in [2, 5, 8, 11]:
            out.append(fitting("lamp", volume(room, x, 3, z), "minecraft:lantern[hanging=true]"))
    for z in [4, 8]:
        for x in [3, 8]:
            out.append(fitting("table", volume(room, x, 0, z), site.items("dining_table")[0]))
            out.append(fitting("seat", volume(room, x - 1, 0, z), site.items("dining_chair")[0] + "[facing=east]"))
            out.append(fitting("seat", volume(room, x + 1, 0, z), site.items("dining_chair")[0] + "[facing=west]"))
    for x, block in [(2, "smoker[facing=south]"), (4, "barrel"), (6, "barrel")]:
        out.append(fitting("kitchen", volume(room, x, 0, 11), "minecraft:" + block))
    key["n"] = "minecraft:pink_wall_banner[facing=north]"
    out.append(place("noren", module(key, [
        ["nnn", "XXX"], ["CCC", "..."],
    ]), room, 6, 2, -3))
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
