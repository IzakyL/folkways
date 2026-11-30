load("@folkways//building", "register_all", "label_box")
load("folkways_vanilla:house_kit.star", "volume", "fitting")
load("folkways_vanilla:materials.star", "LOGS", "MASONRY", "PLANKS", "ROOFING", "offer")
load("folkways_vanilla:desert/modules.star", "shell", "terrace", "awning", "lights")

accepts = ["zone"]
# The centred 13-deep room needs five cells in front for its patio and awning.
footprint = footprint(width = (21, 48), depth = (23, 48), front = "street")
knobs = [
    items("dining_table", ["kaleidoscope_cookery:table_dark_oak", "minecraft:dark_oak_planks"],
        default = ["kaleidoscope_cookery:table_dark_oak"]),
    items("dining_chair", ["kaleidoscope_cookery:chair_dark_oak", "minecraft:dark_oak_stairs"],
        default = ["kaleidoscope_cookery:chair_dark_oak"]),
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
        "dining_table": "Dining table", "dining_chair": "Dining chair",
        "title": "Adobe caravan tavern",
        "wall": "Adobe walls", "roof": "Terrace", "beam": "Timber", "base": "Foundation", "floor": "Floor",
        "error.tavern.size": "Mark a zone at least 17 by 13 blocks",
        "error.material": "Choose material for %s",
    },
    "zh_cn": {
        "dining_table": "餐桌", "dining_chair": "餐椅",
        "title": "土坯酒楼",
        "wall": "土坯墙", "roof": "平顶", "beam": "梁柱", "base": "基座", "floor": "地板",
        "error.tavern.size": "请标记至少 17 × 13 格的区域",
        "error.material": "请为%s选择材料",
    },
    "zh_hk": {
        "dining_table": "餐桌", "dining_chair": "餐椅",
        "title": "土坯酒樓",
        "wall": "土坯牆", "roof": "平頂", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.tavern.size": "請標記至少 17 × 13 格的區域",
        "error.material": "請為%s選擇材料",
    },
    "zh_tw": {
        "dining_table": "餐桌", "dining_chair": "餐椅",
        "title": "土坯酒樓",
        "wall": "土坯牆", "roof": "平頂", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.tavern.size": "請標記至少 17 × 13 格的區域",
        "error.material": "請為%s選擇材料",
    },
}


def draw(site):
    zone = site.zone
    if zone.width < 17 or zone.depth < 13:
        reject("error.tavern.size")
    for key in ["wall", "roof", "beam", "base", "floor", "dining_table", "dining_chair"]:
        if not site.items(key):
            reject("error.material", translated(key))
    room = site.settle(zone.sized(width = 17, depth = 13, height = 1,
        anchor = "center", parity = "world_low"), at = "median", offset = 1)
    out = shell(site, room, 6)
    out += terrace(site, room, 6)
    out += lights(room, 6)
    patio = volume(room, 1, -1, -5, width = 15, depth = 5)
    out.append(part("patio", patio, site.items("base")))
    below = fill_below(patio)
    if below != None:
        out.append(part("footing", below, site.items("base")))
    out += awning(site, room, 1, 15, depth = 5)
    out.append(part("hall", volume(room, 1, -1, 1, width = 15, depth = 11),
        site.items("floor"), labels = ["hall"]))
    for x in [3, 8, 13]:
        for z in [4, 8]:
            out.append(fitting("table", volume(room, x, 0, z), site.items("dining_table")[0]))
            out.append(fitting("seat", volume(room, x - 1, 0, z),
                site.items("dining_chair")[0] + "[facing=east]"))
            out.append(fitting("seat", volume(room, x + 1, 0, z),
                site.items("dining_chair")[0] + "[facing=west]"))
    for x in [5, 11]:
        out.append(fitting("table", volume(room, x, 0, 6), "minecraft:acacia_fence"))
        out.append(fitting("tabletop", volume(room, x, 1, 6), "minecraft:acacia_pressure_plate"))
        out.append(fitting("seat", volume(room, x, 0, 5), "minecraft:acacia_stairs[facing=north]"))
        out.append(fitting("seat", volume(room, x, 0, 7), "minecraft:acacia_stairs[facing=south]"))
    for x, block in [(2, "smoker[facing=south]"), (4, "barrel"), (6, "barrel"), (14, "water_cauldron[level=3]")]:
        out.append(fitting("kitchen", volume(room, x, 0, 11), "minecraft:" + block))
    for x in [3, 13]:
        out.append(fitting("bench", volume(room, x, 0, -2), "minecraft:acacia_stairs[facing=south]"))
        out.append(fitting("water_jar", volume(room, x, 0, -4), "minecraft:water_cauldron[level=3]"))
    # A roof pergola shades diners after sunset and leaves an open terrace at the rear.
    for x in [2, 14]:
        for z in [2, 6]:
            out.append(part("pergola_post", volume(room, x, 7, z, height = 3), site.items("beam"), orient = "y"))
        out.append(part("pergola_beam", volume(room, x, 10, 2, depth = 5), site.items("beam"), orient = "z"))
    for z in range(2, 7, 2):
        out.append(part("pergola_rafter", volume(room, 2, 10, z, width = 13), site.items("beam"), orient = "x"))
    for x in [5, 11]:
        out.append(fitting("roof_table", volume(room, x, 7, 4), "minecraft:acacia_fence"))
        out.append(fitting("tabletop", volume(room, x, 8, 4), "minecraft:acacia_pressure_plate"))
        out.append(fitting("roof_seat", volume(room, x - 1, 7, 4), "minecraft:acacia_stairs[facing=west]"))
        out.append(fitting("roof_seat", volume(room, x + 1, 7, 4), "minecraft:acacia_stairs[facing=east]"))
    out.append(fitting("sign", volume(room, 8, 5, -1), "minecraft:red_wall_banner[facing=north]"))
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
