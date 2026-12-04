load("folkways_vanilla:ship_kit.star", "BACK", "across", "door", "room", "way")

accepts = ["socket"]
lang = {
    "en_us": {"title": "Drop pod bay"},
    "zh_cn": {"title": "空降舱机库"},
    "zh_hk": {"title": "空降艙機庫"},
    "zh_tw": {"title": "空降艙機庫"},
}

def draw(site):
    keep = [across(site, 0, 0, 0), across(site, 0, 1, 0)]
    for r in [-1, 1]:
        keep.append(across(site, r, 3, 3))
    parts = room(site, 3, 4, 3, "minecraft:spruce_planks", "minecraft:spruce_planks",
                 "minecraft:spruce_slab", keep = keep)
    parts.extend(door(site, "minecraft:spruce_door"))
    facing = BACK[way(site)]
    parts.append(blocks("launchers", {
        across(site, -1, 0, 3): "folkways_vanilla:drop_pod_launcher[facing=%s]" % facing,
        across(site, 1, 0, 3): "folkways_vanilla:drop_pod_launcher[facing=%s]" % facing,
    }))
    return parts
