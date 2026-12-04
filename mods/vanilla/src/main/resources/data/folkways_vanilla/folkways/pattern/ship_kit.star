# Shared pieces for ship modules. A module is drawn out from the socket it docks at: across(r, u, f) counts r cells
# to the right of the socket's way, u up and f forward along it, from the site's anchor.

WAYS = {"north": (0, -1), "east": (1, 0), "south": (0, 1), "west": (-1, 0)}
RIGHT = {"north": "east", "east": "south", "south": "west", "west": "north"}
BACK = {"north": "south", "east": "west", "south": "north", "west": "east"}

def way(site):
    return site.socket.facing if site.socket != None else site.facing

def across(site, r, u, f):
    fx, fz = WAYS[way(site)]
    rx, rz = WAYS[RIGHT[way(site)]]
    return point(r * rx + f * fx, u, r * rz + f * fz)

def shell(site, width, depth, height, floor, wall, roof):
    """A closed room `width` wide (centred on the socket), `depth` deep and `height` tall inside, with a doorway
    in its back wall at the socket. Returns the cells by role."""
    half = width // 2
    laid = {"floor": {}, "wall": {}, "roof": {}}
    for f in range(0, depth + 1):
        for r in range(-half - 1, half + 2):
            laid["floor"][across(site, r, -1, f)] = floor
            laid["roof"][across(site, r, height, f)] = roof
            edge = r == -half - 1 or r == half + 1 or f == 0 or f == depth
            if edge:
                for u in range(0, height):
                    laid["wall"][across(site, r, u, f)] = wall
    return laid

def door(site, block):
    """A door in the back wall at the socket, its lower half marked as the module's walk socket."""
    facing = BACK[way(site)]
    return [
        blocks("door", {across(site, 0, 0, 0): "%s[facing=%s,half=lower]" % (block, facing)},
               labels = ["socket:walk", "entry"]),
        blocks("door_top", {across(site, 0, 1, 0): "%s[facing=%s,half=upper]" % (block, facing)}),
    ]

def room(site, width, depth, height, floor, wall, roof, keep = []):
    """The shell as parts, leaving out the cells in keep for the module's own fittings."""
    laid = shell(site, width, depth, height, floor, wall, roof)
    parts = []
    for role in ["floor", "wall", "roof"]:
        cells = {at: state for at, state in laid[role].items() if at not in keep}
        if cells:
            parts.append(blocks(role, cells))
    return parts
