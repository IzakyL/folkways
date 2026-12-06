load("folkways_vanilla:ship_kit.star", "LAMP", "across", "hull")

accepts = ["zone"]
knobs = [
    count("length", 4, 24, default = 8, icon = "minecraft:spruce_planks"),
    count("width", 1, 7, default = 3, icon = "minecraft:spruce_door"),
    flag("side_doors", default = True, icon = "minecraft:spruce_door"),
]
lang = {
    "en_us": {"title": "Ship corridor", "length": "Length", "width": "Width", "side_doors": "Side doors"},
    "zh_cn": {"title": "船内走廊", "length": "长度", "width": "宽度", "side_doors": "侧门"},
    "zh_hk": {"title": "船內走廊", "length": "長度", "width": "闊度", "side_doors": "側門"},
    "zh_tw": {"title": "船內走廊", "length": "長度", "width": "寬度", "side_doors": "側門"},
}

def ports(site):
    length = site.count("length")
    width = site.count("width")
    left, right = -(width // 2) - 1, width - width // 2
    found = [port("back", "walk", "both", "south", point(0, 0, 0)),
             port("front", "walk", "both", "north", point(0, 0, -length))]
    if site.flag("side_doors"):
        found.extend([port("left", "walk", "both", "west", point(left, 0, -(length // 2))),
                      port("right", "walk", "both", "east", point(right, 0, -(length // 2)))])
    return found

def draw(site):
    length = site.count("length")
    width = site.count("width")
    left, right = -(width // 2) - 1, width - width // 2
    openings = [(0, 0, "south"), (0, length, "north")]
    if site.flag("side_doors"):
        openings.extend([(left, length // 2, "west"), (right, length // 2, "east")])
    doors = {}
    for r, f, face in openings:
        for u, half in [(0, "lower"), (1, "upper")]:
            doors[across(site, r, u, f)] = "minecraft:spruce_door[facing=%s,half=%s]" % (face, half)
    parts = hull(site, site.count("width"), length, 3, keep = list(doors.keys()))
    parts.append(blocks("doors", doors))
    parts.append(blocks("lamps", {across(site, 0, 2, i): LAMP for i in range(2, length, 3)}))
    return parts
