load("folkways_vanilla:materials.star", "ROOF_FAMILIES")
load("folkways_vanilla:house_kit.star", "volume")

# Drawings use entrance-to-back rows (local z increasing), bottom layer first.
# A dot leaves the existing cell alone. The engine's piece rows run the other way.
def module(key, layers):
    return piece(key = key, layers = [layer[::-1] for layer in layers])

def palette(site):
    tile = "minecraft:" + ROOF_FAMILIES[site.items("roof")[0]]
    wood = site.items("beam")[0]
    return {
        ".": None,
        "W": site.items("wall")[0],
        "B": site.items("base")[0],
        "F": site.items("floor")[0],
        "L": "minecraft:spruce_door[facing=north,half=lower]",
        "U": "minecraft:spruce_door[facing=north,half=upper]",
        "G": "minecraft:spruce_fence[east=true,west=true]",
        "M": "minecraft:oak_trapdoor[facing=north,open=true]",
        "m": "minecraft:oak_trapdoor[facing=east,open=true]",
        "g": "minecraft:spruce_fence[north=true,south=true]",
        "S": "minecraft:stone_brick_slab[type=bottom]",
        "T": "minecraft:stone_brick_slab[type=top]",
        "I": "minecraft:stone_brick_stairs[facing=north]",
        "i": "minecraft:stone_brick_stairs[facing=east]",
        "J": "minecraft:stone_brick_stairs[half=top,facing=north]",
        "R": site.items("roof")[0],
        "N": tile + "_stairs[facing=north]",
        "A": tile + "_stairs[facing=south]",
        "a": tile + "_stairs[half=top,facing=north]",
        "n": tile + "_stairs[half=top,facing=south]",
        "H": tile + "_slab[type=bottom]",
        "K": tile + "_slab[type=top]",
        "<": tile + "_stairs[facing=west]",
        ">": tile + "_stairs[facing=east]",
        "P": wood + "[axis=x]",
        "Q": wood.replace("stripped_", "").replace("_log", "_stairs") + "[half=top,facing=north]",
        "q": wood.replace("stripped_", "").replace("_log", "_stairs") + "[half=top,facing=south]",
    }

def place(role, shape, room, x, y, z, labels = []):
    return stamp(role, shape, volume(room, x, y, z, shape.width, shape.height, shape.depth), fit = "exact", labels = labels)

# The plain wall section is a vertical cross-section; repeat only along x.
def wall_section(key):
    return module(key, [["W"], ["W"], ["W"], ["W"], ["W"], ["W"]])

def window_bay(key):
    return module(key, [
        ["WWWW"],
        ["WWWW"],
        ["WMMW"],
        ["WMMW"],
        ["WWWW"],
        ["WWWW"],
    ])

def door_bay(key):
    return module(key, [
        [".SSS.", ".BBB.", ".BBB."],
        [".....", ".....", ".BLB."],
        [".....", ".....", ".BUB."],
        [".....", ".JJJ.", ".BBB."],
        [".....", "<HHH>", ".WWW."],
        [".....", ".....", ".WWW."],
        [".....", ".....", ".WWW."],
    ])

# Two columns: alternating projecting rafter ends, a continuous ceiling,
# and six hand-drawn courses. Tiling this section along x preserves the rhythm.
def roof_section(key):
    return module(key, [
        ["Q.", "PP", "FF", "FF", "FF", "FF", "FF", "FF", "FF", "FF", "FF", "FF", "FF", "PP", "q."],
        ["HH", "NR", "KR", "..", "..", "..", "..", "..", "..", "..", "..", "..", "KR", "AR", "HH"],
        ["..", "..", "..", "NR", "KR", "..", "..", "..", "..", "..", "KR", "AR", "..", "..", ".."],
        ["..", "..", "..", "..", "..", "NR", "..", "..", "..", "AR", "..", "..", "..", "..", ".."],
        ["..", "..", "..", "..", "..", "..", "NR", "..", "AR", "..", "..", "..", "..", "..", ".."],
        ["..", "..", "..", "..", "..", "..", "..", "RR", "..", "..", "..", "..", "..", "..", ".."],
    ])

