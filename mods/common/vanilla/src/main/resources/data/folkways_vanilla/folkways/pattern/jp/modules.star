load("folkways_vanilla:materials.star", "ROOF_FAMILIES")
load("folkways_vanilla:house_kit.star", "volume")

# Entrance-to-back rows, bottom layer first.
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
        "P": wood + "[axis=y]",
        "X": wood + "[axis=x]",
        "Z": wood + "[axis=z]",
        "g": "minecraft:oak_trapdoor[facing=north,half=top,open=true]",
        "L": "minecraft:birch_door[facing=north,half=lower,hinge=left]",
        "U": "minecraft:birch_door[facing=north,half=upper,hinge=left]",
        "l": "minecraft:birch_door[facing=north,half=lower,hinge=right]",
        "u": "minecraft:birch_door[facing=north,half=upper,hinge=right]",
        "R": site.items("roof")[0],
        "H": tile + "_slab[type=bottom]",
        ">": tile + "_stairs[facing=east]",
        "<": tile + "_stairs[facing=west]",
        "N": tile + "_stairs[facing=north]",
        "S": "minecraft:spruce_stairs[facing=north]",
        "T": site.items("floor")[0].replace("_planks", "_slab") + "[type=top]",
        "C": "minecraft:cherry_slab[type=bottom]",
        "I": "minecraft:lantern[hanging=true]",
    }

def place(role, shape, room, x, y, z, labels = []):
    return stamp(role, shape, volume(room, x, y, z, shape.width, shape.height, shape.depth), fit = "exact",
        labels = labels)

def front_wall(key):
    return module(key, [
        ["PXXXXPWLlPWWP"],
        ["PggggPWUuPWWP"],
        ["PggggPXXXXWWP"],
        ["XWXWXWXWXWXWX"],
    ])

def window_wall(key):
    return module(key, [
        ["PXXXXXPXXXXXP"],
        ["PWWgggPgggWWP"],
        ["PWWgggPgggWWP"],
        ["XXXXXXXXXXXXX"],
    ])

# Raised engawa: stone feet, open timber piers, continuous deck and entry steps.
def veranda(key):
    return module(key, [
        [".......SS....", ".......BB....", "B....B..B...B", "............."],
        [".............", ".......SS....", "FTTTTFTTFTTTF", "FFFFFFFFFFFFF"],
        [".............", ".............", "P....P......P", "............."],
        [".............", ".............", "P....P......P", "............."],
        [".............", ".............", "P....PI..I..P", "............."],
        [".............", ".............", "P....PCCCC..P", "............."],
        [".............", ".Z.Z.Z.Z.Z.Z.", "XXXXXXXXXXXXX", "Z.Z.Z.Z.Z.Z.Z"],
    ])

# Cross-section of the upper roof, extruded along the ridge.
def roof_section(key):
    return module(key, [
        ["HR.............RH"],
        [".>R...........R<."],
        ["...>R.......R<..."],
        [".....>.....<....."],
        ["......>...<......"],
        [".......>R<......."],
        ["........H........"],
    ])

# Lower hipped skirt and framed triangular gable, facing the entry.
def gable_end(key):
    return module(key, [
        ["RNNNNNNNNNNNNNNNR", "HRRRRRRRRRRRRRRRH", "................."],
        ["H...............H", ".HNNNNNNNNNNNNNH.", "...XXXXXXXXXXX..."],
        [".................", ".................", ".....PWgggWP....."],
        [".................", ".................", "......PWPWP......"],
        [".................", ".................", ".......WPW......."],
        [".................", ".................", "........Z........"],
        [".................", ".................", "........R........"],
    ])

# Exposed rafter tails under the broad side eaves, repeated along z.
def rafter_section(key):
    return module(key, [[".X.............X.", "................."]])

# Low tile hoods over the two side lattice panels.
def window_hood(key):
    return module(key, [["...HHH.HHH..."]])
