# A drive line along a route the ship planned: shafts on the straight and a gearbox at each turn. The first and
# last points are the shaft sockets it joins.
accepts = ["path"]
lang = {
    "en_us": {"title": "Ship drive shaft"},
    "zh_cn": {"title": "船内传动轴"},
    "zh_hk": {"title": "船內傳動軸"},
    "zh_tw": {"title": "船內傳動軸"},
}

def axis(a, b):
    if a.x != b.x:
        return "x"
    if a.y != b.y:
        return "y"
    return "z"

def draw(site):
    points = site.path.points
    laid = {}
    for i in range(1, len(points) - 1):
        into = axis(points[i - 1], points[i])
        out = axis(points[i], points[i + 1])
        if into == out:
            laid[points[i]] = "create:shaft[axis=%s]" % into
        else:
            # A gearbox turns the drive across the axis it does not carry.
            rest = [a for a in ["x", "y", "z"] if a != into and a != out][0]
            laid[points[i]] = "create:gearbox[axis=%s]" % rest
    return [blocks("shaft", laid, labels = ["drive"])]
