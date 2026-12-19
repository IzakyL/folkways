load("@folkways//building", "register_all", "label_box")
load("folkways_vanilla:house_kit.star", "volume", "fitting", "strip")
load("folkways_vanilla:materials.star", "LOGS", "MASONRY", "PLANKS", "ROOFING", "offer")
load("folkways_vanilla:nordic/modules.star", "palette", "place", "module", "finial")

accepts = ["zone"]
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
        "title": "Nordic stave chapel",
        "wall": "Log walls", "roof": "Roof tiles", "beam": "Timber", "base": "Foundation", "floor": "Floor",
        "error.chapel.size": "Mark a zone at least 13 by 19 blocks",
        "error.material": "Choose material for %s",
    },
    "zh_cn": {
        "title": "北地木柱小教堂",
        "wall": "原木墙", "roof": "瓦面", "beam": "梁柱", "base": "基座", "floor": "地板",
        "error.chapel.size": "请标记至少 13 × 19 格的区域",
        "error.material": "请为%s选择材料",
    },
    "zh_hk": {
        "title": "北地木柱小教堂",
        "wall": "原木牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.chapel.size": "請標記至少 13 × 19 格的區域",
        "error.material": "請為%s選擇材料",
    },
    "zh_tw": {
        "title": "北地木柱小教堂",
        "wall": "原木牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.chapel.size": "請標記至少 13 × 19 格的區域",
        "error.material": "請為%s選擇材料",
    },
}

