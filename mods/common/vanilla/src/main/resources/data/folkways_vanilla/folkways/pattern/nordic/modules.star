load("folkways_vanilla:materials.star", "ROOF_FAMILIES")
load("folkways_vanilla:house_kit.star", "volume")

# Entrance-to-back rows, bottom layer first.
def module(key, layers):
    return piece(key = key, layers = [layer[::-1] for layer in layers])

def palette(site):
    tile = "minecraft:" + ROOF_FAMILIES[site.items("roof")[0]]
    wall = site.items("wall")[0]
    beam = site.items("beam")[0]
    return {
        ".": None,
        "B": site.items("base")[0],
        "b": "minecraft:cobblestone",
        "F": site.items("floor")[0],
        "W": wall + "[axis=x]",
        "P": beam + "[axis=y]",
        "E": beam + "[axis=z]",
        "X": beam + "[axis=x]",
        "L": "minecraft:spruce_door[facing=north,half=lower]",
        "U": "minecraft:spruce_door[facing=north,half=upper]",
        "G": "minecraft:glass_pane[east=true,west=true]",
        "S": "minecraft:cobblestone_stairs[facing=north]",
        "T": "minecraft:spruce_slab[type=bottom]",
        "t": "minecraft:spruce_slab[type=top]",
        "A": "minecraft:spruce_planks",
        "l": "minecraft:spruce_fence[east=true]",
        "u": "minecraft:spruce_fence[west=true]",
        "R": site.items("roof")[0],
        "<": tile + "_stairs[facing=east]",
        ">": tile + "_stairs[facing=west]",
        "a": "minecraft:spruce_stairs[facing=east]",
        "c": "minecraft:spruce_stairs[facing=west]",
        "q": "minecraft:spruce_stairs[facing=east,half=top]",
        "r": "minecraft:spruce_stairs[facing=west,half=top]",
        "H": "minecraft:spruce_fence[east=true,west=true]",
        "h": "minecraft:spruce_fence[north=true,south=true]",
        "I": "minecraft:spruce_fence",
        "J": "minecraft:lantern[hanging=true]",
        "K": "minecraft:spruce_log[axis=z]",
    }

def place(role, shape, room, x, y, z, labels = []):
    return stamp(role, shape, volume(room, x, y, z, shape.width, shape.height, shape.depth), fit = "exact", labels = labels)

def wall_section(key):
    return module(key, [["W"], ["W"], ["W"], ["W"]])

def window_bay(key):
    return module(key, [
        [".tt..", "PWWWP"],
        [".....", "PGGWP"],
        [".....", "PWWWP"],
        [".....", "PWWWP"],
    ])

# The roof cross-section is extruded along the long axis, not scaled.
def roof_section(key):
    return module(key, [
        ["<FFFFFFFFFFF>"],
        [".<.........>."],
        ["..<.......>.."],
        ["...<.....>..."],
        ["....<...>...."],
        [".....<.>....."],
        ["......R......"],
        ["......h......"],
    ])

def gable(key):
    return module(key, [
        ["PWWWWLWWWWP"],
        ["PWWWWUWWWWP"],
        ["PWWWWWWWWWP"],
        ["PXXXXXXXXXP"],
        ["PPPPPPPPPPP"],
        [".PPPPPPPPP."],
        ["..PPPPPPP.."],
        ["...PPPPP..."],
        ["....PPP...."],
        [".....P....."],
    ])

def rear_gable(key):
    return module(key, [
        ["PWWWWWWWWWP"],
        ["PWWGGWGGWWP"],
        ["PWWWWWWWWWP"],
        ["PXXXXXXXXXP"],
        ["PPPPPPPPPPP"],
        [".PPPPPPPPP."],
        ["..PPPPPPP.."],
        ["...PPPPP..."],
        ["....PPP...."],
        [".....P....."],
    ])

# Carved bargeboard ends, extending the roof slopes above the ridge.
def finial(key):
    return module(key, [
        ["...E..."],
        ["..aXc.."],
        [".aA.Ac."],
        [".q...r."],
    ])

def porch(key):
    return module(key, [
        ["BSSSB", "BBBBB", "BBBBB"],
        ["b...b", ".....", "....."],
        ["I...I", ".....", "....."],
        ["I...I", ".....", "....."],
        ["a.J.c", "a...c", "a...c"],
        [".aRc.", ".aRc.", ".aRc."],
        ["..T..", "..T..", "..T.."],
    ])

def woodpile(key):
    return module(key, [
        [".....", "BBBBB"],
        [".....", "IKKKI"],
        [".....", "IKKKI"],
        ["TTTTT", "TTTTT"],
    ])

def roof_end(key):
    return module(key, [
        ["<ERRRRRRRRRE>"],
        [".<.........>."],
        ["..<.......>.."],
        ["...<.....>..."],
        ["....<...>...."],
        [".....<.>....."],
        ["......R......"],
        ["......h......"],
    ])

def side_lamp(key):
    return module(key, [
        ["J"],
        ["R"],
    ])

# Moss is interspersed with ordinary stones rather than a uniform green stripe.
def foundation(key):
    return module(key, [[
        "bBbBBbbBbBb",
        "BFFFFFFFFFb",
        "bFFFFFFFFFB",
        "bFFFFFFFFFb",
        "BFFFFFFFFFB",
        "BFFFFFFFFFb",
        "bFFFFFFFFFb",
        "BFFFFFFFFFB",
        "bFFFFFFFFFb",
        "bFFFFFFFFFB",
        "BFFFFFFFFFb",
        "bFFFFFFFFFb",
        "BFFFFFFFFFB",
        "BFFFFFFFFFb",
        "bFFFFFFFFFB",
        "bFFFFFFFFFb",
        "BFFFFFFFFFb",
        "bFFFFFFFFFB",
        "BbBBbBbBbbB",
    ]])
