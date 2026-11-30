load("@folkways//building", "register_all", "label_box")
load("folkways_vanilla:house_kit.star", "volume", "furniture", "ladder", "fitting", "bed")
load("folkways_vanilla:materials.star", "LOGS", "MASONRY", "PLANKS", "ROOFING", "offer")
load("folkways_vanilla:timber/modules.star", "palette", "place", "chimney", "upper_flower_box", "module")

accepts = ["zone"]
footprint = footprint(width = (17, 48), depth = (17, 48), front = "street")
knobs = [
    choice("occupants", [option("1"), option("2"), option("4")], default = "2", icon = "minecraft:red_bed"),
    items("wall", ["minecraft:white_concrete", "minecraft:calcite", "minecraft:smooth_quartz"],
        default = ["minecraft:white_concrete"], icon = "minecraft:white_concrete"),
    items("roof", offer(["minecraft:bricks"], ROOFING),
        default = ["minecraft:bricks"], icon = "minecraft:bricks"),
    items("beam", offer(["minecraft:stripped_dark_oak_log"], LOGS),
        default = ["minecraft:stripped_dark_oak_log"], icon = "minecraft:stripped_dark_oak_log"),
    items("base", offer(["minecraft:cobblestone"], MASONRY),
        default = ["minecraft:cobblestone"], icon = "minecraft:cobblestone"),
    items("floor", offer(["minecraft:spruce_planks"], PLANKS),
        default = ["minecraft:spruce_planks"], icon = "minecraft:spruce_planks"),
]
lang = {
    "en_us": {
        "title": "Half-timbered town house",
        "occupants": "Residents", "occupants.1": "One", "occupants.2": "Two", "occupants.4": "Four",
        "wall": "Plaster infill", "roof": "Roof tiles", "beam": "Timber", "base": "Foundation", "floor": "Floor",
        "error.house.size": "Mark a zone at least 13 by 13 blocks",
        "error.material": "Choose material for %s",
    },
    "zh_cn": {
        "title": "木筋市镇住宅",
        "occupants": "住户数", "occupants.1": "一人", "occupants.2": "两人", "occupants.4": "四人",
        "wall": "灰泥墙", "roof": "瓦面", "beam": "梁柱", "base": "基座", "floor": "地板",
        "error.house.size": "请标记至少 13 × 13 格的区域",
        "error.material": "请为%s选择材料",
    },
    "zh_hk": {
        "title": "木筋市镇住宅",
        "occupants": "住戶數", "occupants.1": "一人", "occupants.2": "兩人", "occupants.4": "四人",
        "wall": "灰泥牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.house.size": "請標記至少 13 × 13 格的區域",
        "error.material": "請為%s選擇材料",
    },
    "zh_tw": {
        "title": "木筋市镇住宅",
        "occupants": "住戶數", "occupants.1": "一人", "occupants.2": "兩人", "occupants.4": "四人",
        "wall": "灰泥牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.house.size": "請標記至少 13 × 13 格的區域",
        "error.material": "請為%s選擇材料",
    },
}

