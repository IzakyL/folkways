load("folkways_vanilla:materials.star", "ROOF_FAMILIES")
load("folkways_vanilla:house_kit.star", "volume")

# Layers from bottom to top; rows from entrance to back.
def module(key, layers):
    return piece(key = key, layers = [layer[::-1] for layer in layers])

def palette(site):
    tile = "minecraft:" + ROOF_FAMILIES[site.items("roof")[0]]
    wood = site.items("beam")[0]
    stair = wood.replace("stripped_", "").replace("_log", "_stairs")
    return {
        ".": None,
        "B": site.items("base")[0],
        "C": "minecraft:stone_bricks",
        "W": site.items("wall")[0],
        "F": site.items("floor")[0],
        "X": wood.replace("stripped_", "").replace("_log", "_planks"),
        "Y": "minecraft:potted_poppy",
        "P": wood + "[axis=y]",
        "H": wood + "[axis=x]",
        "Q": stair + "[half=top,facing=north]",
        "E": stair + "[facing=east]",
        "A": stair + "[facing=west]",
        "G": "minecraft:glass_pane[east=true,west=true]",
        "g": "minecraft:glass_pane[north=true,south=true]",
        "L": "minecraft:dark_oak_door[facing=north,half=lower]",
        "U": "minecraft:dark_oak_door[facing=north,half=upper]",
        "S": "minecraft:stone_brick_stairs[facing=north]",
        "K": "minecraft:dark_oak_trapdoor[facing=north,open=true]",
        "N": "minecraft:lantern[hanging=true]",
        "R": site.items("roof")[0],
        "<": tile + "_stairs[facing=east]",
        ">": tile + "_stairs[facing=west]",
        "j": stair + "[facing=north]",
        "k": stair + "[facing=south]",
        "t": tile + "_stairs[facing=north]",
        "s": tile + "_stairs[facing=south]",
        "D": "minecraft:bricks",
        "M": "minecraft:stone_brick_slab[type=bottom]",
    }

def place(role, shape, room, x, y, z, labels = []):
    return stamp(role, shape, volume(room, x, y, z, shape.width, shape.height, shape.depth), fit = "exact",
        labels = labels)

# Ground-floor façade and its recessed stone-framed entrance.
def entrance(key):
    return module(key, [
        [".....SSS.....", ".....CCC.....", "............."],
        [".............", ".............", "CBBBBCLCBBBBC"],
        [".............", ".K..K...K..K.", "CBGGBCUCBGGBC"],
        [".............", ".K..KN.NK..K.", "CBGGBCHCBGGBC"],
        [".............", "Q...QH.HQ...Q", "CBCCBHHHBCCBC"],
    ])

def stone_wall(key):
    return module(key, [
        ["CBBBBBBBBBBBC"],
        ["CBBGGBBGGBBBC"],
        ["CBBGGBBGGBBBC"],
        ["CBBCCBBCCBBBC"],
    ])

# The long stone wall has one central window.
def side_wall(key):
    return module(key, [
        ["CBBBBBBBBBBBC"],
        ["CBBBBBGGBBBBC"],
        ["CBBBBBGGBBBBC"],
        ["CBBBBBCCBBBBC"],
    ])

# The upper floor's long walls repeat this five-cell framed panel.
def timber_panel(key):
    return module(key, [
        ["HHHHH"],
        ["PEWWP"],
        ["PPWWP"],
        ["HHHHH"],
    ])

# The complete gable face is a fixed drawing, including the diagonal braces.
def gable_end(key):
    return module(key, [
        ["HHHHHHHHHHHHHHH"],
        ["PWWWWPWWWPWWWWP"],
        ["PWWWWPWWWPWWWWP"],
        ["HHHHHHHHHHHHHHH"],
        ["PWPEWPGGGPWAPWP"],
        [".WWPEPGGGPAPWW."],
        ["..WWPPGGGPPWW.."],
        ["...HHHHHHHHH..."],
        ["....WWWPWWW...."],
        [".....WWPWW....."],
        ["......WPW......"],
        [".......P......."],
    ])

# One-cell cross-section, extruded along the ridge (local z).
def roof_section(key):
    return module(key, [
        ["<...............>"],
        [".<.............>."],
        ["..<...........>.."],
        ["...<.........>..."],
        ["....<.......>...."],
        [".....<.....>....."],
        ["......<...>......"],
        [".......<.>......."],
        ["........R........"],
    ])

