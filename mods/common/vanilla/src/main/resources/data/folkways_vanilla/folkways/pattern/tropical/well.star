load("@folkways//building", "register_all")
load("folkways_vanilla:house_kit.star", "volume", "fitting", "strip")
load("folkways_vanilla:materials.star", "LOGS", "MASONRY", "ROOFING", "ROOF_FAMILIES", "offer")
load("folkways_vanilla:tropical/modules.star", "platform")

accepts = ["zone"]
footprint = footprint(width = (11, 48), depth = (23, 48), front = "street")
knobs = [
    items("roof", offer(["minecraft:bamboo_mosaic"], ROOFING),
        default = ["minecraft:bamboo_mosaic"], icon = "minecraft:bamboo_mosaic"),
    items("beam", offer(["minecraft:stripped_mangrove_log"], LOGS),
        default = ["minecraft:stripped_mangrove_log"], icon = "minecraft:stripped_mangrove_log"),
    items("base", offer(["minecraft:mossy_cobblestone"], MASONRY),
        default = ["minecraft:mossy_cobblestone"], icon = "minecraft:mossy_cobblestone"),
]
lang = {
    "en_us": {
        "title": "Tropical raised well pavilion",
        "roof": "Roof tiles", "beam": "Timber", "base": "Foundation",
        "error.well.size": "Mark a zone at least 7 by 7 blocks",
        "error.material": "Choose material for %s",
    },
    "zh_cn": {
        "title": "干栏水井亭",
        "roof": "瓦面", "beam": "梁柱", "base": "基座",
        "error.well.size": "请标记至少 7 × 7 格的区域",
        "error.material": "请为%s选择材料",
    },
    "zh_hk": {
        "title": "干欄水井亭",
        "roof": "瓦面", "beam": "樑柱", "base": "基座",
        "error.well.size": "請標記至少 7 × 7 格的區域",
        "error.material": "請為%s選擇材料",
    },
    "zh_tw": {
        "title": "干欄水井亭",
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
        anchor = "center", parity = "world_low"), at = "max", offset = 3)
    out = platform(site, room, rise = 3, floor = ["minecraft:bamboo_planks"])
    # A lined cistern on the deck allows access to water even above the floodplain.
    basin = volume(room, 1, 0, 1, width = 5, depth = 5)
    out.append(part("basin", hollow(basin), site.items("base")))
    out.append(part("lining", volume(room, 2, -1, 2, width = 3, depth = 3), site.items("base")))
    out.append(strip("water", volume(room, 2, 0, 2, width = 3, depth = 3), "minecraft:water"))
    for z in [-2, 6]:
        for x in [0, 6]:
            out.append(part("pavilion_post", volume(room, x, 0, z, height = 6),
                site.items("beam"), orient = "y"))
        out.append(part("tie_beam", volume(room, 0, 5, z, width = 7), site.items("beam"), orient = "x"))
        for x in [1, 5]:
            out.append(fitting("lamp", volume(room, x, 4, z), "minecraft:lantern[hanging=true]"))
    for x in [0, 6]:
        out.append(part("side_beam", volume(room, x, 5, -2, depth = 9), site.items("beam"), orient = "z"))
    out.append(part("well_crossbar", volume(room, 0, 4, 3, width = 7), site.items("beam"), orient = "x"))
    out.append(strip("rope", volume(room, 3, 1, 3, height = 3), "minecraft:chain[axis=y]"))
    # The square hipped canopy has five diminishing stair rims, capped with a red finial.
    tile = "minecraft:" + ROOF_FAMILIES[site.items("roof")[0]]
    canopy = volume(room, -2, 5, -3, width = 11, depth = 11)
    for i in range(5):
        span = 11 - i * 2
        course = volume(canopy, i, i, i, width = span, depth = span)
        for turn in range(4):
            face = course.rotate(turn)
            out.append(strip("roof", volume(face, 1, 0, 0, width = span - 2),
                tile + "_stairs[facing=north]"))
            out.append(part("hip_corner", volume(face, 0, 0, 0), site.items("roof")))
    out.append(part("roof_peak", volume(canopy, 5, 5, 5), site.items("roof")))
    out.append(fitting("finial", volume(canopy, 5, 6, 5), "minecraft:mangrove_fence"))
    return out

def on_built(b):
    register_all(b)
