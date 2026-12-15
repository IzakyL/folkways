def box(room, x, y, z, width = 1, height = 1, depth = 1):
    return room.at(x = x, y = y, z = z).sized(width = width, height = height, depth = depth)

def floor(room, material, base):
    out = [part("floor", room, material)]
    below = fill_below(room, max = 7)
    if below != None:
        out.append(part("footing", below, base))
    return out

# The breaks are part of the drawing. The same seed is used for the flat survey and the final site,
# so the ragged edges vary from building to building without changing their measured bounds.
def breach(room, face, x, y, z, width = 1, height = 1, depth = 1):
    return subtract(face, box(room, x, y, z, width, height, depth))

def hut(site, guarded, roof, timber, floor_material):
    room = site.zone.sized(width = 7, depth = 7, height = 1)
    out = floor(room, floor_material, ["minecraft:cobblestone"])
    for x in [0, 6]:
        for z in [0, 6]:
            out.append(part("post", box(room, x, 1, z, height = 1), timber))
    for z in [0, 6]:
        out.append(part("ridge_post", box(room, 3, 1, z, height = 3), timber))
    # A tear runs diagonally down one side of the tent. The opposite seam is patched with canvas.
    tear = 1 + site.rand(3)
    side = site.rand(2)
    for x in range(7):
        y = 1 + min(x, 6 - x)
        panel = box(room, x, y, 0, height = 2 if x in [0, 6] else 1, depth = 7)
        across = x if side == 0 else 6 - x
        if across == 1:
            panel = breach(room, panel, x, y, tear + 1, depth = 2)
        if across == 2:
            panel = breach(room, panel, x, y, tear, depth = 2)
        if across == 4:
            panel = breach(room, panel, x, y, 4, depth = 2)
            out.append(part("patch", box(room, x, y, 4, depth = 2), ["minecraft:light_gray_wool"]))
        out.append(part("roof", panel, roof))
    out.append(part("web", box(room, 5 if side == 0 else 1, 1, 2), ["minecraft:cobweb"]))
    out.append(part("rubble", box(room, 5, 1, 4), ["minecraft:cobblestone_slab"]))
    out.append(part("lamp", box(room, 2, 1, 0), ["minecraft:lantern"]))
    if guarded:
        out.append(part("spawner", box(room, 3, 1, 3), ["minecraft:spawner"]))
        out.append(part("loot", box(room, 4, 1, 3), ["minecraft:chest"]))
    return out

def tower(site, timber, floor_material, roof):
    room = site.zone.sized(width = 7, depth = 7, height = 1)
    out = floor(room, floor_material, ["minecraft:cobblestone"])
    for x in [0, 6]:
        for z in [0, 6]:
            out.append(part("post", box(room, x, 1, z, height = 6), timber))
    out.append(part("deck", subtract(box(room, 0, 4, 0, width = 7, depth = 7),
        box(room, 1, 4, 5)), floor_material))
    # A missing wedge exposes the lookout deck. Leave the centre clear for the mast.
    front = site.rand(2) == 0
    eaves = box(room, 0, 7, 0, width = 7, depth = 7)
    eaves = breach(room, eaves, 4, 7, 0 if front else 4, width = 2, depth = 3)
    eaves = breach(room, eaves, 6, 7, 1 if front else 4, depth = 2)
    out.append(part("eaves", eaves, roof))
    middle = box(room, 1, 8, 1, width = 5, depth = 5)
    out.append(part("roof", breach(room, middle, 4, 8, 1 if front else 4, width = 2, depth = 2), roof))
    peak = box(room, 2, 9, 2, width = 3, depth = 3)
    out.append(part("roof", breach(room, peak, 4, 9, 2 if front else 4), roof))
    out.append(part("finial", box(room, 3, 10, 3), timber))
    for x in [0, 6]:
        rail = box(room, x, 5, 1, depth = 5)
        out.append(part("rail", breach(room, rail, x, 5, 2 + site.rand(2), depth = 2), timber))
    out.append(part("rail", box(room, 1, 5, 6, width = 4), timber))
    out.append(part("lamp", box(room, 0, 6, 1), ["minecraft:lantern"]))
    out.append(part("web", box(room, 5, 6, 0 if not front else 6), ["minecraft:cobweb"]))
    out.append(part("rubble", box(room, 5, 5, 1 if front else 5), ["minecraft:spruce_slab"]))
    out.append(part("ladder_post", box(room, 1, 1, 6, height = 4), timber))
    out.append(stamp("ladder", piece(key = {"L": "minecraft:ladder[facing=north]"},
        layers = [["L"]]), box(room, 1, 1, 5, height = 4), fit = "tile"))
    return out