def draw(site):
    zone = site.zone
    if zone.width < 13 or zone.depth < 13:
        reject("error.house.size")
    for name in ["wall", "roof", "beam", "base", "floor"]:
        if not site.items(name):
            reject("error.material", translated(name))
    room = site.settle(zone.sized(width = 9, depth = 9, height = 1,
        anchor = "center", parity = "world_low"), at = "median", offset = 1)
    key = palette(site)
    base = room.at(y = -1)
    out = [clear("interior", room.outset(x = 2, z = 2).sized(height = 25)),
        part("base", base, site.items("base"))]
    below = fill_below(base)
    if below != None:
        out.append(part("footing", below, site.items("base")))
    out.append(part("floor", volume(room, 1, -1, 1, width = 7, depth = 7), site.items("floor")))
    for turn in [0, 1, 2, 3]:
        face = room.rotate(turn)
        wall = ["CBBBBBBBC", "CBGGBGGBC", "CBGGBGGBC", "CBBBBBBBC", "HHHHHHHHH"]
        if turn == 0:
            wall = ["CBBBLBBBC", "CBGGUGGBC", "CBGGBGGBC", "CBBBBBBBC", "HHHHHHHHH"]
        out.append(place("stone_wall", module(key, [[row] for row in wall]), face, 0, 0, 0))
    for y, span, offset, panel in [
        (5, 11, 1, ["HHHHHHHHHHH", "PEWPGGGPWAP", "PPEPGGGPEPP", "PWWPGGGPWWP", "HHHHHHHHHHH"]),
        (10, 13, 2, ["HHHHHHHHHHHHH", "PEWWPGGGPWWAP", "PPEWPGGGPWEPP", "PWWEPGGGPAWWP", "HHHHHHHHHHHHH"]),
    ]:
        storey = room.outset(x = offset, z = offset)
        out.append(part("upper_floor", subtract(storey.at(y = y), volume(room, 1, y, 1)), site.items("floor")))
        for turn in [0, 1, 2, 3]:
            face = storey.rotate(turn)
            out.append(place("town_storey", module(key, [[row] for row in panel]), face, 0, y, 0))
            out.append(place("planter", upper_flower_box(key), face, span // 2 - 1, y, -1))
            for x in [1, span - 2]:
                out.append(place("corbel", module(key, [["Q"], ["Q"]]), face, x, y - 2, 0))
        out.append(part("ladder_support", volume(room, 0, y, 1, height = 5), site.items("beam"), orient = "y"))
        for x in [2, 6]:
            for z in [2, 6]:
                out.append(fitting("lamp", volume(room, x, y + 4, z), "minecraft:lantern[hanging=true]"))
    out.append(ladder(room, 11))
    top = room.outset(x = 2, z = 2)
    for turn in [0, 2]:
        face = top.rotate(turn)
        out.append(place("gable", module(key, [[row] for row in [
            "PWEWWPGPWWAWP", ".WWEWPGPWAWW.", "..WWEPHPAWW..", "...HHHHHHH...",
            "....WWPWW....", ".....WPW.....", "......P......",
        ]]), face, 0, 15, 0))
        out.append(place("verge", module(key, [[row] for row in [
            "E.............A", ".E...........A.", "..E.........A..", "...E.......A...",
            "....E.....A....", ".....E...A.....", "......E.A......", ".......H.......",
        ]]), face, -1, 14, -1))
    roof = module(key, [[row] for row in [
        "<.............>", ".<...........>.", "..<.........>..", "...<.......>...",
        "....<.....>....", ".....<...>.....", "......<.>......", ".......R.......",
    ]])
    out.append(stamp("roof", roof, volume(top, -1, 15, -1, width = 15, height = 8, depth = 15),
        fit = "tile", labels = ["roof"]))
    out.append(place("chimney", chimney(key), room, 5, 18, 7))
    out.append(place("steps", module(key, [["SSS", "CCC"]]), room, 3, -1, -2, labels = ["entry"]))
    for x in [1, 6]:
        out.append(place("planter", module(key, [["XX"], ["YY"]]), room, x, 0, -1))
    for x in [2, 6]:
        out.append(fitting("entry_lamp", volume(room, x, 3, -1), "minecraft:lantern[hanging=true]"))
    out.append(place("hood", module(key, [["<R>"], [".R."]]), room, 3, 2, -1))
    style = {
        "bed": "minecraft:red_bed", "storage": "minecraft:barrel", "decoration": "minecraft:bookshelf",
        "table": "minecraft:spruce_fence", "tabletop": "minecraft:spruce_pressure_plate",
        "carpet": "minecraft:red_carpet", "lamp": "minecraft:lantern",
    }
    occupants = int(site.choice("occupants"))
    out += furniture(room.sized(height = 5), style, 2 if occupants == 4 else occupants)
    if occupants == 4:
        out.append(bed(volume(room, 1, 0, 4), style))
        out.append(bed(volume(room, 7, 0, 4), style))
    return out

def on_built(b):
    register_all(b)
