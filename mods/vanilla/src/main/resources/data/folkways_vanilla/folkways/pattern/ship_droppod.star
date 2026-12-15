load("folkways_vanilla:ship_kit.star", "BACK", "PLANK", "RIGHT", "across", "door", "hull", "way")

accepts = ["zone"]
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

def ports(site):
    return [port("door", "walk", "south", point(0, 0, 0)),
            port("drive", "shaft", "west", point(-4, 3, -3))]

def draw(site):
    keep = [across(site, 0, 0, 0), across(site, 0, 1, 0)]
    fittings = {}
    gates = {}
    wall = PLANK
    forward = way(site)
    right = RIGHT[forward]
    left = BACK[right]
    axis = "x" if right in ["east", "west"] else "z"
    first = "true" if axis == "x" else "false"
    for r in [-2, 2]:
        gate = across(site, r, -1, 3)
        keep.append(gate)
        gates[gate] = "folkways_vanilla:drop_pod_launcher[facing=%s,half=lower]" % BACK[forward]
        fittings[across(site, r, 0, 3)] = "folkways_vanilla:drop_pod_launcher[facing=%s,half=upper]" % BACK[forward]
        fittings[across(site, r, 3, 3)] = "create:mechanical_piston[facing=down,axis_along_first=%s]" % first
        for u in [4, 5]:
            fittings[across(site, r, u, 3)] = "create:piston_extension_pole[facing=down]"
        clutch = across(site, r + 1, 3, 3)
        fittings[clutch] = "create:gearshift[axis=%s]" % axis
        fittings[across(site, r + 1, 4, 3)] = "minecraft:lever[face=floor,facing=%s]" % forward

    for r in [-3, 0, 1, 4]:
        fittings[across(site, r, 3, 3)] = "create:shaft[axis=%s]" % axis
    shaft = across(site, -4, 3, 3)
    keep.append(shaft)

    # Both upper tube cells receive the same pulse as their lower control.
    wire = {}
    for r in range(-2, 4):
        cell = across(site, r, 0, 2)
        keep.append(cell)
        sides = {right: "side"}
        if r != -2:
            sides[left] = "side"
        if r in [-2, 2]:
            sides[forward] = "side"
        wire[cell] = dust(sides)
        fittings[across(site, r, -1, 2)] = wall
    terminal = across(site, 4, 0, 2)
    keep.append(terminal)
    parts = hull(site, 7, 5, 6, keep = keep)
    parts.extend(door(site))
    parts.append(blocks("launch gates", gates, labels = ["drop_pod_launcher"]))
    parts.append(blocks("launch tubes and loading platform", fittings))
    parts.append(blocks("launch wiring", wire))
    parts.append(blocks("launch input", {terminal: "create:redstone_link[facing=up,receiver=true]"},
                        labels = ["terminal"]))
    parts.append(blocks("loading drive", {shaft: "create:shaft[axis=%s]" % axis}, labels = ["drive", "rotation_consumer"]))
    return parts
