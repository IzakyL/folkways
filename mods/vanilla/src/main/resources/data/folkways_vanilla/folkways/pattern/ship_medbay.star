load("folkways_vanilla:ship_kit.star", "LAMP", "across", "door", "doorway", "hull", "way")

accepts = ["zone"]
knobs = [count("beds", 1, 2, default = 2, icon = "minecraft:white_bed")]
lang = {
    "en_us": {"title": "Medbay", "beds": "Beds"},
    "zh_cn": {"title": "医务室", "beds": "床位数"},
    "zh_hk": {"title": "醫療室", "beds": "病床數量"},
    "zh_tw": {"title": "醫務室", "beds": "床位數"},
}

def ports(site):
    return [port("door", "walk", "south", point(0, 0, 0))]

def draw(site):
    parts = hull(site, 3, 5, 3, keep = doorway(site), windows = {"left": [1], "right": [1]})
    parts.extend(door(site))
    beds = {}
    for i in range(site.count("beds")):
        for f, part in [(2, "foot"), (3, "head")]:
            beds[across(site, 2 * i - 1, 0, f)] = "minecraft:white_bed[facing=%s,part=%s]" % (way(site), part)
    parts.append(blocks("beds", beds, labels = ["bed"]))
    parts.append(blocks("supplies", {across(site, 0, 0, 4): "minecraft:barrel[facing=up]"}))
    parts.append(blocks("brewing stand", {across(site, 0, 1, 4): "minecraft:brewing_stand"}, labels = ["medbay"]))
    parts.append(blocks("lamp", {across(site, 0, 2, 2): LAMP}))
    return parts
