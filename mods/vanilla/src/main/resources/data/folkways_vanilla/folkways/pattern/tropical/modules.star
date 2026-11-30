load("folkways_vanilla:house_kit.star", "volume", "fitting", "strip", "door")
load("folkways_vanilla:materials.star", "ROOF_FAMILIES")

# The deck stands above the highest sampled ground; individual piles continue
# down through low ground or water, without filling the open undercroft.
def platform(site, room, porch = 2, rise = 3, floor = None):
    wood = site.items("beam")
    base = site.items("base")
    floor = floor if floor != None else site.items("floor")
    w, d = room.width, room.depth
    deck = volume(room, -1, -1, -porch, w + 2, 1, d + porch + 1)
    out = [clear("interior", deck.at(y = 1).sized(height = 25)),
        part("deck", deck, floor)]
    for z in [-porch, d - 1]:
        out.append(part("joist", volume(room, -1, -2, z, w + 2), wood, orient = "x"))
        for x in [0, w // 2, w - 1]:
            post = volume(room, x, -rise - 1, z, height = rise - 1)
            out.append(part("pile", post, wood, orient = "y"))
            foot = fill_below(post.sized(height = 1))
            if foot != None:
                out.append(part("footing", foot, base))
    for x in [0, w - 1]:
        out.append(part("girder", volume(room, x, -2, -porch, depth = d + porch), wood, orient = "z"))
    for x in [0, w - 1]:
        out.append(strip("rail", volume(room, x, 0, -porch, depth = porch), "minecraft:mangrove_fence"))
    for x in [1, w // 2 + 2]:
        span = w // 2 - 2
        out.append(strip("balustrade", volume(room, x, 0, -porch, width = span), "minecraft:mangrove_fence"))
    # Broad stairs descend from the veranda. Each tread has its own footing.
    for i in range(rise + 8):
        step = volume(room, w // 2 - 1, -2 - i, -porch - 1 - i, width = 3)
        ground = site.settle(step, at = "center")
        if step.origin.y < ground.origin.y:
            break
        out.append(clear("stair_headroom", step.at(y = 1).sized(height = 2)))
        out.append(strip("steps", step, "minecraft:jungle_stairs[facing=north]", labels = ["entry"]))
        foot = fill_below(step)
        if foot != None:
            out.append(part("step_support", foot, base))
        if step.origin.y == ground.origin.y:
            break
    return out

def walls(site, room, height, entrance = True):
    w, d = room.width, room.depth
    wood = site.items("beam")
    out = [part("wall", hollow(room.sized(height = height)), site.items("wall"))]
    for turn in range(4):
        face = room.rotate(turn)
        span = face.width
        for x in [0, span - 1]:
            out.append(part("post", volume(face, x, 0, 0, height = height), wood, orient = "y"))
        out.append(part("lintel", volume(face, 0, height - 1, 0, width = span), wood, orient = "x"))
        for x in range(2, span - 2, 4):
            if turn == 0 and entrance and x >= span // 2 - 1 and x <= span // 2 + 1:
                continue
            out.append(strip("window", volume(face, x, 1, 0, width = 2, height = 2),
                "minecraft:glass_pane[east=true,west=true]"))
            out.append(strip("shutter", volume(face, x - 1, 1, -1, height = 2),
                "minecraft:bamboo_trapdoor[facing=north,open=true]"))
            out.append(strip("sill", volume(face, x, 0, -1, width = 2),
                "minecraft:jungle_slab[type=top]"))
    if entrance:
        out.append(door(volume(room, w // 2, 0, 0, height = 2), {"door": "minecraft:jungle_door"}))
    return out

# A steep, ventilated gable with broad eaves and a contrasting ridge.
# Every cross-section is continuous; the outer stairs shelter the veranda.
def roof(site, room, y, porch = 2, eaves = 2, ceiling = True, veranda = True):
    width = room.width + 2 * eaves
    half = width // 2
    tile = "minecraft:" + ROOF_FAMILIES[site.items("roof")[0]]
    key = {".": None, "<": tile + "_stairs[facing=east]", ">": tile + "_stairs[facing=west]",
        "R": site.items("roof")[0], "H": "minecraft:mangrove_slab[type=bottom]"}
    layers = []
    for i in range(half):
        layers.append(["." * i + "<" + "." * (width - 2 * i - 2) + ">" + "." * i])
    layers.append(["." * half + "R" + "." * half])
    layers.append(["." * half + "H" + "." * half])
    shape = piece(key = key, layers = layers)
    out = [stamp("roof", shape, volume(room, -eaves, y, -porch - 1,
        width, half + 2, room.depth + porch + 3), fit = "tile", labels = ["roof"])]
    if ceiling:
        out.append(part("ceiling", room.at(y = y - 1), site.items("floor")))
        for z in [0, room.depth - 1]:
            for x in range(room.width):
                height = eaves + min(x, room.width - 1 - x)
                out.append(part("gable", volume(room, x, y, z, height = height), site.items("wall")))
    if veranda:
        for x in [0, room.width - 1]:
            out.append(part("veranda_post", volume(room, x, 0, -porch, height = y + eaves),
                site.items("beam"), orient = "y"))
        out.append(part("king_post", volume(room, room.width // 2, y, -porch, height = half),
            site.items("beam"), orient = "y"))
        out.append(part("veranda_beam", volume(room, 0, y - 1, -porch, width = room.width),
            site.items("beam"), orient = "x"))
        for x in [1, room.width - 2]:
            out.append(fitting("veranda_lamp", volume(room, x, y - 2, -porch), "minecraft:lantern[hanging=true]"))
    return out

def home_style():
    return {
        "bed": "minecraft:red_bed", "storage": "minecraft:barrel", "decoration": "minecraft:bookshelf",
        "table": "minecraft:bamboo_fence", "tabletop": "minecraft:bamboo_pressure_plate",
        "carpet": "minecraft:yellow_carpet", "lamp": "minecraft:lantern",
    }
