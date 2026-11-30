load("@folkways//building", "register_all", "label_box")
load("folkways_vanilla:materials.star", "MASONRY", "offer")
load("folkways_vanilla:jp/modules.star", "module", "place")

accepts = ["zone"]
footprint = footprint(width = (11, 48), depth = (11, 48), front = "street")
knobs = [
    items("stone", offer(["minecraft:stone_bricks"], MASONRY),
        default = ["minecraft:stone_bricks"], icon = "minecraft:stone_bricks"),
]
lang = {
    "en_us": {"title": "Japanese lantern and water basin", "stone": "Stone",
        "error.size": "Mark a zone at least 7 by 7 blocks", "error.material": "Choose stone"},
    "zh_cn": {"title": "日式石灯笼手水钵", "stone": "石材",
        "error.size": "请标记至少 7 × 7 格的区域", "error.material": "请选择石材"},
    "zh_hk": {"title": "日式石燈籠手水鉢", "stone": "石材",
        "error.size": "請標記至少 7 × 7 格的區域", "error.material": "請選擇石材"},
    "zh_tw": {"title": "日式石燈籠手水鉢", "stone": "石材",
        "error.size": "請標記至少 7 × 7 格的區域", "error.material": "請選擇石材"},
}

def draw(site):
    zone = site.zone
    if zone.width < 7 or zone.depth < 7:
        reject("error.size")
    if not site.items("stone"):
        reject("error.material")
    room = site.settle(zone.sized(width = 7, depth = 7, height = 1,
        anchor = "center", parity = "world_low"), at = "median", offset = 0)
    key = {
        ".": None, "B": site.items("stone")[0],
        "G": "minecraft:gravel", "M": "minecraft:mossy_cobblestone",
        "H": "minecraft:stone_brick_slab[type=bottom]",
        "C": "minecraft:chiseled_stone_bricks",
        "P": "minecraft:stone_brick_wall",
        "I": "minecraft:glowstone",
        "V": "minecraft:water",
        "Q": "minecraft:bamboo_fence", "A": "minecraft:bamboo_slab[type=bottom]",
        "E": "minecraft:flowering_azalea",
    }
    return [
        clear("site", room.sized(height = 6)),
        place("garden", module(key, [
            ["..GGG..", ".GGGGG.", "GGGGGGG", "GBBBBBG", "GBBBBBG", ".GGGGG.", "..GGG.."],
            [".......", ".E.....", "..MBB..", "..BVB..", "..BBM..", ".....M.", "....E.."],
            [".......", ".......", ".......", "....Q..", ".......", ".....P.", "......."],
            [".......", ".......", ".......", "...AA..", ".......", ".....B.", "......."],
            [".......", ".......", ".......", ".......", ".......", ".....I.", "......."],
            [".......", ".......", ".......", ".......", "....HHH", "....HBH", "....HHH"],
            [".......", ".......", ".......", ".......", ".......", ".....H.", "......."],
        ]), room, 0, -1, 0, labels = ["entry"]),
    ]

def on_built(b):
    register_all(b)
