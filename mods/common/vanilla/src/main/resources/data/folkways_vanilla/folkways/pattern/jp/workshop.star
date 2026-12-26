load("@folkways//building", "register_all", "label_box")
load("folkways_vanilla:house_kit.star", "volume", "fitting")
load("folkways_vanilla:materials.star", "LOGS", "MASONRY", "PLANKS", "ROOFING", "offer")
load("folkways_vanilla:jp/modules.star", "palette", "place", "window_wall",
    "veranda", "roof_section", "gable_end", "rafter_section", "window_hood", "module")

accepts = ["zone"]
knobs = [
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
        "title": "Japanese workshop",
        "wall": "White walls", "roof": "Roof tiles", "beam": "Timber", "base": "Foundation", "floor": "Floor",
        "error.workshop.size": "Mark a zone at least 13 by 13 blocks",
        "error.material": "Choose material for %s",
    },
    "zh_cn": {
        "title": "日式作坊",
        "wall": "粉墙", "roof": "瓦面", "beam": "梁柱", "base": "基座", "floor": "地板",
        "error.workshop.size": "请标记至少 13 × 13 格的区域",
        "error.material": "请为%s选择材料",
    },
    "zh_hk": {
        "title": "日式工場",
        "wall": "粉牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.workshop.size": "請標記至少 13 × 13 格的區域",
        "error.material": "請為%s選擇材料",
    },
    "zh_tw": {
        "title": "日式工坊",
        "wall": "粉牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.workshop.size": "請標記至少 13 × 13 格的區域",
        "error.material": "請為%s選擇材料",
    },
}

def draw(site):
    zone = site.zone
    if zone.width < 13 or zone.depth < 13:
        reject("error.workshop.size")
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
    out.append(part("floor", volume(room, 1, -1, 1, width = 11, depth = 11), site.items("floor")))
    key.update({
        "L": "minecraft:spruce_door[facing=north,half=lower,hinge=left,open=true]",
        "U": "minecraft:spruce_door[facing=north,half=upper,hinge=left,open=true]",
        "l": "minecraft:spruce_door[facing=north,half=lower,hinge=right,open=true]",
        "u": "minecraft:spruce_door[facing=north,half=upper,hinge=right,open=true]",
    })
    out.append(place("front", module(key, [
        ["PXXXXPLlLlPXP"],
        ["PggggPUuUuPgP"],
        ["PggggPXXXXPgP"],
        ["XXXXXXXXXXXXX"],
    ]), room, 0, 0, 0))
    for turn in [1, 2, 3]:
        out.append(place("wall", window_wall(key), room.rotate(turn), 0, 0, 0))
    for turn in [1, 3]:
        out.append(place("window_hood", window_hood(key), room.rotate(turn), 0, 3, -1))
    out.append(place("engawa", veranda(key), room, 0, -2, -4))
    out.append(place("wide_steps", module(key, [
        ["SSSS", "BBBB"], ["....", "SSSS"],
    ]), room, 6, -2, -4))
    out.append(place("awning", module(key, [["CCCCCCC"]]), room, 5, 3, -2))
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
    for x, block in [(2, "crafting_table"), (4, "furnace[facing=south]"),
        (8, "stonecutter"), (10, "barrel")]:
        out.append(fitting("workstation", volume(room, x, 0, 10), "minecraft:" + block))
    out.append(fitting("workstation", volume(room, 7, 0, 5), "minecraft:anvil"))
    out.append(fitting("storage", volume(room, 10, 0, 8), "minecraft:barrel"))
    return out

def on_built(b):
    register_all(b)
