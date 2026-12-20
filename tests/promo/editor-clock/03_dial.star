accepts = ["zone"]
lang = {
    "en_us": {"title": "Four clock faces"},
    "zh_cn": {"title": "四面钟盘"},
    "zh_tw": {"title": "四面鐘盤"},
    "zh_hk": {"title": "四面鐘盤"},
}

def draw(site):
    cells = {}
    for x in range(-6, 7):
        for z in range(-6, 7):
            r, a = max(max(x, -x), max(z, -z)), min(max(x, -x), max(z, -z))
            if r <= 5:
                cells[point(x, 9, z)] = "minecraft:dark_oak_planks"
            if r == 5:
                for y in range(9):
                    tile = "minecraft:dark_oak_log" if a == 5 else "minecraft:red_terracotta"
                    cells[point(x, y, z)] = tile
            if r == 6:
                u = x if z == 6 else -x if z == -6 else -z if x == 6 else z
                for y in range(9):
                    d = a*a + (y-4)*(y-4)
                    if d <= 18:
                        tile = "minecraft:cut_copper" if d > 13 else "minecraft:smooth_sandstone"
                        if (a == 0 and y in [1, 7]) or (a == 3 and y == 4):
                            tile = "minecraft:gold_block"
                        if (u == 0 and y in [5, 6]) or (u in [1, 2] and y == 4):
                            tile = "minecraft:polished_blackstone"
                        if d == 0:
                            tile = "minecraft:gold_block"
                        cells[point(x, y, z)] = tile
                    if a == 5:
                        cells[point(x, y, z)] = "minecraft:gold_block" if y in [0, 8] else "minecraft:dark_oak_log"
    return [blocks("clock", cells)]
