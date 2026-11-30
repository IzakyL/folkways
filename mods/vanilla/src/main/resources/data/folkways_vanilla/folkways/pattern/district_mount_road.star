# A deck joins the painted rock through a beam or a side hanger. The
# standing column remains open, including the space above each stair tread.
def mounted_road(site):
    a = site.anchors[0]
    lower = a
    for anchor in site.anchors:
        if anchor[1] > a[1]:
            a = anchor
        if anchor[1] < lower[1]:
            lower = anchor
    x, y, z = a
    zone = site.zone
    material = ["minecraft:oak_planks"]
    out = [part("deck", zone.at(y = -1), ["minecraft:stone_bricks"])]
    if site.mount == "wall":
        if x != 0:
            out.append(part("beam", zone.at(x = min(x + 1, 0) if x < 0 else 0, y = y).sized(width = max(x, -x)), material))
        else:
            out.append(part("beam", zone.at(z = min(z + 1, 0) if z < 0 else 0, y = y).sized(depth = max(z, -z)), material))
        drop = y - lower[1]
        dx = -1 if x > 0 else 1 if x < 0 else 0
        dz = -1 if z > 0 else 1 if z < 0 else 0
        for step in range(1, drop + 1):
            brace = zone.at(x = x + dx * step, y = y - drop + step - 1, z = z + dz * step).sized(height = 2)
            out.append(part("diagonal_brace", brace, material))
    else:
        out.append(part("hanger", zone.at(x = x, y = -1, z = z).sized(height = y + 1), material))
        if x != 0:
            out.append(part("hanger_beam", zone.at(x = min(x, 0), y = -1).sized(width = max(x, -x) + 1), material))
        else:
            out.append(part("hanger_beam", zone.at(z = min(z, 0), y = -1).sized(depth = max(z, -z) + 1), material))
    return out
