# Shared pieces for ship modules. A module is drawn out from the socket it docks at: across(r, u, f) counts r cells
# to the right of the socket's way, u up and f forward along it, from the site's anchor.

WAYS = {"north": (0, -1), "east": (1, 0), "south": (0, 1), "west": (-1, 0)}
RIGHT = {"north": "east", "east": "south", "south": "west", "west": "north"}
BACK = {"north": "south", "east": "west", "south": "north", "west": "east"}

# The airship palette every module is drawn in: a spruce hull framed in dark oak, machinery in Create casings with
# copper and brass accents, framed windows and hanging lanterns.
PLANK = "minecraft:spruce_planks"
TRIM = "minecraft:dark_oak_planks"
POST = "minecraft:stripped_dark_oak_log[axis=y]"
WINDOW = "create:spruce_window"
GLASS = "create:framed_glass"
EAVE = "minecraft:dark_oak_stairs"
RIDGE = "minecraft:dark_oak_slab[type=bottom]"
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
    return site.socket.facing if site.socket != None else site.facing

def left(site):
    return BACK[RIGHT[way(site)]]

def axis_of(direction):
    return "x" if direction in ["east", "west"] else "z"

def across(site, r, u, f):
    fx, fz = WAYS[way(site)]
    rx, rz = WAYS[RIGHT[way(site)]]
    return point(r * rx + f * fx, u, r * rz + f * fz)

def deck(site):
    """The height of the deck under the site, from its anchor."""
    return site.hull.deck if site.hull != None else -1

def roof(site, low, high, back, front, base):
    """A hipped roof of dark oak stairs over the box from (low, back) to (high, front), its eaves at height base:
    each course steps in by one cell, and a slab ridge closes the top."""
    laid = {}
    k = 0
    for _ in range(0, 8):
        l, h, b, t = low + k, high - k, back + k, front - k
        if l > h or b > t:
            break
        u = base + k
        if l == h or b == t:
            for r in range(l, h + 1):
                for f in range(b, t + 1):
                    laid[across(site, r, u, f)] = RIDGE
            break
        for r in range(l, h + 1):
            for f in range(b, t + 1):
                if r != l and r != h and f != b and f != t:
                    continue
                ends = (r == l or r == h) and (f == b or f == t)
                if ends:
                    laid[across(site, r, u, f)] = TRIM
                    continue
                if r == l:
                    inward = RIGHT[way(site)]
                elif r == h:
                    inward = left(site)
                else:
                    inward = way(site) if f == b else BACK[way(site)]
                laid[across(site, r, u, f)] = "%s[facing=%s,half=bottom]" % (EAVE, inward)
        k += 1
    return laid

def hull(site, width, depth, height, keep = [], windows = {}, plinth = TRIM):
    """A closed room in the airship palette, `width` wide (centred on the socket), `depth` deep and `height` tall
    inside, with a doorway in its back wall at the socket. Dark oak posts stand at the corners on a plinth course,
    a dark oak beam runs under a hipped roof, and `windows` maps a wall ("left", "right", "front") to the heights
    its window band fills. Cells in keep are left for the module's own fittings."""
    half = width // 2
    laid = {}
    for f in range(0, depth + 1):
        for r in range(-half - 1, half + 2):
            border = r == -half - 1 or r == half + 1 or f == 0 or f == depth
            laid[across(site, r, -1, f)] = TRIM if border else PLANK
            if not border:
                laid[across(site, r, height, f)] = PLANK
                continue
            corner = (r == -half - 1 or r == half + 1) and (f == 0 or f == depth)
            side = "left" if r == -half - 1 else "right" if r == half + 1 else "front" if f == depth else "back"
            for u in range(0, height):
                if corner:
                    block = POST
                elif u in windows.get(side, []):
                    block = GLASS if side == "front" else WINDOW
                elif u == 0:
                    block = plinth
                elif u == height - 1 and height > 2:
                    block = TRIM
                else:
                    block = PLANK
                laid[across(site, r, u, f)] = block
    top = {at: state for at, state in laid.items() if at.y == height}
    top.update(roof(site, -half - 1, half + 1, 0, depth, height))
    parts = []
    for role, cells in [("floor", {at: state for at, state in laid.items() if at.y < 0}),
                        ("wall", {at: state for at, state in laid.items() if at.y >= 0 and at.y < height}),
                        ("roof", top)]:
        cells = {at: state for at, state in cells.items() if at not in keep}
        if cells:
            parts.append(blocks(role, cells))
    return parts

def door(site, block = DOOR):
    """A door in the back wall at the socket, its lower half marked as the module's walk socket."""
    facing = BACK[way(site)]
    return [
        blocks("door", {across(site, 0, 0, 0): "%s[facing=%s,half=lower]" % (block, facing)},
               labels = ["socket:walk", "entry"]),
        blocks("door_top", {across(site, 0, 1, 0): "%s[facing=%s,half=upper]" % (block, facing)}),
    ]

def doorway(site):
    """The two cells of the back-wall doorway, which a hull leaves for door()."""
    return [across(site, 0, 0, 0), across(site, 0, 1, 0)]
