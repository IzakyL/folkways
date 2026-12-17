load("folkways_vanilla:ship_kit.star", "BRASS", "COPPER", "GLASS", "across", "axis_of", "way")

# A gearbox reverses rotation between two opposite shaft ends. Viewed from outside, both ports turn
# counter-clockwise and mate with the clockwise front drive and propeller sockets.
accepts = ["zone"]
lang = {
    "en_us": {"title": "Reversing gearbox"},
    "zh_cn": {"title": "反向齿轮箱"},
    "zh_hk": {"title": "反向齒輪箱"},
    "zh_tw": {"title": "反向齒輪箱"},
}

def ports(site):
    return [port("input", "shaft", "south", point(0, 0, 0), spin = "counter-clockwise"),
            port("output", "shaft", "north", point(0, 0, -2), spin = "counter-clockwise"),
            port("back_mount", "mount", "south", point(0, 0, 0)),
            port("front_mount", "mount", "north", point(0, 0, -2))]

def draw(site):
    shaft = "create:shaft[axis=%s]" % axis_of(way(site))
    shell = {}
    for r in [-1, 0, 1]:
        for u in [-1, 0, 1]:
            if r == 0 and u == 0:
                continue
            shell[across(site, r, u, 1)] = GLASS if u == 0 else BRASS if r == 0 else COPPER
    return [
        blocks("drive", {across(site, 0, 0, f): shaft for f in [0, 2]}, labels = ["drive"]),
        blocks("reverser", {across(site, 0, 0, 1): "create:gearbox[axis=y]"}),
        blocks("shell", shell),
    ]
