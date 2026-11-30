load("@folkways//building", "register_all", "label_box")
load("folkways_vanilla:house_kit.star", "volume", "fitting")
load("folkways_vanilla:materials.star", "LOGS", "MASONRY", "PLANKS", "ROOFING", "offer")
load("folkways_vanilla:nordic/modules.star", "palette", "place", "module")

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
        "title": "Nordic raised granary",
        "wall": "Log walls", "roof": "Roof tiles", "beam": "Timber", "base": "Foundation", "floor": "Floor",
        "error.granary.size": "Mark a zone at least 13 by 15 blocks",
        "error.material": "Choose material for %s",
    },
    "zh_cn": {
        "title": "北地高脚粮仓",
        "wall": "原木墙", "roof": "瓦面", "beam": "梁柱", "base": "基座", "floor": "地板",
        "error.granary.size": "请标记至少 13 × 15 格的区域",
        "error.material": "请为%s选择材料",
    },
    "zh_hk": {
        "title": "北地高腳糧倉",
        "wall": "原木牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.granary.size": "請標記至少 13 × 15 格的區域",
        "error.material": "請為%s選擇材料",
    },
    "zh_tw": {
        "title": "北地高腳糧倉",
        "wall": "原木牆", "roof": "瓦面", "beam": "樑柱", "base": "基座", "floor": "地板",
        "error.granary.size": "請標記至少 13 × 15 格的區域",
        "error.material": "請為%s選擇材料",
    },
}

def draw(site):
    zone = site.zone
    if zone.width < 13 or zone.depth < 15:
        reject("error.granary.size")
    for slot in ["wall", "roof", "beam", "base", "floor"]:
        if not site.items(slot):
            reject("error.material", translated(slot))
    plot = site.settle(zone.sized(width = 13, depth = 15, height = 1,
        anchor = "center", parity = "world_low"), at = "median", offset = 1)
    room = volume(plot, 1, 3, 4, 11, 1, 11)
    key = palette(site)
    key["g"] = "minecraft:iron_bars[east=true,west=true]"
    key["s"] = "minecraft:spruce_stairs[facing=north]"
    out = [clear("interior", plot.sized(height = 16))]
    # Independent stone shoes and timber stilts leave the underside open.
    for x in [1, 5, 9]:
        for z in [1, 5, 9]:
            foot = volume(room, x, -4, z)
            out.append(part("shoe", foot, site.items("base")))
            below = fill_below(foot)
            if below != None:
                out.append(part("footing", below, site.items("base")))
            out.append(place("pile", module(key, [["P"], ["B"]]), room, x, -3, z))
    out.append(part("deck", room.at(y = -1), site.items("floor")))
    for x in [1, 5, 9]:
        out.append(part("sill_beam", volume(room, x, -1, 0, depth = 11), site.items("beam"), orient = "z"))
    for turn in range(4):
        face = room.rotate(turn)
        rows = [
            "PWWWWPWWWWP", "PWWWWPWWWWP", "PWggWPWggWP", "PXXXXXXXXXP",
        ]
        if turn == 0:
            rows = [
                "PWWWPLPWWWP", "PWWWPUPWWWP", "PWggWPWggWP", "PXXXXXXXXXP",
            ]
        out.append(place("wall", module(key, [[row] for row in rows]), face, 0, 0, 0))
    out.append(part("ceiling", room.at(y = 4), site.items("floor")))
    for turn in [0, 2]:
        out.append(place("gable", module(key, [
            ["PPPPPPPPPPP"], [".PPPPPPPPP."], ["..PPPPPPP.."],
            ["...PPPPP..."], ["....PPP...."], [".....P....."],
        ]), room.rotate(turn), 0, 4, 0))
    out.append(stamp("roof", module(key, [
        ["<FFFFFFFFFFF>"], [".<.........>."], ["..<.......>.."],
        ["...<.....>..."], ["....<...>...."], [".....<.>....."], ["......R......"],
    ]), volume(room, -1, 4, -1, 13, 7, 13), fit = "tile", labels = ["roof"]))
    # The stairs rise from grade to a broad landing clear of the doorway.
    out.append(place("stairs", module(key, [
        ["sss", "BBB", "BBB", "BBB"],
        ["...", "sss", "BBB", "BBB"],
        ["...", "...", "sss", "BBB"],
        ["...", "...", "...", "sss"],
    ]), room, 4, -4, -4))
    stair_base = volume(room, 4, -4, -4, width = 3, depth = 4)
    below = fill_below(stair_base)
    if below != None:
        out.append(part("step_support", below, site.items("base")))
    for x in [2, 8]:
        out.append(fitting("entry_lamp", volume(room, x, 1, -1), "minecraft:lantern[hanging=true]"))
        out.append(fitting("lamp_bracket", volume(room, x, 2, -1), key["E"]))
    for z in [1, 3, 5, 7, 9]:
        for x in [2, 4, 6, 8]:
            block = "barrel" if x in [2, 8] else ("chest[facing=east]" if x == 4 else "chest[facing=west]")
            out.append(fitting("stock", volume(room, x, 0, z), "minecraft:" + block))
    for x in [2, 5, 8]:
        for z in [2, 5, 8]:
            out.append(fitting("lamp", volume(room, x, 3, z), "minecraft:lantern[hanging=true]"))
    return out

def on_built(b):
    register_all(b)
