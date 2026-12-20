accepts = ["zone"]
lang = {
    "en_us": {"title": "Stone arcade"},
    "zh_cn": {"title": "石拱底座"},
    "zh_tw": {"title": "石拱基座"},
    "zh_hk": {"title": "石拱基座"},
}

def draw(site):
    cells = {}
    for x in range(-8, 9):
        for z in range(-8, 9):
            r, a = max(max(x, -x), max(z, -z)), min(max(x, -x), max(z, -z))
            if r + a > 14:
                continue
            cells[point(x, 0, z)] = "minecraft:polished_andesite" if r == 8 else "minecraft:stone_bricks"
            if r <= 7:
                cells[point(x, 6, z)] = "minecraft:deepslate_tiles" if r == 7 else "minecraft:spruce_planks"
            if r <= 6 and r + a < 12:
                cells[point(x, 5, z)] = "minecraft:tuff_bricks"
            if r in [5, 6] and a < 6:
                for y in range(1, 5):
                    if a >= 3 or (y == 4 and a == 2):
                        cells[point(x, y, z)] = "minecraft:chiseled_stone_bricks" if y == 1 else "minecraft:stone_bricks"
            if r == 7 and a in [3, 5]:
                for y in range(1, 6):
                    cells[point(x, y, z)] = "minecraft:polished_andesite" if y in [1, 5] else "minecraft:tuff_bricks"
            if r == 7 and a == 4:
                cells[point(x, 3, z)] = "minecraft:lantern"
                cells[point(x, 2, z)] = "minecraft:polished_andesite_slab[type=top]"
            if r == 8 and a in [3, 5]:
                cells[point(x, 1, z)] = "minecraft:stone_brick_slab"
    return [blocks("arcade", cells)]
