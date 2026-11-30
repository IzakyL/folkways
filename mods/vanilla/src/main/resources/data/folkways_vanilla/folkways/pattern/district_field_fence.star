load("folkways_vanilla:field_fence.star", "CROPS", "connected", "materials")

# One line of a field district's fence, marked on the ground cells it stands on in the order they run.
accepts = ["path", "zone"]
knobs = [choice("crop", CROPS, default = "minecraft:wheat", icon = "minecraft:oak_fence")]
lang = {
    "en_us": {"title": "Field fence", "crop": "Crop"},
    "zh_cn": {"title": "田地围栏", "crop": "作物"},
    "zh_hk": {"title": "田地圍欄", "crop": "作物"},
    "zh_tw": {"title": "田地圍欄", "crop": "作物"},
}

# Posts stand at the corners, and no more than this many cells apart along a straight line.
SPACING = 5
SIDES = [(1, 0, "east"), (-1, 0, "west"), (0, 1, "south"), (0, -1, "north")]

def step(points, i, j):
    return (points[j].x - points[i].x, points[j].z - points[i].z)

def turns(points, i):
    if i == 0 or i == len(points) - 1:
        return False
    a = points[i - 1]
    b = points[i + 1]
    return a.x != b.x and a.z != b.z

def straight(points, i, way):
    # How many steps the line runs straight from cell i, back (way -1) or on (way 1).
    count = 0
    j = i
    heading = None
    for _ in range(len(points)):
        k = j + way
        if k < 0 or k >= len(points):
            break
        here = step(points, j, k)
        if heading != None and here != heading:
            break
        heading = here
        count += 1
        j = k
    return count

def corner(points, i):
    # A turn between two straight runs; the zigzag of a diagonal edge is all rail.
    return turns(points, i) and straight(points, i, -1) >= 2 and straight(points, i, 1) >= 2

def posts(points):
    # Corners are posts; between them, and between a corner and the line's open end, posts stand evenly. An open
    # end meets a gate post or fence already standing, so it counts as a post one cell beyond the line.
    anchors = [-1] + [i for i in range(len(points)) if corner(points, i)] + [len(points)]
    found = {}
    for k in range(len(anchors) - 1):
        a = anchors[k]
        b = anchors[k + 1]
        if a >= 0:
            found[a] = True
        gaps = (b - a + SPACING - 1) // SPACING
        for j in range(1, gaps):
            found[a + (b - a) * j // gaps] = True
    return sorted(found.keys())

def draw(site):
    if site.path != None:
        points = site.path.points
    else:
        points = [point(0, 0, 0)]
    looks = materials(site.choice("crop"))
    ground = {(p.x, p.z): p.y for p in points}
    # A rail beside a higher one rises to meet it, so the fence runs on unbroken up a slope.
    tops = {}
    for i in range(len(points)):
        p = points[i]
        top = p.y
        for j in [i - 1, i + 1]:
            if j >= 0 and j < len(points):
                q = points[j]
                if (q.x - p.x) * (q.x - p.x) + (q.z - p.z) * (q.z - p.z) == 1:
                    top = max(top, min(q.y, p.y + 3))
        tops[(p.x, p.z)] = top
    standing = posts(points)
    laid = {}
    for i in range(len(points)):
        p = points[i]
        top = tops[(p.x, p.z)]
        if i in standing:
            for y in range(p.y, top + 1):
                laid[(p.x, y, p.z)] = looks["post"]
            if looks["cap"] != None:
                laid[(p.x, top + 1, p.z)] = looks["cap"]
            else:
                laid[(p.x, top + 1, p.z)] = looks["post"]
        else:
            for y in range(p.y, top + 1):
                laid[(p.x, y, p.z)] = "rail"
    cells = {}
    for (x, y, z), what in laid.items():
        if what == "rail":
            cells[point(x, y, z)] = connected(site, looks["rail"], laid, x, y, z, SIDES)
        else:
            cells[point(x, y, z)] = what
    report("posts", len(standing))
    return [blocks("fence", cells)]
