load("folkways_vanilla:ship_kit.star", "BACK", "RIGHT", "across", "door", "room", "way")

accepts = ["socket"]
lang = {
    "en_us": {"title": "Drop pod bay"},
    "zh_cn": {"title": "空投舱室"},
    "zh_hk": {"title": "空投艙室"},
    "zh_tw": {"title": "空投艙室"},
}

def dust(sides):
    return "minecraft:redstone_wire[north=%s,east=%s,south=%s,west=%s]" % (
        sides.get("north", "none"), sides.get("east", "none"),
        sides.get("south", "none"), sides.get("west", "none"))

def draw(site):
    keep = [across(site, 0, 0, 0), across(site, 0, 1, 0)]
    fittings = {}
    wall = "minecraft:spruce_planks"
    forward = way(site)
    right = RIGHT[forward]
    left = BACK[right]
    for r in [-2, 2]:
        gate = across(site, r, -1, 3)
        keep.append(gate)
        fittings[gate] = "folkways_vanilla:drop_pod_launcher[facing=%s]" % BACK[forward]
        for u in [0, 1]:
            for dr, df in [(-1, 0), (1, 0), (0, -1), (0, 1)]:
                fittings[across(site, r + dr, u, 3 + df)] = wall
        fittings[across(site, r, 4, 3)] = "minecraft:piston[facing=down]"
        fittings[across(site, r, 5, 3)] = "minecraft:lever[face=floor,facing=%s]" % forward

    # A platform two blocks above the room floor, with the two tube mouths left open.
    for r in range(-3, 4):
        if r not in [-2, 2]:
            fittings[across(site, r, 1, 3)] = wall
        if r != 0:
            fittings[across(site, r, 1, 4)] = wall
    for u in [0, 1, 2]:
        fittings[across(site, 0, u, 4)] = "minecraft:ladder[facing=%s]" % BACK[forward]

    # The cockpit's socket is at walking level. Step the wire down to the gate level
    # inside the room and branch into both gate sides.
    wire = {}
    for r in range(-2, 4):
        cell = across(site, r, -1, 2)
        keep.append(cell)
        sides = {right: "up" if r == 3 else "side"}
        if r != -2:
            sides[left] = "side"
        if r in [-2, 2]:
            sides[forward] = "side"
        wire[cell] = dust(sides)
        fittings[across(site, r, -2, 2)] = wall
    socket = across(site, 4, 0, 2)
    keep.append(socket)
    parts = room(site, 7, 5, 7, wall, wall, "minecraft:spruce_slab", keep = keep)
    parts.extend(door(site, "minecraft:spruce_door"))
    parts.append(blocks("launch tubes and loading platform", fittings))
    parts.append(blocks("launch wiring", wire))
    parts.append(blocks("launch input", {socket: dust({left: "side", right: "side"})}, labels = ["socket:redstone"]))
    return parts
