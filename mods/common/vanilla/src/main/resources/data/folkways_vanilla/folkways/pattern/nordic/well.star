load("@folkways//building", "register_all", "label_box")
load("folkways_vanilla:house_kit.star", "volume", "fitting")
load("folkways_vanilla:materials.star", "LOGS", "MASONRY", "PLANKS", "ROOFING", "offer")
load("folkways_vanilla:nordic/modules.star", "palette", "place", "module")

accepts = ["zone"]
footprint = footprint(width = (11, 48), depth = (13, 48), front = "street")
knobs = [
    items("wall", LOGS,
        default = ["minecraft:spruce_log"], icon = "minecraft:spruce_log"),
    items("roof", offer(["minecraft:dark_oak_planks"], ROOFING),
        default = ["minecraft:dark_oak_planks"], icon = "minecraft:dark_oak_planks"),
    items("beam", offer(["minecraft:stripped_spruce_log"], LOGS),
        default = ["minecraft:stripped_spruce_log"], icon = "minecraft:stripped_spruce_log"),
    items("base", offer(["minecraft:mossy_cobblestone"], MASONRY),
        default = ["minecraft:mossy_cobblestone"], icon = "minecraft:mossy_cobblestone"),
    items("floor", offer(["minecraft:spruce_planks"], PLANKS),
        default = ["minecraft:spruce_planks"], icon = "minecraft:spruce_planks"),
]
lang = {
    "en_us": {
        "title": "Nordic roofed well",
        "wall": "Log walls", "roof": "Roof tiles", "beam": "Timber", "base": "Foundation", "floor": "Floor",
        "error.well.size": "Mark a zone at least 7 by 7 blocks",
        "error.material": "Choose material for %s",
    },
    "zh_cn": {
        "title": "北地木顶水井",
        "wall": "原木墙", "roof": "瓦面", "beam": "梁柱", "base": "基座", "floor": "地板",
        "error.well.size": "请标记至少 7 × 7 格的区域",
        "error.material": "请为%s选择材料",
    },
    "zh_hk": {
        "title": "北地木頂水井",
        "wall": "原木牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.well.size": "請標記至少 7 × 7 格的區域",
        "error.material": "請為%s選擇材料",
    },
    "zh_tw": {
        "title": "北地木頂水井",
        "wall": "原木牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.well.size": "請標記至少 7 × 7 格的區域",
        "error.material": "請為%s選擇材料",
    },
}

def draw(site):
    zone = site.zone
    if zone.width < 7 or zone.depth < 7:
        reject("error.well.size")
    for name in ["wall", "roof", "beam", "base", "floor"]:
        if not site.items(name):
            reject("error.material", translated(name))
    room = site.settle(zone.sized(width = 7, depth = 7, height = 1,
        anchor = "center", parity = "world_low"), at = "median", offset = 1)
    key = palette(site)
    key.update({
        "V": "minecraft:water",
    })
    base = volume(room, 1, -1, 1, width = 5, depth = 5)
    out = [clear("interior", room.sized(height = 20)), part("base", base, site.items("base"), labels = ["entry"])]
    below = fill_below(base)
    if below != None:
        out.append(part("footing", below, site.items("base")))
    ring = module(key, [
        [".......", ".bBBbB.", ".BVVVB.", ".BVVVB.", ".BVVVB.", ".BBbBb.", "......."],
    ])
    out.append(place("ring", ring, room, 0, 0, 0))
    posts = module(key, [
        [".......", ".P...P.", ".......", ".......", ".......", ".P...P.", "......."],
        [".......", ".P...P.", ".......", ".......", ".......", ".P...P.", "......."],
        [".......", ".Pa.cP.", ".......", ".......", ".......", ".Pa.cP.", "......."],
        [".......", ".PXXXP.", ".......", ".......", ".......", ".PXXXP.", "......."],
    ])
    out.append(place("posts", posts, room, 0, 1, 0))
    roof = module(key, [
        ["<.....>"],
        [".<...>."],
        ["..<.>.."],
        ["...R..."],
    ])
    out.append(stamp("roof", roof, volume(room, 0, 5, 0, width = 7, height = 4, depth = 7), fit = "tile"))
    for x in [1, 5]:
        out.append(place("beam_support", module(key, [["E", "E", "E"]]), room, x, 3, 2))
    out.append(place("winding_beam", module(key, [["XXXXX"]]), room, 1, 3, 3))
    out.append(fitting("rope", volume(room, 3, 2, 3), "minecraft:chain[axis=y]"))
    out.append(fitting("bucket", volume(room, 3, 1, 3), "minecraft:cauldron"))
    for z in [1, 5]:
        for x in [0, 6]:
            out.append(fitting("lamp", volume(room, x, 4, z), "minecraft:lantern[hanging=true]"))
    for z in [0, 6]:
        out.append(place("gable", module(key, [[".XXXXX."], ["..PPP.."], ["...P..."]]), room, 0, 5, z))
    return out

def on_built(b):
    register_all(b)