def stilt(site, wood, deck, roof, dock):
    room = site.zone.sized(width = 7, depth = 7, height = 1)
    out = []
    for x in [0, 6]:
        for z in [0, 6]:
            pier = box(room, x, 0, z)
            out.append(part("pier", box(room, x, 0, z, height = 6), wood))
            below = fill_below(pier, max = 7)
            if below != None:
                out.append(part("footing", below, wood))
    if dock:
        for x in [0, 6]:
            out.append(part("pontoon", box(room, x, 0, 0, depth = 7), wood))
        out.append(part("raft", box(room, 0, 1, 0, width = 7, depth = 7), deck))
    out.append(part("deck", box(room, 0, 2, 0, width = 7, depth = 7), deck))
    out.append(part("landing", box(room, 2, 0, 0, width = 3, depth = 2), deck))
    out.append(part("access", box(room, 2, 1, 1, width = 3), deck))
    below = fill_below(box(room, 2, 0, 0, width = 3, depth = 2), max = 7)
    if below != None:
        out.append(part("landing_footing", below, wood))
    if not dock:
        for z in [0, 6]:
            out.append(part("ridge", box(room, 3, 3, z, height = 3), wood))
        for x in range(7):
            y = 5 + min(x, 6 - x) // 2
            strip = box(room, x, y, 0, depth = 7)
            if x in [4, 5]:
                strip = breach(room, strip, x, y, x - 4, depth = 3)
            out.append(part("roof", strip, roof))
        out.append(part("back", box(room, 0, 3, 6, width = 7, height = 2), deck))
    else:
        for x in [0, 6]:
            out.append(part("awning_post", box(room, x, 3, 4, height = 2), wood))
        awning = box(room, 0, 5, 4, width = 7, depth = 3)
        out.append(part("awning", breach(room, awning, 1, 5, 5, width = 2, depth = 2), roof))
        out.append(part("mast", box(room, 3, 3, 3, height = 4), wood))
    out.append(part("web", box(room, 1, 3, 5), ["minecraft:cobweb"]))
    out.append(part("broken_post", box(room, 5, 3, 1), wood))
    out.append(part("lamp", box(room, 5, 4, 1), ["minecraft:lantern"]))
    out.append(part("spawner", box(room, 3, 3, 3 if not dock else 5), ["minecraft:spawner"]))
    out.append(part("loot", box(room, 4, 3, 5), ["minecraft:chest"]))
    return out

def ruin(site, masonry):
    room = site.zone.sized(width = 7, depth = 7, height = 1)
    out = floor(room, masonry, masonry)
    for x in [0, 6]:
        out.append(part("ruin", box(room, x, 1, 0, height = 2, depth = 7), masonry))
        for z in [0, 3, 6]:
            out.append(part("broken_wall", box(room, x, 3, z), ["minecraft:cracked_stone_bricks"]))
    out.append(part("ruin", box(room, 0, 1, 6, width = 7, height = 3), masonry))
    out.append(part("broken_wall", box(room, 2, 4, 6, width = 2), masonry))
    out.append(part("web", box(room, 1, 2, 5), ["minecraft:cobweb"]))
    out.append(part("rubble", box(room, 1, 1, 5), ["minecraft:cracked_stone_bricks"]))
    for x in [1, 5]:
        out.append(part("grave", box(room, x, 1, 1, depth = 2), ["minecraft:stone_bricks"]))
        out.append(part("headstone", box(room, x, 2, 2), masonry))
    out.append(part("spawner", box(room, 3, 1, 3), ["minecraft:spawner"]))
    out.append(part("loot", box(room, 4, 1, 3), ["minecraft:chest"]))
    return out

