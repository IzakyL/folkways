load("@folkways//building", "register_all")
load("folkways_vanilla:house_kit.star", "volume", "fitting", "strip")
load("folkways_vanilla:materials.star", "LOGS", "MASONRY", "ROOFING", "offer")
load("folkways_vanilla:desert/modules.star", "foundation")

accepts = ["zone"]
footprint = footprint(width = (11, 48), depth = (13, 48), front = "street")
knobs = [
    items("roof", offer(["minecraft:smooth_sandstone"], ROOFING),
        default = ["minecraft:smooth_sandstone"], icon = "minecraft:smooth_sandstone"),
    items("beam", offer(["minecraft:stripped_acacia_log"], LOGS),
        default = ["minecraft:stripped_acacia_log"], icon = "minecraft:stripped_acacia_log"),
    items("base", offer(["minecraft:sandstone"], MASONRY),
        default = ["minecraft:sandstone"], icon = "minecraft:sandstone"),
]
lang = {
    "en_us": {
        "title": "Adobe cistern pavilion",
        "roof": "Terrace", "beam": "Timber", "base": "Foundation",
        "error.well.size": "Mark a zone at least 7 by 7 blocks",
        "error.material": "Choose material for %s",
    },
    "zh_cn": {
        "title": "土坯水井亭",
        "roof": "平顶", "beam": "梁柱", "base": "基座",
        "error.well.size": "请标记至少 7 × 7 格的区域",
        "error.material": "请为%s选择材料",
    },
    "zh_hk": {
        "title": "土坯水井亭",
        "roof": "平頂", "beam": "樑柱", "base": "基座",
        "error.well.size": "請標記至少 7 × 7 格的區域",
        "error.material": "請為%s選擇材料",
    },
    "zh_tw": {
        "title": "土坯水井亭",
        "roof": "平頂", "beam": "樑柱", "base": "基座",
        "error.well.size": "請標記至少 7 × 7 格的區域",
        "error.material": "請為%s選擇材料",
    },
}


def draw(site):
    zone = site.zone
    if zone.width < 7 or zone.depth < 7:
        reject("error.well.size")
    for key in ["roof", "beam", "base"]:
        if not site.items(key):
            reject("error.material", translated(key))
    room = site.settle(zone.sized(width = 7, depth = 7, height = 1,
        anchor = "center", parity = "world_low"), at = "median", offset = 1)
    out = [clear("interior", room.sized(height = 9))]
    out += foundation(site, room, labels = ["entry"])
    basin = volume(room, 1, 0, 1, width = 5, depth = 5)
    out.append(part("cistern", hollow(basin), site.items("base")))
    out.append(strip("water", volume(room, 2, 0, 2, width = 3, depth = 3), "minecraft:water"))
    for x in [0, 6]:
        for z in [0, 6]:
            out.append(part("pier", volume(room, x, 0, z, height = 2), ["minecraft:mud_bricks"]))
            out.append(part("post", volume(room, x, 2, z, height = 4), site.items("beam"), orient = "y"))
    out.append(part("roof", volume(room, 0, 6, 0, width = 7, depth = 7), site.items("roof"),
        labels = ["roof"]))
    for turn in range(4):
        face = room.rotate(turn)
        out.append(part("parapet", volume(face, 0, 7, 0, width = 7), ["minecraft:mud_bricks"]))
        for x in [0, 3, 6]:
            out.append(fitting("coping", volume(face, x, 8, 0), "minecraft:sandstone_slab"))
        out.append(part("lintel", volume(face, 1, 5, 0, width = 5), site.items("beam"), orient = "x"))
        out.append(fitting("lamp", volume(face, 3, 4, 0), "minecraft:lantern[hanging=true]"))
    for x in [2, 4]:
        out.append(fitting("jar", volume(room, x, 0, 0), "minecraft:water_cauldron[level=3]"))
    return out

def on_built(b):
    register_all(b)
