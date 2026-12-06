load("folkways_vanilla:ship_kit.star", "CASING", "COPPER", "LAMP", "RIGHT", "across", "axis_of", "door", "doorway",
     "hull", "way")

# The ship's power room: a portable engine burns fuel fed through the hopper above it and turns a gearbox that
# sends the drive out through the room's three walls, each a shaft socket the ship's engines and bays join. The
# crew walks in through the door to refuel it; a barrel beside it holds the fuel.
accepts = ["zone"]
lang = {
    "en_us": {"title": "Ship power room"},
    "zh_cn": {"title": "船只动力舱"},
    "zh_hk": {"title": "船隻動力艙"},
    "zh_tw": {"title": "船隻動力艙"},
}

def ports(site):
    return [port("door", "walk", "south", point(0, 0, 0)),
            port("front_drive", "shaft", "north", point(0, 0, -5), spin = "clockwise"),
            port("left_drive", "shaft", "west", point(-2, 0, -4), spin = "counter-clockwise"),
            port("right_drive", "shaft", "east", point(2, 0, -4), spin = "counter-clockwise"),
            port("front_mount", "mount", "north", point(0, 0, -5)),
            port("left_mount", "mount", "west", point(-2, 0, -4)),
            port("right_mount", "mount", "east", point(2, 0, -4))]

def draw(site):
    forward = way(site)
    along = axis_of(forward)
    sideways = axis_of(RIGHT[forward])
    outlets = {across(site, 0, 0, 5): "create:shaft[axis=%s]" % along,
               across(site, -2, 0, 4): "create:shaft[axis=%s]" % sideways,
               across(site, 2, 0, 4): "create:shaft[axis=%s]" % sideways}
    parts = hull(site, 3, 5, 3, keep = doorway(site) + list(outlets.keys()),
                 windows = {"left": [1], "right": [1]}, plinth = CASING)
    parts.extend(door(site))
    parts.append(blocks("engine", {across(site, 0, 0, 3): "simulated:orange_portable_engine[facing=%s,lit=false]"
                                   % forward}, labels = ["engine"]))
    parts.append(blocks("fuel hopper", {across(site, 0, 1, 3): "minecraft:hopper[facing=down,enabled=true]"}))
    parts.append(blocks("gearbox", {across(site, 0, 0, 4): "create:gearbox[axis=y]"}))
    parts.append(blocks("shafts", {across(site, -1, 0, 4): "create:shaft[axis=%s]" % sideways,
                                   across(site, 1, 0, 4): "create:shaft[axis=%s]" % sideways}))
    parts.append(blocks("drive", outlets, labels = ["drive", "rotation_source"]))
    parts.append(blocks("fuel store", {across(site, -1, 0, 3): "minecraft:barrel[facing=up,open=false]",
                                       across(site, 1, 0, 3): COPPER}))
    parts.append(blocks("lamp", {across(site, 0, 2, 2): LAMP}))
    return parts
