# A redstone line along a route the ship planned, kept to one level and away from other redstone: dust on a
# support, with a repeater on a straight stretch before the signal runs out. The first and last points are the
# sockets it joins; the line points into both.
accepts = ["path"]
lang = {
    "en_us": {"title": "Ship redstone line"},
    "zh_cn": {"title": "船内红石线"},
    "zh_hk": {"title": "船內紅石線"},
    "zh_tw": {"title": "船內紅石線"},
}

def heading(a, b):
    if b.x > a.x:
        return "east"
    if b.x < a.x:
        return "west"
    if b.z > a.z:
        return "south"
    return "north"

def draw(site):
    points = site.path.points
    dust = {}
    repeaters = {}
    support = {}
    run = 0
    for i in range(1, len(points) - 1):
        previous, here, after = points[i - 1], points[i], points[i + 1]
        under = point(here.x, here.y - 1, here.z)
        if site.matches(under, "air"):
            support[under] = "minecraft:smooth_stone"
        back = heading(here, previous)
        ahead = heading(here, after)
        straight = (here.x - previous.x, here.z - previous.z) == (after.x - here.x, after.z - here.z)
        if run >= 13 and straight and i < len(points) - 2:
            # A repeater faces the way its signal comes from.
            repeaters[here] = "minecraft:repeater[facing=%s,delay=1]" % back
            run = 0
            continue
        sides = {"north": "none", "east": "none", "south": "none", "west": "none"}
        sides[back] = "side"
        sides[ahead] = "side"
        dust[here] = "minecraft:redstone_wire[north=%s,east=%s,south=%s,west=%s]" % (
            sides["north"], sides["east"], sides["south"], sides["west"])
        run += 1
    parts = [blocks("dust", dust, labels = ["redstone"])]
    if repeaters:
        parts.append(blocks("repeater", repeaters, labels = ["redstone"]))
    if support:
        parts.append(blocks("support", support))
    return parts
