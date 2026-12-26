accepts = ["zone"]
knobs = [items("surface", ["minecraft:stone_bricks", "minecraft:bricks", "minecraft:smooth_stone"],
    default = ["minecraft:stone_bricks"])]
lang = {
    "en_us": {"title": "District road", "surface": "Surface"},
    "zh_cn": {"title": "区划道路", "surface": "路面"},
    "zh_hk": {"title": "區劃道路", "surface": "路面"},
    "zh_tw": {"title": "區劃道路", "surface": "路面"},
}

def draw(site):
    # A graded segment is marked at its finished standing height, not the ground under it.
    if site.anchors:
        deck = site.zone.at(y = -1).sized(height = 1)
        out = []
        # Anchors mark the original terrain, so the road can meet an existing lower street without a cliff.
        cut = max([anchor[1] + 1 for anchor in site.anchors])
        if cut > 0:
            clearing = terrain(site.zone.at(y = 0).sized(height = cut + 2), of = "solid|replaceable")
            if clearing != None:
                out.append(clear("cutting", clearing))
        else:
            below = fill_below(deck, max = 6)
            if below != None:
                out.append(part("foundation", below, ["minecraft:stone_bricks"]))
        out.append(part("paving", deck, site.items("surface")))
        return out
    return [part("paving", conform(box(site.zone.sized(height = 1)), offset = -1), site.items("surface"))]
