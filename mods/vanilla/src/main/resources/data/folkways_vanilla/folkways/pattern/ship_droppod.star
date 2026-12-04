load("folkways_vanilla:ship_kit.star", "BACK", "across", "door", "room", "way")

accepts = ["socket"]
lang = {
    "en_us": {"title": "Drop pod bay"},
    "zh_cn": {"title": "空投舱室"},
    "zh_hk": {"title": "空投艙室"},
    "zh_tw": {"title": "空投艙室"},
}

def draw(site):
    keep = [across(site, 0, 0, 0), across(site, 0, 1, 0)]
    fittings = {}
    wall = "minecraft:spruce_planks"
    for r in [-2, 2]:
        gate = across(site, r, -1, 3)
        keep.append(gate)
        fittings[gate] = "folkways_vanilla:drop_pod_launcher[facing=%s]" % BACK[way(site)]
        for u in [0, 1]:
            for dr, df in [(-1, 0), (1, 0), (0, -1), (0, 1)]:
                fittings[across(site, r + dr, u, 3 + df)] = wall
        fittings[across(site, r, 4, 3)] = "minecraft:piston[facing=down]"
        fittings[across(site, r, 5, 3)] = "minecraft:lever[face=floor,facing=%s]" % way(site)
    # Run the shared redstone line just below the walking floor, beside the gates.
    wire = {}
    for r in range(-2, 5):
        cell = across(site, r, -1, 2)
        keep.append(cell)
        if r != 4:
            wire[cell] = "minecraft:redstone_wire"
        fittings[across(site, r, -2, 2)] = wall
    socket = across(site, 4, -1, 2)
    parts = room(site, 7, 5, 7, wall, wall, "minecraft:spruce_slab", keep = keep)
    parts.extend(door(site, "minecraft:spruce_door"))
    parts.append(blocks("launch tubes", fittings))
    parts.append(blocks("launch wiring", wire))
    parts.append(blocks("launch input", {socket: "minecraft:redstone_wire"}, labels = ["socket:redstone"]))
    return parts
