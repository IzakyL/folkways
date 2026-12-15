load("folkways_vanilla:ship_kit.star", "across", "door", "doorway", "hull", "left", "way")

accepts = ["zone"]
knobs = [count("barrels", 2, 3, default = 2, icon = "createbigcannons:bronze_cannon_barrel")]
lang = {
    "en_us": {"title": "Gun deck", "barrels": "Barrel length"},
    "zh_cn": {"title": "炮甲板", "barrels": "炮管长度"},
    "zh_hk": {"title": "炮甲板", "barrels": "炮管長度"},
    "zh_tw": {"title": "砲甲板", "barrels": "砲管長度"},
}

def ports(site):
    return [port("door", "walk", "south", point(0, 0, 0)),
            port("hoist", "hoist", "down", point(1, -1, -4))]

def draw(site):
    forward = way(site)
    crank = across(site, 0, -1, 4)
    # The magazine supplies the last chute at this port. Without it the ready rack retains its contents.
    hoist = across(site, 1, -1, 4)
    opening = [across(site, r, u, 6) for r in range(-2, 3) for u in range(1, 4)]
    parts = hull(site, 5, 6, 4, keep = doorway(site) + [crank, hoist] + opening)
    parts.extend(door(site))
    parts.append(blocks("director", {across(site, 1, 0, 3): "folkways_vanilla:gun_director[facing=%s]" % forward},
                        labels = ["gun_deck"]))
    parts.append(blocks("seat", {across(site, 1, 0, 2): "create:brown_seat"}, labels = ["seat"]))
    parts.append(blocks("ready rack", {across(site, 1, 0, 4): "minecraft:barrel[facing=up]"}))
    parts.append(blocks("mount", {
        across(site, 0, 0, 4): "createbigcannons:cannon_mount[facing=%s,vertical_direction=down]" % forward,
        crank: "create:hand_crank[facing=down]",
        across(site, -1, 0, 4): "create:hand_crank[facing=%s]" % left(site),
    }))
    tube = {
        across(site, 0, 2, 3): "createbigcannons:bronze_quickfiring_breech[facing=%s]" % forward,
        across(site, 0, 2, 4): "createbigcannons:bronze_cannon_chamber[facing=%s]" % forward,
    }
    for i in range(site.count("barrels")):
        tube[across(site, 0, 2, 5 + i)] = "createbigcannons:bronze_cannon_barrel[facing=%s]" % forward
    parts.append(blocks("cannon", tube))
    parts.append(blocks("assembly", {across(site, 0, 0, 3): "minecraft:redstone_block"}))
    return parts
