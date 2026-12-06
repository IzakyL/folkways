load("folkways_vanilla:ship_kit.star", "CASING", "COPPER", "FRAME", "GLASS", "RIGHT", "SAIL", "across", "axis_of",
     "way")

# A propeller engine for a ship's deck edge: the drive comes in at the nacelle's back, runs through a clutch and
# climbs through two gearboxes to a propeller bearing, whose sails assemble into a spinning propeller as soon as the
# drive turns. The drive end is the engine's shaft socket and the redstone link on the clutch its terminal: the helm
# links it wirelessly, and powering it opens the clutch and stops the propeller.
accepts = ["zone"]
lang = {
    "en_us": {"title": "Propeller engine"},
    "zh_cn": {"title": "螺旋桨引擎"},
    "zh_hk": {"title": "螺旋槳引擎"},
    "zh_tw": {"title": "螺旋槳引擎"},
}

def ports(site):
    return [port("drive", "shaft", "south", point(0, 0, 0), spin = "clockwise"),
            port("mount", "mount", "south", point(0, 0, 0))]

def draw(site):
    forward = way(site)
    along = axis_of(forward)
    sideways = axis_of(RIGHT[forward])
    drive = {
        across(site, 0, 0, 1): "create:clutch[axis=%s,powered=false]" % along,
        across(site, 0, 0, 2): "create:gearbox[axis=%s]" % sideways,
        across(site, 0, 1, 2): "create:shaft[axis=y]",
        across(site, 0, 2, 2): "create:gearbox[axis=%s]" % sideways,
        across(site, 0, 2, 3): "create:shaft[axis=%s]" % along,
    }
    terminal = across(site, 1, 0, 1)
    # The nacelle: casing rounded off at the top, with a window onto the drive train.
    nacelle = {}
    for f in range(1, 4):
        for r in [-1, 0, 1]:
            for u in range(0, 4):
                at = across(site, r, u, f)
                if at in drive or at == terminal or (u == 3 and r != 0):
                    continue
                nacelle[at] = GLASS if r == -1 and u in [1, 2] and f == 2 else CASING
    ring = {across(site, r, u, 4): COPPER for r, u in [(-1, 2), (1, 2), (0, 1), (0, 3)]}
    # The propeller: a hub on the bearing, four sail blades and sail frames between them. A sail holds on to every
    # block beside it in its own plane, so the ring around the propeller is kept clear.
    blades = {}
    clear = {}
    for r in range(-2, 3):
        for u in range(0, 5):
            at = across(site, r, u, 5)
            if r in [-2, 2] or u in [0, 4]:
                clear[at] = "minecraft:air"
            elif r == 0 or u == 2:
                if r != 0 or u != 2:
                    blades[at] = "%s[facing=%s]" % (SAIL, forward)
            else:
                blades[at] = "%s[facing=%s]" % (FRAME, forward)
    return [
        blocks("nacelle", nacelle),
        blocks("bearing ring", ring),
        blocks("drive", {across(site, 0, 0, 0): "create:shaft[axis=%s]" % along}, labels = ["drive", "rotation_consumer"]),
        blocks("drive train", drive),
        blocks("terminal", {terminal: "create:redstone_link[facing=%s,receiver=true,powered=false]" % RIGHT[forward]},
               labels = ["terminal"]),
        blocks("bearing", {across(site, 0, 2, 4): "aeronautics:propeller_bearing[facing=%s]" % forward},
               labels = ["propeller"]),
        blocks("hub", {across(site, 0, 2, 5): CASING}),
        blocks("blades", blades),
        blocks("clearance", clear),
    ]
