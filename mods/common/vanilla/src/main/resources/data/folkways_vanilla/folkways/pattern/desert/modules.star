load("folkways_vanilla:house_kit.star", "volume", "fitting", "strip", "door")

# Adobe walls stand on a sandstone plinth, with narrow recessed openings
# and projecting timber ends supporting the flat terrace.
def foundation(site, room, raised = 1, labels = []):
    base = volume(room, 0, -raised, 0, room.width, raised, room.depth)
    out = [part("base", base, site.items("base"), labels = labels)]
    below = fill_below(base.sized(height = 1))
    if below != None:
        out.append(part("footing", below, site.items("base")))
    return out

def shell(site, room, height, entry = True, elevated = False):
    out = [clear("interior", room.sized(height = height + 2))]
    if not elevated:
        out += foundation(site, room)
    out.append(part("floor", volume(room, 1, -1, 1, room.width - 2, 1, room.depth - 2),
        site.items("floor")))
    for turn in range(4):
        face = room.rotate(turn)
        out.append(part("wall", volume(face, 0, 0, 0, face.width, height), site.items("wall")))
        out.append(part("frieze", volume(face, 0, height - 1, 0, face.width), ["minecraft:packed_mud"]))
        for x in range(2, face.width - 2, 4):
            if turn == 0 and face.width // 2 - 1 <= x and x <= face.width // 2 + 1:
                continue
            out.append(fitting("window", volume(face, x, 2, 0),
                "minecraft:glass_pane[east=true,west=true]"))
            out.append(fitting("window_sill", volume(face, x, 1, -1),
                "minecraft:sandstone_slab[type=top]"))
        if turn % 2 == 0:
            for x in range(1, face.width - 1, 3):
                out.append(part("rafter", volume(face, x, height - 1, -1),
                    site.items("beam"), orient = "z"))
    if entry:
        x = room.width // 2
        out.append(door(volume(room, x, 0, 0, height = 2), {"door": "minecraft:acacia_door"}))
        for dx in [-1, 1]:
            out.append(part("jamb", volume(room, x + dx, 0, 0, height = 3), site.items("base")))
        out.append(part("lintel", volume(room, x - 1, 2, 0, width = 3), site.items("base")))
        threshold = volume(room, x - 1, -1, -1, width = 3)
        # An upper door opens onto the terrace itself, not a new ground foundation.
        if not elevated:
            out.append(part("threshold", threshold, site.items("base"), labels = ["entry"]))
        below = None if elevated else fill_below(threshold)
        if below != None:
            out.append(part("footing", below, site.items("base")))
        out.append(clear("approach", threshold.at(y = 1).sized(height = 2)))
    return out

def terrace(site, room, height, access = True):
    out = [part("roof", volume(room, 0, height, 0, room.width, 1, room.depth),
        site.items("roof"), labels = ["roof"])]
    for turn in range(4):
        face = room.rotate(turn)
        out.append(part("parapet", volume(face, 0, height + 1, 0, face.width), site.items("wall")))
        for x in range(0, face.width, 3):
            out.append(fitting("coping", volume(face, x, height + 2, 0), "minecraft:sandstone_slab"))
    if access:
        face = room.rotate(2)
        out.append(clear("roof_access", volume(face, 1, height + 1, 0, height = 2)))
        out.append(strip("ladder", volume(face, 1, 0, -1, height = height + 1),
            "minecraft:ladder[facing=north]"))
    return out

def awning(site, room, x, width, depth = 3):
    out = []
    for dx in [0, width - 1]:
        post = volume(room, x + dx, 0, -depth, height = 3)
        out.append(part("awning_post", post, site.items("beam"), orient = "y"))
        base = post.at(y = -1).sized(height = 1)
        out.append(part("post_base", base, site.items("base")))
        below = fill_below(base)
        if below != None:
            out.append(part("footing", below, site.items("base")))
    for dx in range(width):
        color = "orange" if dx % 2 == 0 else "white"
        out.append(part("shade", volume(room, x + dx, 3, -depth, depth = depth),
            ["minecraft:" + color + "_wool"]))
    return out

def lights(room, height):
    out = []
    for z in range(2, room.depth - 1, 3):
        for x in range(2, room.width - 1, 3):
            out.append(fitting("lamp", volume(room, x, height - 1, z), "minecraft:lantern[hanging=true]"))
    return out

FURNITURE = {
    "bed": "minecraft:red_bed", "storage": "minecraft:barrel", "decoration": "minecraft:bookshelf",
    "table": "minecraft:acacia_fence", "tabletop": "minecraft:acacia_pressure_plate",
    "carpet": "minecraft:orange_carpet", "lamp": "minecraft:lantern",
}
