load("folkways_vanilla:house_kit.star", "volume")
load("folkways_vanilla:materials.star", "ROOF_FAMILIES")

# Rows follow the approach toward the back; layers run from bottom to top.
def module(key, layers):
    return piece(key = key, layers = [layer[::-1] for layer in layers])

def palette(site, exterior_only = False):
    stone = site.items("stone")[0]
    tile = "minecraft:" + ROOF_FAMILIES[site.items("roof")[0]]
    wood = site.items("beam")[0]
    return {
        ".": None,
        "W": "minecraft:smooth_quartz" if exterior_only else site.items("wall")[0],
        "S": stone,
        "B": site.items("roof")[0],
        "F": "minecraft:spruce_planks" if exterior_only else site.items("floor")[0],
        "C": stone + "_slab[type=bottom]",
        "X": "minecraft:cut_" + stone.replace("minecraft:", "").replace("smooth_", ""),
        "N": stone + "_stairs[facing=north]",
        "<": stone + "_stairs[facing=east,half=top]",
        ">": stone + "_stairs[facing=west,half=top]",
        "T": tile + "_stairs[facing=north]",
        "H": tile + "_slab[type=bottom]",
        "L": "minecraft:spruce_door[facing=north,half=lower]",
        "U": "minecraft:spruce_door[facing=north,half=upper]",
        "G": "minecraft:spruce_fence[east=true,west=true]",
        "M": "minecraft:oak_trapdoor[facing=south,open=true]",
        "P": wood + "[axis=x]",
        "Q": wood + "[axis=z]",
        "o": wood.replace("stripped_", "").replace("_log", "_slab") + "[type=top]",
        "q": wood.replace("stripped_", "").replace("_log", "_stairs") + "[half=top,facing=north]",
        "I": wood + "[axis=y]",
        "p": "minecraft:spruce_fence[east=true,west=true]",
        "r": "minecraft:spruce_fence[north=true,south=true]",
        "A": "minecraft:lantern[hanging=true]",
        "D": "minecraft:decorated_pot",
        "E": "minecraft:spruce_fence",
        "V": "minecraft:spruce_planks",
        "a": "minecraft:lantern",
    }

def place(role, shape, room, x, y, z, labels = []):
    return stamp(role, shape, volume(room, x, y, z, shape.width, shape.height, shape.depth), fit = "exact",
        labels = labels)

def wall_section(key):
    return module(key, [["B"], ["W"], ["W"], ["W"]])

def window_bay(key):
    return module(key, [
        [".CC.", "BBBB"],
        ["M..M", "WGGW"],
        ["M..M", "WGGW"],
        [".CC.", "WWWW"],
    ])

def entrance(key):
    return module(key, [
        ["NNN", "SSS", "BBB"],
        ["...", "S.S", "WLW"],
        ["...", "S.S", "WUW"],
        ["...", "<A>", "WWW"],
        ["...", ".S.", "..."],
    ])

def upper_door(key):
    return module(key, [["WLW"], ["WUW"], ["WWW"], ["WWW"]])

# A two-opening arcade with three masonry piers and inverted stair springers.
def arcade(key):
    return module(key, [
        ["SSSSSSS", "SSSSSSS", "SSSSSSS", "SSSSSSS"],
        ["XGGXGGX", "S.....S", "S.....S", "S.....S"],
        ["S..S..S", ".......", ".......", "......."],
        ["S><S><S", ".......", ".......", "......."],
        ["SSSSSSS", ".......", ".......", "......."],
    ])

# A low lean-to: two slab-height rises and a continuous underlay.
def arcade_roof(key):
    return module(key, [
        ["q.", "..", "..", "..", ".."],
        ["PP", "..", "..", "..", ".."],
        ["HH", "BB", "BB", "BB", "BB"],
        ["..", "..", "..", "HH", "TT"],
    ])

# Fixed railing runs, with raised carved piers and a lower slab coping.
def rail_short(key):
    return module(key, [["XGGGGX"], ["CCCCCC"]])

def rail_front(key):
    return module(key, [["XGGXGGX"], ["CCCCCCC"]])

def rail_long(key):
    return module(key, [["XGGXGGGXGGX"], ["CCCCCCCCCCC"]])

def rail_stair(key):
    return module(key, [["XGGX..XGGGX"], ["CCCC..CCCCC"]])

# Six ascending treads, a solid support and an outside stepped balustrade.
def outside_stair(key):
    return module(key, [
        ["NNS", "SSS", "SSS", "SSS", "SSS", "SSS", "SSS"],
        ["..C", "NNS", "SSS", "SSS", "SSS", "SSS", "SSS"],
        ["...", "..C", "NNS", "SSS", "SSS", "SSS", "SSS"],
        ["...", "...", "..C", "NNS", "SSS", "SSS", "SSS"],
        ["...", "...", "...", "..C", "NNS", "SSS", "SSS"],
        ["...", "...", "...", "...", "..C", "NNS", "SSS"],
        ["...", "...", "...", "...", "...", "..C", "..S"],
        ["...", "...", "...", "...", "...", "...", "..C"],
    ])

def pergola(key):
    return module(key, [
        ["I.....I", ".......", ".......", ".......", "I.....I"],
        ["I.....I", ".......", ".......", ".......", "I.....I"],
        ["I.....I", ".......", ".......", ".......", "I.....I"],
        ["ppppppp", ".......", ".......", ".......", "ppppppp"],
        ["r.r.r.r", "r.r.r.r", "r.r.r.r", "r.r.r.r", "r.r.r.r"],
    ])

def upper_front(key):
    return module(key, [
        ["......", "WWWWWW"],
        [".M..M.", "WWGGWW"],
        [".M..M.", "WWGGWW"],
        ["..CC..", "WWWWWW"],
    ])

# A small terrace seating area, with a central lantern and terracotta pots.
def terrace_seating(key):
    return module(key, [
        ["D...D", "..E..", "....."],
        [".....", "..V..", "....."],
        [".....", "..a..", "....."],
    ])

def arcade_seating(key):
    return module(key, [
        ["D...D", "..V.."],
        [".....", "..a.."],
    ])

# Open centre for ingress; the low side rails leave two display bays.
def market_arcade(key):
    return module(key, [
        ["SSSSSSSSSSS", "SSSSSSSSSSS", "SSSSSSSSSSS", "SSSSSSSSSSS"],
        ["XGGX...XGGX", "S.........S", "S.........S", "S.........S"],
        ["S..S...S..S", "...........", "...........", "..........."],
        ["S><S>.<S><S", "...........", "...........", "..........."],
        ["SSSSSSSSSSS", "...........", "...........", "..........."],
    ])

def market_roof(key):
    return module(key, [
        ["q.", "..", "..", "..", ".."],
        ["oo", "..", "..", "..", ".."],
        ["HH", "BB", "BB", "BB", "BB"],
        ["..", "..", "..", "HH", "TT"],
    ])
