load("folkways_vanilla:ship_kit.star", "PLANK", "across", "door", "doorway", "hull", "way")

accepts = ["zone"]
knobs = [count("mast", 1, 5, default = 3, icon = "minecraft:spyglass")]
lang = {
    "en_us": {"title": "Lookout", "mast": "Platform height"},
    "zh_cn": {"title": "瞭望台", "mast": "平台高度"},
    "zh_hk": {"title": "瞭望台", "mast": "平台高度"},
    "zh_tw": {"title": "瞭望台", "mast": "平台高度"},
}

def ports(site):
    return [port("door", "walk", "south", point(0, 0, 0))]

def draw(site):
    mast = site.count("mast")
    band = [mast, mast + 1]
    parts = hull(site, 3, mast + 5, mast + 3, keep = doorway(site),
                 windows = {"left": band, "right": band, "front": band})
    parts.extend(door(site))
    stairs = "minecraft:spruce_stairs[facing=%s]" % way(site)
    parts.append(blocks("stairs", {across(site, r, u, u + 2): stairs for r in [-1, 0, 1] for u in range(mast)}))
    parts.append(blocks("platform", {across(site, r, mast - 1, mast + f): PLANK
                                     for r in [-1, 0, 1] for f in [2, 3, 4]}))
    parts.append(blocks("seat", {across(site, 0, mast, mast + 3): "create:brown_seat"}, labels = ["seat"]))
    scope = "folkways_vanilla:spotting_scope[facing=%s]" % way(site)
    parts.append(blocks("scope", {across(site, 0, mast, mast + 4): scope}, labels = ["lookout"]))
    return parts
