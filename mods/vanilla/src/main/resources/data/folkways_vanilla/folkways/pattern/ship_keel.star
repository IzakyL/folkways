load("folkways_vanilla:ship_kit.star", "BACK", "BRASS", "COPPER", "LAMP", "PLANK", "POST", "RIGHT", "TRIM", "WINDOW",
     "across", "axis_of", "way")

# The gondola carries its own engine. Two right-angle turns bring each shaft out at an aft-facing mount.
accepts = ["zone"]
knobs = [
    count("length", 12, 28, default = 16, icon = "minecraft:spruce_planks"),
    count("span", 6, 12, default = 8, icon = "create:shaft"),
]
lang = {
    "en_us": {"title": "Keel gallery", "length": "Keel length", "span": "Outrigger reach"},
    "zh_cn": {"title": "龙骨长廊", "length": "龙骨长度", "span": "侧架伸出距离"},
    "zh_hk": {"title": "龍骨長廊", "length": "龍骨長度", "span": "側架伸出距離"},
    "zh_tw": {"title": "龍骨長廊", "length": "龍骨長度", "span": "側架伸出距離"},
}

def ports(site):
    length = site.count("length")
    bow = length // 2
    result = [port("bridge", "walk", "north", point(0, 0, -bow)),
              port("mast", "mount", "up", point(0, 6, 0))]
    for side, sign in [("port", -1), ("starboard", 1)]:
        socket = point(sign * site.count("span"), 0, length - bow)
        result.extend([port(side, "mount", "south", socket),
                       port(side + "_drive", "shaft", "south", socket, spin = "counter-clockwise")])
    return result

def draw(site):
    length = site.count("length")
    bow = length // 2
    stern = length - bow
    span = site.count("span")
    gallery = {}
    for z in range(-bow, stern + 1):
        for x in range(-3, 4):
            side = x in [-3, 3]
            gallery[across(site, x, -1, -z)] = COPPER if side else PLANK
            gallery[across(site, x, 3, -z)] = POST if side else TRIM
            if x in [-1, 0, 1]:
                gallery[across(site, x, -2, -z)] = POST
            if side or z in [-bow, stern]:
                for y in range(3):
                    if z == -bow and x == 0 and y < 2:
                        continue
                    if side and z == stern - 1 and y == 0:
                        continue
                    rib = side and (z + bow) % 4 == 0
                    gallery[across(site, x, y, -z)] = BRASS if rib else POST if y == 0 else WINDOW
    for z in range(2 - bow, stern - 2, 4):
        gallery[across(site, 0, 2, -z)] = LAMP

    # Keep the shared mounting layer narrow so burner controls can sit beside the spine.
    for z in range(-3, 4):
        gallery[across(site, 0, 6, -z)] = POST
        if z in [-3, 0, 3]:
            gallery[across(site, 0, 5, -z)] = POST
            gallery[across(site, 0, 4, -z)] = BRASS

    aft = BACK[way(site)]
    cross_shaft = "create:shaft[axis=%s]" % axis_of(RIGHT[way(site)])
    gearbox = "create:gearbox[axis=y]"
    drive = {across(site, 0, 0, 1 - stern): gearbox}
    outlets = {}
    for sign in [-1, 1]:
        for x in range(1, span + 1):
            drive[across(site, sign * x, 0, 1 - stern)] = gearbox if x == span else cross_shaft
            if x > 3:
                gallery[across(site, sign * x, 1, 1 - stern)] = COPPER
                gallery[across(site, sign * x, 0, 2 - stern)] = POST if x < span else BRASS
        outlets[across(site, sign * span, 0, -stern)] = "create:shaft[axis=%s]" % axis_of(aft)
    return [
        blocks("gallery", gallery),
        blocks("engine", {across(site, 0, 0, 2 - stern): "simulated:orange_portable_engine[facing=%s,lit=false]" % aft},
               labels = ["engine"]),
        blocks("fuel hopper", {across(site, 0, 1, 2 - stern): "minecraft:hopper[facing=down,enabled=true]"}),
        blocks("transmission", drive),
        blocks("drive", outlets, labels = ["drive", "rotation_source"]),
    ]
