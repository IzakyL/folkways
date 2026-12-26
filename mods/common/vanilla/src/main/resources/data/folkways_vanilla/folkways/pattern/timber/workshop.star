load("@folkways//building", "register_all", "label_box")
load("folkways_vanilla:house_kit.star", "volume", "fitting", "strip")
load("folkways_vanilla:materials.star", "LOGS", "MASONRY", "PLANKS", "ROOFING", "offer")
load("folkways_vanilla:timber/modules.star", "palette", "place", "public_entrance", "stone_wall",
    "side_wall", "low_gable", "roof_section", "verge", "chimney", "smithy_canopy", "module")

accepts = ["zone"]
knobs = [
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
        "title": "Half-timbered smithy",
        "wall": "Plaster infill", "roof": "Roof tiles", "beam": "Timber", "base": "Foundation", "floor": "Floor",
        "error.workshop.size": "Mark a zone at least 19 by 13 blocks",
        "error.material": "Choose material for %s",
    },
    "zh_cn": {
        "title": "木筋铁匠铺",
        "wall": "灰泥墙", "roof": "瓦面", "beam": "梁柱", "base": "基座", "floor": "地板",
        "error.workshop.size": "请标记至少 19 × 13 格的区域",
        "error.material": "请为%s选择材料",
    },
    "zh_hk": {
        "title": "木筋鐵匠舖",
        "wall": "灰泥牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.workshop.size": "請標記至少 19 × 13 格的區域",
        "error.material": "請為%s選擇材料",
    },
    "zh_tw": {
        "title": "木筋鐵匠舖",
        "wall": "灰泥牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.workshop.size": "請標記至少 19 × 13 格的區域",
        "error.material": "請為%s選擇材料",
    },
}

def draw(site):
    zone = site.zone
    if zone.width < 19 or zone.depth < 13:
        reject("error.workshop.size")
    for name in ["wall", "roof", "beam", "base", "floor"]:
        if not site.items(name):
            reject("error.material", translated(name))
    room = site.settle(zone.sized(width = 19, depth = 13, height = 1,
        anchor = "center", parity = "world_low").sized(width = 13), at = "median", offset = 1)
    key = palette(site)
    base = room.at(y = -1)
    out = [clear("interior", room.sized(height = 19)), part("base", base, site.items("base"))]
    below = fill_below(base)
    if below != None:
        out.append(part("footing", below, site.items("base")))
    out.append(part("floor", volume(room, 1, -1, 1, width = 11, depth = 11), site.items("floor")))
    out.append(place("entrance", public_entrance(key), room, 0, -1, -2))
    for turn in [1, 2, 3]:
        face = room.rotate(turn)
        out.append(place("stone_wall", stone_wall(key) if turn == 2 else side_wall(key), face, 0, 0, 0))
    for turn in [0, 2]:
        face = room.rotate(turn)
        out.append(place("gable", low_gable(key), face, -1, 4, 0))
        out.append(place("verge", verge(key), face, -2, 3, -1))
    out.append(part("ceiling", volume(room, 0, 4, 0, width = 13, depth = 13), site.items("floor")))
    out.append(stamp("roof", roof_section(key), volume(room, -2, 4, -2, width = 17, height = 9, depth = 17),
        fit = "tile", labels = ["roof"]))
    out.append(place("chimney", chimney(key), room, 9, 8, 9))
    for x, block in [(2, "crafting_table"), (4, "blast_furnace[facing=south]"), (6, "anvil"),
        (8, "smithing_table"), (10, "barrel")]:
        out.append(fitting("workstation", volume(room, x, 0, 10), "minecraft:" + block))
    out.append(fitting("storage", volume(room, 10, 0, 8), "minecraft:barrel"))
    for z in [2, 5, 8, 11]:
        for x in [2, 5, 8, 11]:
            out.append(fitting("lamp", volume(room, x, 3, z), "minecraft:lantern[hanging=true]"))
    for z in [1, 6, 11]:
        out.append(fitting("wall_lamp", volume(room, 1, 1, z), "minecraft:wall_torch[facing=east]"))
        out.append(fitting("wall_lamp", volume(room, 11, 1, z), "minecraft:wall_torch[facing=west]"))
    for x in [4, 8]:
        out.append(fitting("entry_lamp", volume(room, x, 2, 1), "minecraft:wall_torch[facing=south]"))
    out.append(part("shelter_floor", volume(room, 13, -1, 1, width = 5, depth = 11), site.items("base")))
    out.append(stamp("shelter_roof", smithy_canopy(key),
        volume(room, 13, 3, 0, width = 5, height = 3, depth = 13), fit = "tile", labels = ["roof"]))
    for z in [1, 11]:
        out.append(place("shelter_post", module(key, [["C"], ["P"], ["P"], ["H"]]), room, 17, 0, z))
    out.append(strip("shelter_beam", volume(room, 17, 3, 1, depth = 11), key["P"].replace("axis=y", "axis=z")))
    out.append(fitting("shelter_anvil", volume(room, 15, 0, 3), "minecraft:anvil"))
    out.append(fitting("shelter_forge", volume(room, 13, 0, 6), "minecraft:blast_furnace[facing=east]"))
    out.append(place("shelter_brace", module(key, [["Q"], ["X"]]), room, 16, 2, 1))
    out.append(place("shelter_brace", module(key, [["Q"], ["X"]]), room, 16, 2, 11))
    out.append(fitting("shelter_barrel", volume(room, 15, 0, 9), "minecraft:barrel"))
    out.append(fitting("shelter_lamp", volume(room, 17, 2, 6), "minecraft:lantern[hanging=true]"))
    return out

def on_built(b):
    register_all(b)
