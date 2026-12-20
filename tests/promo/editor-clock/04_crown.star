accepts = ["zone"]
lang = {
    "en_us": {"title": "Copper spire"},
    "zh_cn": {"title": "铜瓦尖顶"},
    "zh_tw": {"title": "銅瓦尖頂"},
    "zh_hk": {"title": "銅瓦尖頂"},
}

def draw(site):
    cells = {}
    for y, radius in enumerate([7, 6, 5, 4, 4, 3, 3, 2, 2, 1]):
        for x in range(-radius, radius + 1):
            for z in range(-radius, radius + 1):
                r, a = max(max(x, -x), max(z, -z)), min(max(x, -x), max(z, -z))
                if r < radius - 1:
                    continue
                tile = "minecraft:oxidized_cut_copper" if y % 3 else "minecraft:weathered_cut_copper"
                if y == 0:
                    tile = "minecraft:deepslate_tiles"
                if r == a:
                    tile = "minecraft:cut_copper"
                cells[point(x, y, z)] = tile
    for y, tile in enumerate(["gold_block", "dark_oak_fence", "gold_block", "lightning_rod"]):
        cells[point(0, y + 10, 0)] = "minecraft:" + tile
    return [blocks("spire", cells)]