# One continuous masonry plane, stepped in five three-cell runs.
# Each wall top has a single thin coping line with outward-facing ends.
def horse_end(key):
    return module(key, [
        ["...", ".W.", ".W.", ".W.", ".W.", ".W.", ".W.", ".W.", ".W.", ".W.", ".W.", ".W.", ".W.", ".W.", "..."],
        ["...", ".W.", ".W.", ".W.", ".W.", ".W.", ".W.", ".W.", ".W.", ".W.", ".W.", ".W.", ".W.", ".W.", "..."],
        ["...", ".W.", ".W.", ".W.", ".W.", ".W.", ".m.", ".m.", ".W.", ".W.", ".W.", ".W.", ".W.", ".W.", "..."],
        ["...", ".W.", ".W.", ".W.", ".W.", ".W.", ".m.", ".m.", ".W.", ".W.", ".W.", ".W.", ".W.", ".W.", "..."],
        ["...", ".W.", ".W.", ".W.", ".W.", ".W.", ".W.", ".W.", ".W.", ".W.", ".W.", ".W.", ".W.", ".W.", "..."],
        ["...", ".W.", ".W.", ".W.", ".W.", ".W.", ".W.", ".W.", ".W.", ".W.", ".W.", ".W.", ".W.", ".W.", "..."],
        [".W.", ".W.", ".W.", ".W.", ".W.", ".W.", ".W.", ".W.", ".W.", ".W.", ".W.", ".W.", ".W.", ".W.", ".W."],
        [".W.", ".W.", ".W.", ".W.", ".W.", ".W.", ".W.", ".W.", ".W.", ".W.", ".W.", ".W.", ".W.", ".W.", ".W."],
        [".a.", ".H.", ".H.", ".W.", ".W.", ".W.", ".W.", ".W.", ".W.", ".W.", ".W.", ".W.", ".H.", ".H.", ".n."],
        ["...", "...", "...", ".W.", ".W.", ".W.", ".W.", ".W.", ".W.", ".W.", ".W.", ".W.", "...", "...", "..."],
        ["...", "...", "...", ".a.", ".H.", ".H.", ".W.", ".W.", ".W.", ".H.", ".H.", ".n.", "...", "...", "..."],
        ["...", "...", "...", "...", "...", "...", ".W.", ".W.", ".W.", "...", "...", "...", "...", "...", "..."],
        ["...", "...", "...", "...", "...", "...", ".a.", ".H.", ".n.", "...", "...", "...", "...", "...", "..."],
    ])

# The lower storey of a tall end, before the roof-bearing end is stacked.
def lower_end(key):
    return module(key, [
        ["W", "W", "W", "W", "W", "W", "W", "W", "W", "W", "W", "W", "W"],
        ["W", "W", "W", "W", "W", "W", "W", "W", "W", "W", "W", "W", "W"],
        ["W", "W", "W", "W", "W", "m", "m", "W", "W", "W", "W", "W", "W"],
        ["W", "W", "W", "W", "W", "m", "m", "W", "W", "W", "W", "W", "W"],
        ["W", "W", "W", "W", "W", "W", "W", "W", "W", "W", "W", "W", "W"],
        ["W", "W", "W", "W", "W", "W", "W", "W", "W", "W", "W", "W", "W"],
    ])

def double_door_bay(key):
    return module(key, [
        ["SSSS", "BBBB", "BBBB"],
        ["....", "....", "BLlB"],
        ["....", "....", "BUuB"],
        ["....", "JJJJ", "BBBB"],
        ["....", "<HH>", "WWWW"],
        ["....", "....", "WWWW"],
        ["....", "....", "WWWW"],
    ])
