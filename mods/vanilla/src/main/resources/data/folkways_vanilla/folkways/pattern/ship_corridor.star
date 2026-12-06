# A ship's corridor along a route the ship planned through its own cells: a floor wherever the route runs over
# nothing, and a stair wherever it climbs or drops a cell. The first and last points are the sockets it joins.
accepts = ["path"]
lang = {
    "en_us": {"title": "Ship corridor"},
    "zh_cn": {"title": "船内走廊"},
    "zh_hk": {"title": "船內走廊"},
    "zh_tw": {"title": "船內走廊"},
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
    stairs = {}
    for i in range(1, len(points) - 2):
        a, b = points[i], points[i + 1]
        if b.y == a.y + 1 and site.matches(point(b.x, a.y, b.z), "air"):
            stairs[point(b.x, a.y, b.z)] = "minecraft:spruce_stairs[facing=%s,half=bottom]" % heading(a, b)
        elif b.y == a.y - 1 and site.matches(point(a.x, b.y, a.z), "air"):
            stairs[point(a.x, b.y, a.z)] = "minecraft:spruce_stairs[facing=%s,half=bottom]" % heading(b, a)
    floor = {}
    for p in points[1:len(points) - 1]:
        under = point(p.x, p.y - 1, p.z)
        if under not in stairs and site.matches(under, "air"):
            floor[under] = "minecraft:spruce_planks"
    parts = []
    if floor:
        parts.append(blocks("floor", floor, labels = ["corridor"]))
    if stairs:
        parts.append(blocks("stairs", stairs, labels = ["corridor"]))
    if not parts:
        # The route runs over the deck all the way: a rug marks it.
        parts.append(blocks("runner", {p: "minecraft:brown_carpet" for p in points[1:len(points) - 1]},
                            labels = ["corridor"]))
    return parts
