load("@folkways//building", "register_all", "label_box")
load("folkways_vanilla:house_kit.star", "volume")
load("folkways_vanilla:materials.star", "LOGS", "ROOFING", "offer")
load("folkways_vanilla:med/modules.star", "module", "palette", "place")

accepts = ["zone"]
footprint = footprint(width = (11, 48), depth = (11, 48), front = "street")
knobs = [
    items("roof", offer(["minecraft:bricks"], ROOFING),
        default = ["minecraft:bricks"], icon = "minecraft:bricks"),
    items("beam", offer(["minecraft:stripped_spruce_log"], LOGS),
        default = ["minecraft:stripped_spruce_log"], icon = "minecraft:stripped_spruce_log"),
    items("stone", ["minecraft:smooth_sandstone", "minecraft:sandstone", "minecraft:red_sandstone"],
        default = ["minecraft:smooth_sandstone"], icon = "minecraft:smooth_sandstone"),
]
lang = {
    "en_us": {
        "title": "Mediterranean vaulted well",
        "roof": "Roof tiles", "beam": "Timber", "stone": "Sandstone",
        "error.well.size": "Mark a zone at least 7 by 7 blocks",
        "error.material": "Choose material for %s",
    },
    "zh_cn": {
        "title": "地中海拱顶水井",
        "roof": "瓦面", "beam": "梁柱", "stone": "砂岩",
        "error.well.size": "请标记至少 7 × 7 格的区域",
        "error.material": "请为%s选择材料",
    },
    "zh_hk": {
        "title": "地中海拱頂水井",
        "roof": "瓦面", "beam": "樑柱", "stone": "砂岩",
        "error.well.size": "請標記至少 7 × 7 格的區域",
        "error.material": "請為%s選擇材料",
    },
    "zh_tw": {
        "title": "地中海拱頂水井",
        "roof": "瓦面", "beam": "樑柱", "stone": "砂岩",
        "error.well.size": "請標記至少 7 × 7 格的區域",
        "error.material": "請為%s選擇材料",
    },
}

def draw(site):
    zone = site.zone
    if zone.width < 7 or zone.depth < 7:
        reject("error.well.size")
    for slot in ["roof", "beam", "stone"]:
        if not site.items(slot):
            reject("error.material", translated(slot))
    room = site.settle(zone.sized(width = 7, depth = 7, height = 1,
        anchor = "center", parity = "world_low"), at = "median", offset = 1)
    key = palette(site, exterior_only = True)
    base = room.at(y = -1)
    out = [clear("interior", room.sized(height = 14)), part("base", base, site.items("stone"), labels = ["entry"])]
    below = fill_below(base)
    if below != None:
        out.append(part("footing", below, site.items("stone")))
    key.update({"v": "minecraft:water",
        "t": key["T"].replace("north", "east"), "n": key["T"].replace("north", "west"), "c": "minecraft:chain"})
    out.append(place("well", module(key, [
        ["D.....D", ".BSSSB.", ".SvvvS.", ".SvvvS.", ".SvvvS.", ".BSSSB.", "......."],
        [".......", ".X...X.", ".......", ".G.c.G.", ".......", ".X...X.", "......."],
        [".......", ".S...S.", ".......", ".PPPPP.", ".......", ".S...S.", "......."],
        [".......", ".S>.<S.", ".Q...Q.", ".Q...Q.", ".Q...Q.", ".S>.<S.", "......."],
        [".......", ".SSSSS.", ".SSSSS.", ".SSSSS.", ".SSSSS.", ".SSSSS.", "......."],
        [".......", ".<SSS>.", ".tBBBn.", ".tBBBn.", ".tBBBn.", ".<SSS>.", "......."],
        [".......", "...C...", "...H...", "...H...", "...H...", "...C...", "......."],
    ]), room, 0, 0, 0))
    return out

def on_built(b):
    register_all(b)
