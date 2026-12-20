load("folkways_vanilla:ship_kit.star", "BRASS", "ENVELOPE", "POST")

# A rigid envelope with four gas cells. The helm can trim both pitch and roll by heating each cell separately.
accepts = ["zone"]
knobs = [
    count("length", 33, 57, default = 49, icon = "aeronautics:white_envelope"),
    count("radius", 6, 10, default = 9, icon = "aeronautics:cyan_envelope"),
]
lang = {
    "en_us": {"title": "Rigid airship envelope", "length": "Length", "radius": "Radius"},
    "zh_cn": {"title": "硬式飞艇气囊", "length": "长度", "radius": "半径"},
    "zh_hk": {"title": "硬式飛船氣囊", "length": "長度", "radius": "半徑"},
    "zh_tw": {"title": "硬式飛船氣囊", "length": "長度", "radius": "半徑"},
}

def ports(site):
    return [port("mast", "mount", "down", point(0, 0, 0)),
            port("tail", "mount", "south", point(0, site.count("radius") + 1, site.count("length") // 2))]

def section(z, bow, stern, radius):
    # A full, rounded bow, a parallel middle and a longer taper towards the tail.
    if z < -(bow // 2):
        run = bow - bow // 2
        d = -z - bow // 2
        return max(1, radius - (radius * d * d * d // (run * run * run)))
    if z > stern // 3:
        run = stern - stern // 3
        d = z - stern // 3
        return max(1, radius - (radius * d * d // (run * run)))
    return radius

def draw(site):
    length = site.count("length")
    radius = site.count("radius")
    axis = radius + 1
    stern = length // 2
    bow = length - stern - 1
    radii = [section(z, bow, stern, radius) for z in range(-bow, stern + 1)]
    skin = {}
    for i in range(length):
        z = i - bow
        r = radii[i]
        smaller = min(radii[i - 1], radii[i + 1]) if i > 0 and i + 1 < length else 0
        for x in range(r + 1):
            for y in range(r + 1):
                squared = x * x + y * y
                if squared > r * (r + 1):
                    continue
                # Keep the two central bulkheads, every step between sections and a continuous ring of cloth.
                outer = (x + 1) * (x + 1) + (y + 1) * (y + 1)
                if x and z and squared <= smaller * (smaller + 1) and outer <= r * (r + 1):
                    continue
                cloth = ENVELOPE
                if z % 6 == 0 or x == 0:
                    cloth = "aeronautics:light_gray_envelope"
                if y <= 1 or z in [-bow + 3, stern - 9]:
                    cloth = "aeronautics:blue_envelope" if y == 0 else "aeronautics:cyan_envelope"
                for dx in [-x, x]:
                    for dy in [-y, y]:
                        skin[point(dx, axis + dy, z)] = cloth
    skin[point(0, axis, stern)] = BRASS

    # Each burner replaces a floor block, with a receiver hanging underneath clear of the central rail.
    burners = {}
    terminals = {}
    offset = length // 8
    for x in [-2, 2]:
        for z in [-offset, offset]:
            at = point(x, 1, z)
            skin.pop(at)
            skin.pop(point(x, 2, z), None)  # The smallest radius has a double layer here.
            burners[at] = "aeronautics:adjustable_burner[powered=false,variant=fire]"
            terminals[point(x, 0, z)] = "create:redstone_link[facing=down,receiver=true,powered=false]"
    return [
        blocks("rail", {point(0, 0, z): POST for z in range(-offset, offset + 1)}),
        blocks("envelope", skin, labels = ["balloon"]),
        blocks("burners", burners, labels = ["burner"]),
        blocks("terminals", terminals, labels = ["terminal"]),
    ]