def draw(site):
    zone = site.zone
    if zone.width < 13 or zone.depth < 19:
        reject("error.chapel.size")
    for slot in ["wall", "roof", "beam", "base", "floor"]:
        if not site.items(slot):
            reject("error.material", translated(slot))
    room = site.settle(zone.sized(width = 11, depth = 17, height = 1,
        anchor = "center", parity = "world_low"), at = "median", offset = 1)
    key = palette(site)
    key.update({
        "W": site.items("wall")[0] + "[axis=y]",
        "g": "minecraft:yellow_stained_glass_pane[east=true,west=true]",
        "D": "minecraft:spruce_door[facing=north,half=lower]",
        "V": "minecraft:spruce_door[facing=north,half=upper]",
        "j": "minecraft:bell[attachment=ceiling,facing=north]",
    })
    base = room.at(y = -1)
    out = [clear("interior", room.sized(height = 25)), part("base", base, site.items("base"))]
    below = fill_below(base)
    if below != None:
        out.append(part("footing", below, site.items("base")))
    out.append(part("floor", volume(room, 1, -1, 1, 9, 1, 15), site.items("floor")))
    # Upright staves and repeated narrow windows beneath the lower aisle roofs.
    for turn in [1, 3]:
        out.append(place("aisle_wall", module(key, [
            ["PWWWWPWWWWWPWWWWP"],
            ["PWGGWPWGGGWPWGGWP"],
            ["PWGGWPWGGGWPWGGWP"],
            ["PWGGWPWGGGWPWGGWP"],
            ["PXXXXXXXXXXXXXXXP"],
        ]), room.rotate(turn), 0, 0, 0))
    for turn in [0, 2]:
        rows = [
            "PWWWWPWWWWP", "PWGGWPWGGWP", "PWGGWPWGGWP", "PWWWWPWWWWP", "PXXXXXXXXXP",
        ]
        if turn == 0:
            rows = [
                "PWWWPDPWWWP", "PWGGPVPGGWP", "PWGGPWPGGWP", "PWWWWPWWWWP", "PXXXXXXXXXP",
            ]
        out.append(place("end_wall", module(key, [[row] for row in rows]), room.rotate(turn), 0, 0, 0))
    # The central nave rises a full storey above the lean-to side aisles.
    nave = volume(room, 2, 5, 1, 7, 1, 15)
    for turn in [1, 3]:
        face = nave.rotate(turn)
        out.append(place("clerestory", module(key, [
            ["PWWWPWWWPWWWWWP"],
            ["PWGWPWGWPWGGGWP"],
            ["PWGWPWGWPWGGGWP"],
            ["PXXXXXXXXXXXXXP"],
        ]), face, 0, 0, 0))
    for turn in [0, 2]:
        face = room.rotate(turn)
        out.append(place("upper_gable", module(key, [
            ["PWWWWWWWWWP"], [".PWWWWWWWP."], ["..PWWGWWP.."],
            ["..PWWGWWP.."], ["..PWWWWWP.."], ["...PWPWP..."],
            ["....PPP...."], [".....P....."],
        ]), face, 0, 5, 0))
    out.append(stamp("aisle_roof", module(key, [
        ["<...........>"], [".<.........>."], ["..<.......>.."], ["...<.....>..."],
    ]), volume(room, -1, 5, -1, 13, 4, 19), fit = "tile"))
    out.append(stamp("nave_roof", module(key, [
        ["<.......>"], [".<.....>."], ["..<...>.."], ["...<.>..."], ["....R...."],
    ]), volume(room, 1, 9, -1, 9, 5, 19), fit = "tile", labels = ["roof"]))
    for turn in [0, 2]:
        out.append(place("finial", finial(key), room.rotate(turn), 2, 13, -1))
    # A small ridge turret rests on the upper roof and carries a hanging bell.
    tower = volume(room, 3, 11, 6, 5, 1, 5)
    out.append(part("tower_base", tower.sized(height = 3), site.items("beam"), orient = "y"))
    for turn in range(4):
        out.append(place("belfry", module(key, [
            ["P...P"], ["P...P"], ["PXXXP"],
        ]), tower.rotate(turn), 0, 3, 0))
    out.append(part("bell_ceiling", tower.at(y = 5), site.items("floor")))
    out.append(fitting("bell", volume(tower, 2, 4, 2), key["j"]))
    for turn in [0, 2]:
        out.append(place("spire_gable", module(key, [
            ["PPPPP"], [".PPP."], ["..P.."],
        ]), tower.rotate(turn), 0, 6, 0))
    out.append(stamp("spire", module(key, [
        ["<FFFFF>"], [".<...>."], ["..<.>.."], ["...R..."],
    ]), volume(tower, -1, 6, -1, 7, 4, 7), fit = "tile"))
    out.append(place("cross", module(key, [
        [".P."], ["XXX"], [".P."],
    ]), tower, 1, 10, 2))
    # Framed projecting entrance and timber threshold.
    out.append(place("portal", module(key, [
        ["BSSSB"], ["P...P"], ["P...P"], ["qXXXr"], ["aRRRc"], [".aRc."], ["..R.."],
    ]), room, 3, -1, -1))
    for z in [2, 5, 8, 11, 14]:
        for x in [2, 8]:
            out.append(part("stave", volume(room, x, 0, z, height = 9), site.items("beam"), orient = "y"))
        out.append(part("tie_beam", volume(room, 1, 5, z, width = 9), site.items("beam"), orient = "x"))
        for x in [1, 5, 9]:
            out.append(fitting("chain", volume(room, x, 4, z), "minecraft:chain[axis=y]"))
            out.append(fitting("lamp", volume(room, x, 3, z), "minecraft:lantern[hanging=true]"))
    for z in [4, 7, 10, 13]:
        for x in [3, 6]:
            out.append(strip("pew", volume(room, x, 0, z, width = 2),
                "minecraft:spruce_stairs[facing=south]"))
    out.append(part("aisle", volume(room, 5, 0, 2, depth = 12), ["minecraft:red_carpet"]))
    out.append(part("altar", volume(room, 4, 0, 14, width = 3), site.items("base")))
    for x in [4, 6]:
        out.append(fitting("altar_lamp", volume(room, x, 1, 14), "minecraft:lantern"))
    return out

def on_built(b):
    register_all(b)