def mine(site, timber, masonry):
    room = site.zone.sized(width = 7, depth = 7, height = 1)
    out = floor(room, masonry, masonry)
    for z in [2, 5]:
        for x in [1, 5]:
            out.append(part("prop", box(room, x, 1, z, height = 4), timber))
        out.append(part("beam", box(room, 1, 4, z, width = 5), timber))
    for x in [0, 6]:
        out.append(part("rock", box(room, x, 1, 2, height = 4, depth = 5), masonry))
    out.append(part("rock", box(room, 0, 1, 6, width = 7, height = 4), masonry))
    roof = box(room, 0, 5, 2, width = 7, depth = 5)
    out.append(part("roof", breach(room, roof, 1, 5, 3, width = 3, depth = 2), masonry))
    out.append(part("rubble", box(room, 1, 1, 3, depth = 2), ["minecraft:cracked_stone_bricks"]))
    out.append(part("web", box(room, 2, 3, 2), ["minecraft:cobweb"]))
    out.append(part("track", box(room, 3, 1, 0, depth = 6), ["minecraft:rail"]))
    out.append(part("spawner", box(room, 2, 1, 5), ["minecraft:spawner"]))
    out.append(part("loot", box(room, 4, 1, 5), ["minecraft:chest"]))
    return out

def yard(site, timber, floor_material, decoration):
    room = site.zone.sized(width = 7, depth = 7, height = 1)
    out = floor(room, floor_material, floor_material)
    for x in [0, 6]:
        edge = box(room, x, 1, 0, height = 2, depth = 7)
        gap = 1 + site.rand(3)
        edge = breach(room, edge, x, 2, gap, depth = 3)
        out.append(part("palisade", breach(room, edge, x, 1, gap + 1), timber))
        out.append(part("splinters", box(room, x, 1, gap + 1), ["minecraft:spruce_slab"]))
    back = box(room, 0, 1, 6, width = 7, height = 2)
    out.append(part("palisade", breach(room, back, 2, 2, 6, width = 2), timber))
    out.append(part("web", box(room, 5, 2, 5), ["minecraft:cobweb"]))
    for x in [0, 6]:
        out.append(part("post", box(room, x, 3, 0, height = 2), timber))
    out.append(part("beam", box(room, 0, 4, 0, width = 4), timber))
    out.append(part("beam", box(room, 5, 4, 0, width = 2), timber))
    out.append(part("broken_sign", box(room, 1, 3, 0, width = 2), ["minecraft:red_wool"]))
    out.append(part("fringe", box(room, 1, 2, 0), ["minecraft:red_wool"]))
    for x in [1, 5]:
        out.append(part("decoration", box(room, x, 1, 4), decoration))
    return out

