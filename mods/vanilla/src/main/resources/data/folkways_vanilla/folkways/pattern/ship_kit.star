# Shared pieces for rooms. across(r, u, f) counts r cells to the right, u up and f forward from the room origin.

WAYS = {"north": (0, -1), "east": (1, 0), "south": (0, 1), "west": (-1, 0)}
RIGHT = {"north": "east", "east": "south", "south": "west", "west": "north"}
BACK = {"north": "south", "east": "west", "south": "north", "west": "east"}

# The airship palette every module is drawn in: a gondola of dark oak panels and iron-framed window bands between a
# riveted iron sill and a copper cornice, on a copper-edged floor, with machinery in Create casings and brass accents.
PLANK = "minecraft:spruce_planks"
TRIM = "minecraft:dark_oak_planks"
POST = "create:industrial_iron_block"
WINDOW = "create:industrial_iron_window"
GLASS = "create:framed_glass"
DOOR = "minecraft:spruce_door"
CASING = "create:andesite_casing"
BRASS = "create:brass_casing"
COPPER = "minecraft:waxed_cut_copper"
LAMP = "minecraft:lantern[hanging=true]"
SAIL = "create:white_sail"
FRAME = "create:sail_frame"
ENVELOPE = "aeronautics:white_envelope"
ENVELOPE_BAND = "aeronautics:brown_envelope"

def way(site):
    return site.facing

def left(site):
    return BACK[RIGHT[way(site)]]

def axis_of(direction):
    return "x" if direction in ["east", "west"] else "z"

def across(site, r, u, f):
    fx, fz = WAYS[way(site)]
    rx, rz = WAYS[RIGHT[way(site)]]
    return point(r * rx + f * fx, u, r * rz + f * fz)

def hull(site, width, depth, height, keep = [], windows = {}, plinth = POST):
    """A closed compartment in the airship palette, `width` wide (centred on the origin), `depth` deep and `height`
    tall inside, with a doorway in its back wall at the origin. Iron frames stand at the corners on an iron sill and
    a copper-edged floor, a copper cornice runs under a flat ceiling framed in iron, and `windows` maps a wall ("left", "right", "front")
    to the heights its window band fills. Cells in keep are left for the module's own fittings."""
    half = width // 2
    low, high = -half - 1, width - half
    laid = {}
    for f in range(0, depth + 1):
        for r in range(low, high + 1):
            border = r == low or r == high or f == 0 or f == depth
            laid[across(site, r, -1, f)] = COPPER if border else PLANK
            laid[across(site, r, height, f)] = POST if border else TRIM
            if not border:
                continue
            corner = (r == low or r == high) and (f == 0 or f == depth)
            side = "left" if r == low else "right" if r == high else "front" if f == depth else "back"
            for u in range(0, height):
                if corner:
                    block = POST
                elif u in windows.get(side, []):
                    block = WINDOW
                elif u == 0:
                    block = plinth
                elif u == height - 1 and height > 2:
                    block = COPPER
                else:
                    block = TRIM
                laid[across(site, r, u, f)] = block
    parts = []
    for role, cells in [("floor", {at: state for at, state in laid.items() if at.y < 0}),
                        ("wall", {at: state for at, state in laid.items() if at.y >= 0 and at.y < height}),
                        ("ceiling", {at: state for at, state in laid.items() if at.y == height})]:
        cells = {at: state for at, state in cells.items() if at not in keep}
        if cells:
            parts.append(blocks(role, cells))
    return parts

def door(site, block = DOOR):
    """A door in the back wall at the origin, its lower half marked as the entrance."""
    facing = BACK[way(site)]
    return [
        blocks("door", {across(site, 0, 0, 0): "%s[facing=%s,half=lower]" % (block, facing)},
               labels = ["entry"]),
        blocks("door_top", {across(site, 0, 1, 0): "%s[facing=%s,half=upper]" % (block, facing)}),
    ]

def doorway(site):
    """The two cells of the back-wall doorway, which a hull leaves for door()."""
    return [across(site, 0, 0, 0), across(site, 0, 1, 0)]
