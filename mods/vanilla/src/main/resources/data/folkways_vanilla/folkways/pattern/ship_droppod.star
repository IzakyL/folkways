load("folkways_vanilla:ship_kit.star", "BACK", "across", "door", "doorway", "hull", "way")

accepts = ["zone"]
lang = {
    "en_us": {"title": "Drop pod bay"},
    "zh_cn": {"title": "空投舱室"},
    "zh_hk": {"title": "空投艙室"},
    "zh_tw": {"title": "空投艙室"},
}

def ports(site):
    return [port("door", "walk", "south", point(0, 0, 0))]

def draw(site):
    keep = doorway(site)
    tubes = []
    racks = {}
    facing = BACK[way(site)]
    for r in [-2, 2]:
        lower = across(site, r, -1, 3)
        keep.append(lower)
        tube = "folkways_vanilla:drop_pod_launcher[facing=%s,half=%s]"
        tubes.append(blocks("launch tube", {lower: tube % (facing, "lower")},
                            labels = ["drop_pod_launcher"]))
        tubes.append(blocks("tube top", {across(site, r, 0, 3): tube % (facing, "upper")}))
        racks[across(site, r, 0, 4)] = "minecraft:barrel[facing=up]"

    parts = hull(site, 7, 5, 4, keep = keep, windows = {"front": [1, 2]})
    parts.extend(door(site))
    parts.extend(tubes)
    parts.append(blocks("pod racks", racks))
    return parts
