load("folkways_vanilla:ship_kit.star", "BACK", "LAMP", "across", "door", "doorway", "hull", "way")

accepts = ["zone"]
knobs = [count("racks", 1, 2, default = 2, icon = "minecraft:tnt")]
lang = {
    "en_us": {"title": "Bomb bay", "racks": "Bomb racks"},
    "zh_cn": {"title": "炸弹舱", "racks": "炸弹挂架数量"},
    "zh_hk": {"title": "炸彈艙", "racks": "炸彈掛架數量"},
    "zh_tw": {"title": "炸彈艙", "racks": "炸彈掛架數量"},
}

def ports(site):
    return [port("door", "walk", "south", point(0, 0, 0))]

def draw(site):
    # Leave a clear aisle between the racks for loading either one.
    sides = [-1, 1] if site.count("racks") == 2 else [-1]
    racks = {across(site, r, 1, 3): "folkways_vanilla:bomb_rack[facing=%s]" % BACK[way(site)] for r in sides}
    doors = {across(site, r, -1, 3): "minecraft:iron_trapdoor[facing=%s,half=bottom]" % way(site) for r in sides}
    parts = hull(site, 3, 5, 3, keep = doorway(site) + list(doors.keys()), windows = {"front": [1]})
    parts.extend(door(site))
    parts.append(blocks("racks", racks, labels = ["bomb_bay"]))
    parts.append(blocks("hatches", doors))
    parts.append(blocks("lamp", {across(site, 0, 2, 2): LAMP}))
    return parts
