accepts = ["zone"]
lang = {
    "en_us": {"title": "Timber gallery"},
    "zh_cn": {"title": "木梁回廊"},
    "zh_tw": {"title": "木樑迴廊"},
    "zh_hk": {"title": "木樑迴廊"},
}

def draw(site):
    cells = {}
    for x in range(-7, 8):
        for z in range(-7, 8):
            r, a = max(max(x, -x), max(z, -z)), min(max(x, -x), max(z, -z))
            if r + a > 12:
                continue
            if r <= 6:
                cells[point(x, 5, z)] = "minecraft:dark_oak_planks" if r == 6 else "minecraft:spruce_planks"
            if r == 5:
                for y in range(5):
                    tile = "minecraft:smooth_sandstone"
                    if a in [0, 4, 5] or y in [0, 4]:
                        tile = "minecraft:dark_oak_log" if a in [0, 4, 5] else "minecraft:spruce_planks"
                    elif a == 2 or (a in [1, 3] and y < 3):
                        tile = "minecraft:honeycomb_block" if y == 1 else "minecraft:ochre_froglight"
                    cells[point(x, y, z)] = tile
            if r == 6 and a in [0, 4]:
                for y in range(5):
                    cells[point(x, y, z)] = "minecraft:stripped_spruce_log" if y in [1, 2, 3] else "minecraft:cut_copper"
            if r == 7:
                cells[point(x, 0, z)] = "minecraft:dark_oak_fence[east=true,west=true]" if max(z, -z) == 7 else "minecraft:dark_oak_fence[north=true,south=true]"
                cells[point(x, 5, z)] = "minecraft:weathered_cut_copper_slab[type=top]"
                if a in [0, 4]:
                    cells[point(x, 4, z)] = "minecraft:lantern[hanging=true]"
    return [blocks("gallery", cells)]