# The three interior dormer rows leave a fixed opening through the main slope.
def dormer_roof_section(key):
    return module(key, [
        ["<...............>"],
        [".<.............>."],
        ["..<...........>.."],
        ["...<............."],
        ["....<............"],
        [".....<..........."],
        ["......<.........."],
        [".......<.>......."],
        ["........R........"],
    ])

# The dark verge sits just below the roof stair at each gable.
def verge(key):
    return module(key, [
        ["E...............A"],
        [".E.............A."],
        ["..E...........A.."],
        ["...E.........A..."],
        ["....E.......A...."],
        [".....E.....A....."],
        ["......E...A......"],
        [".......E.A......."],
        ["........H........"],
    ])

# A five-wide dormer facing local +x, with its own roof running into the slope.
def dormer(key):
    return module(key, [
        ["PPPPP.", "WWWWW.", "FFFFXX", "WWWWW.", "PPPPP."],
        ["PPPPP.", "WWWWW.", "....gY", "WWWWW.", "PPPPP."],
        ["PPPPPk", "WWWWW.", "....g.", "WWWWW.", "PPPPPj"],
        ["ssssss", "DDDDPk", "....H.", "DDDDPj", "tttttt"],
        ["......", "ssssss", "....WH", "tttttt", "......"],
        ["......", "......", "RRRRRR", "......", "......"],
    ])

def chimney(key):
    return module(key, [
        ["CC", "CC"],
        ["DD", "DD"],
        ["DD", "DD"],
        ["DD", "DD"],
        ["DD", "DD"],
        ["DD", "DD"],
        ["MM", "MM"],
    ])

# Repeated corbels support the projecting upper deck.
def brackets(key):
    return module(key, [["Q...........Q"], ["Q...Q...Q...Q"]])

# Small planter boxes below the lower and upper windows.
def flower_box(key):
    return module(key, [["XX"], ["YY"]])

def upper_flower_box(key):
    return module(key, [["XXX"], ["YYY"]])

# Glazed town-house storey, with diagonal braces in the outer bays.
def town_panel(key):
    return module(key, [
        ["HHHHHHHHHHHHHHH"],
        ["PWEWPGGGGGPWAWP"],
        ["PWWEPGGGGGPWWAP"],
        ["HHHHHHHHHHHHHHH"],
    ])

# Double entrance for public buildings.
def public_entrance(key):
    return module(key, [
        [".....SSSS....", ".....CCCC....", "............."],
        [".............", ".............", "CBBBCLLCBBBBC"],
        [".............", ".....N.N.....", "CBGGCUUCGGBBC"],
        [".............", ".............", "CBBBCHHHCBBBC"],
        [".............", "Q...Q...Q...Q", "CBCCBHHHBCCBC"],
    ])

def low_gable(key):
    return module(key, [
        ["PWPEWPGGGPWAPWP"],
        [".WWPEPGGGPAPWW."],
        ["..WWPPGGGPPWW.."],
        ["...HHHHHHHHH..."],
        ["....WWWPWWW...."],
        [".....WWPWW....."],
        ["......WPW......"],
        [".......P......."],
    ])


# Single-bay work shelter, expressed as a transverse section.
def smithy_canopy(key):
    return module(key, [
        ["....>"],
        ["..RR."],
        ["RR..."],
    ])

def long_stone_wall(key):
    return module(key, [
        ["CBBBBBBBBBBBBBBBBBC"],
        ["CBGGGBCBBBBBCGGGBBC"],
        ["CBGGGBCBBBBBCGGGBBC"],
        ["CBCCCBCBBBBBCCCCBBC"],
    ])

def tavern_front(key):
    return module(key, [
        ["CBBBBBBBLLBBBBBBBBC"],
        ["CBGGGGBBUUBGGGGBBBC"],
        ["CBGGGGBGGGGBGGGGBBC"],
        ["CBCCCCBHHHHBCCCCBBC"],
    ])

def tavern_panel(key):
    return module(key, [
        ["HHHHHHH"],
        ["PWEGWWP"],
        ["PWWGAPP"],
        ["HHHHHHH"],
    ])
