load("folkways_vanilla:ship_kit.star", "BACK", "BRASS", "COPPER", "POST", "RIGHT", "SAIL", "WINDOW", "across",
     "axis_of", "way")

# A pusher on the aft face of an outrigger. The shaft runs straight through the fairing to the bearing.
# A receiver on the clutch lets the helm stop each propeller independently.
accepts = ["zone"]
knobs = [count("radius", 2, 4, default = 3, icon = "create:white_sail")]
lang = {
    "en_us": {"title": "Pusher nacelle", "radius": "Propeller radius"},
    "zh_cn": {"title": "推进吊舱", "radius": "螺旋桨半径"},
    "zh_hk": {"title": "推進吊艙", "radius": "螺旋槳半徑"},
    "zh_tw": {"title": "推進吊艙", "radius": "螺旋槳半徑"},
}

def ports(site):
    return [port("drive", "shaft", "north", point(0, 0, 0), spin = "clockwise"),
            port("strut", "mount", "north", point(0, 0, 0))]

def draw(site):
    aft = BACK[way(site)]
    axis = axis_of(aft)
    shaft = "create:shaft[axis=%s]" % axis
    drive = {across(site, 0, 0, -z): shaft for z in range(2, 6)}
    drive[across(site, 0, 0, -1)] = "create:clutch[axis=%s,powered=false]" % axis
    terminal = across(site, 1, 0, -1)
    casing = {}
    for z in range(1, 6):
        for r, u in [(-1, 0), (1, 0), (0, -1), (0, 1)]:
            at = across(site, r, u, -z)
            if at != terminal:
                casing[at] = BRASS if z in [1, 5] else COPPER if u else WINDOW if z == 3 else POST

    # Reserve the swept area and a margin so the sails cannot take adjacent blocks with them.
    radius = site.count("radius")
    blades = {}
    clear = {}
    for r in range(-radius - 1, radius + 2):
        for u in range(-radius - 1, radius + 2):
            if r == 0 and u == 0:
                continue
            at = across(site, r, u, -7)
            if (r == 0 or u == 0) and max(r, -r, u, -u) <= radius:
                blades[at] = "%s[facing=%s]" % (SAIL, aft)
            else:
                clear[at] = "minecraft:air"
    return [
        blocks("nacelle", casing),
        blocks("drive", {point(0, 0, 0): shaft}, labels = ["drive", "rotation_consumer"]),
        blocks("drive train", drive),
        blocks("terminal", {terminal: "create:redstone_link[facing=%s,receiver=true,powered=false]" % RIGHT[way(site)]},
               labels = ["terminal"]),
        blocks("bearing", {across(site, 0, 0, -6): "aeronautics:propeller_bearing[facing=%s]" % aft},
               labels = ["propeller"]),
        blocks("hub", {across(site, 0, 0, -7): BRASS}),
        blocks("blades", blades),
        blocks("clearance", clear),
    ]