def keep(site, timber, masonry, deck):
    room = site.zone.sized(width = 7, depth = 7, height = 1)
    out = floor(room, masonry, masonry)
    for x in [0, 6]:
        out.append(part("wall", subtract(subtract(box(room, x, 1, 0, height = 4, depth = 7),
            box(room, x, 2, 2, height = 2)), box(room, x, 2, 4, height = 2)), masonry))
        for z in [0, 2, 4, 6]:
            if (x, z) not in [(6, 2), (0, 4)]:
                out.append(part("merlon", box(room, x, 6, z), masonry))
    back = box(room, 0, 1, 6, width = 7, height = 4)
    back = breach(room, back, 3, 3, 6, width = 3, height = 2)
    out.append(part("wall", breach(room, back, 4, 2, 6), masonry))
    out.append(part("rubble", box(room, 4, 1, 5, width = 2), ["minecraft:cracked_stone_bricks"]))
    out.append(part("web", box(room, 5, 2, 5), ["minecraft:cobweb"]))
    out.append(part("rubble", box(room, 3, 1, 5), ["minecraft:mossy_cobblestone_slab"]))
    for x in [1, 4]:
        out.append(part("wall", box(room, x, 1, 0, width = 2, height = 4), masonry))
    out.append(part("lintel", box(room, 3, 3, 0, height = 2), timber))
    for x in [0, 6]:
        for z in [0, 6]:
            out.append(part("corner", box(room, x, 1, z, height = 5), timber))
    roof = breach(room, box(room, 0, 5, 0, width = 7, depth = 7), 1, 5, 3)
    roof = breach(room, roof, 3, 5, 5, width = 3, depth = 2)
    out.append(part("deck", breach(room, roof, 4, 5, 4), deck))
    out.append(part("rubble", box(room, 3, 6, 4), ["minecraft:cobblestone_slab"]))
    out.append(part("lamp", box(room, 1, 6, 1), ["minecraft:lantern"]))
    out.append(stamp("ladder", piece(key = {"L": "minecraft:ladder[facing=east]"},
        layers = [["L"]]), box(room, 1, 1, 3, height = 5), fit = "tile"))
    for x in [2, 4]:
        for z in [0, 6]:
            if x != 4 or z != 6:
                out.append(part("merlon", box(room, x, 6, z), masonry))
    out.append(part("spawner", box(room, 3, 1, 3), ["minecraft:spawner"]))
    out.append(part("loot", box(room, 4, 1, 3), ["minecraft:chest"]))
    return out

def trapper(site, roof, timber, deck):
    out = hut(site, True, roof, timber, deck)
    room = site.zone.sized(width = 7, depth = 7, height = 1)
    for x in [2, 4]:
        out.append(part("rack_post", box(room, x, 1, 5, height = 2), timber))
    out.append(part("rack_beam", box(room, 2, 2, 5, width = 3), timber))
    out.append(part("hide", box(room, 3, 1, 5), ["minecraft:brown_wool"]))
    return out

def nomad(site, roof, timber, deck):
    out = hut(site, True, roof, timber, deck)
    room = site.zone.sized(width = 7, depth = 7, height = 1)
    out.append(part("cushion", box(room, 2, 1, 4, width = 2), ["minecraft:orange_wool"]))
    out.append(part("supply", box(room, 1, 1, 5), ["minecraft:hay_block"]))
    return out

def camel_pen(site, timber, deck):
    room = site.zone.sized(width = 7, depth = 7, height = 1)
    out = floor(room, deck, deck)
    for x in [0, 6]:
        out.append(part("fence", box(room, x, 1, 0, depth = 7), ["minecraft:acacia_fence"]))
    out.append(part("fence", box(room, 0, 1, 6, width = 7), ["minecraft:acacia_fence"]))
    for x in [0, 4]:
        out.append(part("fence", box(room, x, 1, 0, width = 3), ["minecraft:acacia_fence"]))
    out.append(part("gate", box(room, 3, 1, 0), ["minecraft:acacia_fence_gate"]))
    for x in [0, 6]:
        out.append(part("post", box(room, x, 1, 5, height = 3), timber))
    shade = box(room, 0, 4, 4, width = 7, depth = 3)
    out.append(part("shade", breach(room, shade, 3, 4, 4, width = 2, depth = 2), ["minecraft:white_wool"]))
    out.append(part("web", box(room, 1, 3, 5), ["minecraft:cobweb"]))
    out.append(part("fodder", box(room, 1, 1, 5, width = 2), ["minecraft:hay_block"]))
    return out
