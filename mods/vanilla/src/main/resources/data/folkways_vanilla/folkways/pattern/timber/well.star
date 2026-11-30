load("@folkways//building", "register_all", "label_box")
load("folkways_vanilla:house_kit.star", "volume", "fitting")
load("folkways_vanilla:materials.star", "LOGS", "MASONRY", "ROOFING", "ROOF_FAMILIES", "offer")
load("folkways_vanilla:timber/modules.star", "place", "module")

accepts = ["zone"]
footprint = footprint(width = (11, 48), depth = (11, 48), front = "street")
knobs = [
    items("roof", offer(["minecraft:bricks"], ROOFING),
        default = ["minecraft:bricks"], icon = "minecraft:bricks"),
    items("beam", offer(["minecraft:stripped_dark_oak_log"], LOGS),
        default = ["minecraft:stripped_dark_oak_log"], icon = "minecraft:stripped_dark_oak_log"),
    items("base", offer(["minecraft:cobblestone"], MASONRY),
        default = ["minecraft:cobblestone"], icon = "minecraft:cobblestone"),
]
lang = {
    "en_us": {
        "title": "Half-timbered well",
        "roof": "Roof tiles", "beam": "Timber", "base": "Foundation",
        "error.well.size": "Mark a zone at least 7 by 7 blocks",
        "error.material": "Choose material for %s",
    },
    "zh_cn": {
        "title": "木顶石井",
        "roof": "瓦面", "beam": "梁柱", "base": "基座",
        "error.well.size": "请标记至少 7 × 7 格的区域",
        "error.material": "请为%s选择材料",
    },
    "zh_hk": {
        "title": "木顶石井",
        "roof": "瓦面", "beam": "樑柱", "base": "基座",
        "error.well.size": "請標記至少 7 × 7 格的區域",
        "error.material": "請為%s選擇材料",
    },
    "zh_tw": {
        "title": "木頂石井",
        "roof": "瓦面", "beam": "樑柱", "base": "基座",
        "error.well.size": "請標記至少 7 × 7 格的區域",
        "error.material": "請為%s選擇材料",
    },
}

def draw(site):
    zone = site.zone
    if zone.width < 7 or zone.depth < 7:
        reject("error.well.size")
    for name in ["roof", "beam", "base"]:
        if not site.items(name):
            reject("error.material", translated(name))
    room = site.settle(zone.sized(width = 7, depth = 7, height = 1,
        anchor = "center", parity = "world_low"), at = "median", offset = 1)
    tile = "minecraft:" + ROOF_FAMILIES[site.items("roof")[0]]
    wood = site.items("beam")[0]
    key = {
        ".": None, "B": site.items("base")[0], "C": "minecraft:stone_bricks", "W": "minecraft:white_concrete", "M": "minecraft:stone_brick_slab[type=bottom]",
        "V": "minecraft:water", "p": wood + "[axis=y]", "P": wood + "[axis=x]", "Z": wood + "[axis=z]",
        "b": wood.replace("stripped_", "").replace("_log", "_stairs") + "[half=top,facing=east]",
        "d": wood.replace("stripped_", "").replace("_log", "_stairs") + "[half=top,facing=west]",
        "H": tile + "_slab[type=bottom]", "N": tile + "_stairs[facing=north]",
        "A": tile + "_stairs[facing=south]", "<": tile + "_stairs[facing=west]",
        ">": tile + "_stairs[facing=east]", "R": site.items("roof")[0],
    }
    base = room.at(y = -1)
    out = [clear("interior", room.sized(height = 10)), part("base", base, site.items("base"), labels = ["entry"])]
    below = fill_below(base)
    if below != None:
        out.append(part("footing", below, site.items("base")))
    out.append(place("well", module(key, [
        [".......", ".BBBBB.", ".BVVVB.", ".BVVVB.", ".BVVVB.", ".BBBBB.", "......."],
        [".......", ".pMMMp.", ".M...M.", ".M...M.", ".M...M.", ".pMMMp.", "......."],
    ]), room, 0, 0, 0))
    out.append(place("posts", module(key, [
        [".......", ".p...p.", ".......", ".......", ".......", ".p...p.", "......."],
        [".......", ".pb.dp.", ".......", ".......", ".......", ".pb.dp.", "......."],
        [".......", ".pPPPp.", ".Z...Z.", ".Z...Z.", ".Z...Z.", ".pPPPp.", "......."],
    ]), room, 0, 2, 0))
    out.append(stamp("roof", module(key, [
        [">.....<"], [".>...<."], ["..>.<.."], ["...R..."],
    ]), volume(room, 0, 5, 0, width = 7, height = 4, depth = 7), fit = "tile", labels = ["roof"]))
    for turn in [0, 2]:
        face = room.rotate(turn)
        out.append(place("gable", module(key, [
            [".bWPWd."], ["..WPW.."], ["...P..."],
        ]), face, 0, 5, 1))
        out.append(place("verge", module(key, [
            ["b.....d"], [".b...d."], ["..b.d.."], ["...P..."],
        ]), face, 0, 4, 0))
    for turn in [0, 2]:
        out.append(place("planter", module({".": None, "X": wood.replace("stripped_", "").replace("_log", "_planks"),
            "Y": "minecraft:potted_poppy"}, [["XXX"], ["YYY"]]), room.rotate(turn), 2, 4, 0))
    out.append(fitting("ridge_lamp", volume(room, 3, 9, 3), "minecraft:lantern"))
    out.append(place("windlass", module(key, [[".PPP."]]), room, 1, 3, 3))
    out.append(fitting("rope", volume(room, 3, 2, 3), "minecraft:chain[axis=y]"))
    out.append(fitting("bucket", volume(room, 3, 1, 3), "minecraft:cauldron"))
    for x in [1, 5]:
        for z in [1, 5]:
            out.append(fitting("lamp", volume(room, x, 3, z - 1 if z == 1 else z + 1), "minecraft:lantern[hanging=true]"))
    return out

def on_built(b):
    register_all(b)
