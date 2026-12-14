load("folkways_vanilla:ship_kit.star", "BRASS", "COPPER", "LAMP", "TRIM", "across", "axis_of", "way")

# A pair of these fits the power room's two side mounts. Keep the span in a single plane so the propeller
# still fits on the third mount. The gauge at the root reads the power room's shaft from above.
accepts = ["zone"]
knobs = [flag("red", default = False, icon = "minecraft:red_wool")]
lang = {
    "en_us": {"title": "Signal fin", "red": "Crimson sail"},
    "zh_cn": {"title": "信号尾翼", "red": "绯红帆面"},
    "zh_hk": {"title": "訊號尾翼", "red": "緋紅帆面"},
    "zh_tw": {"title": "訊號尾翼", "red": "緋紅帆面"},
}

def ports(site):
    return [port("mount", "mount", "south", point(0, 0, 0)),
            port("drive", "shaft", "south", point(0, 0, 0))]

def draw(site):
    axis = axis_of(way(site))
    first = "true" if axis == "x" else "false"
    gauge = "create:speedometer[facing=up,axis_along_first=%s]" % first
    colour = "minecraft:red_wool" if site.flag("red") else "minecraft:cyan_wool"
    spar = {}
    sail = {}
    # Each column starts on the rising spar. A white chevron distinguishes the canvas from the copper edges.
    for f, low, high in [(2, 0, 1), (3, 0, 3), (4, 0, 4), (5, 1, 5), (6, 1, 6), (7, 2, 7), (8, 4, 7), (9, 6, 8)]:
        spar[across(site, 0, low, f)] = BRASS if f in [2, 7] else TRIM
        spar[across(site, 0, high, f)] = COPPER
        for u in range(low + 1, high):
            stripe = u == f - 2 or (f == 4 and u == 3) or (f == 3 and u == 2)
            sail[across(site, 0, u, f)] = "minecraft:white_wool" if stripe else colour
    return [
        blocks("drive", {across(site, 0, 0, 0): "create:shaft[axis=%s]" % axis}, labels = ["drive"]),
        blocks("gauge", {across(site, 0, 0, 1): gauge}),
        blocks("spar", spar),
        blocks("sail", sail),
        blocks("light", {across(site, 0, 1, 7): LAMP}),
    ]
