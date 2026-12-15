load("folkways_vanilla:ship_kit.star", "BACK", "BRASS", "COPPER", "LAMP", "across", "door", "doorway", "hull", "way")

# A bridge: windows wrap the front and sides, and a brass console stands before the glass. The typewriter at its
# helm, faced from a seat, links the modules aboard wirelessly.
accepts = ["zone"]
knobs = [flag("gantry", default = False, icon = "minecraft:lightning_rod")]
lang = {
    "en_us": {"title": "Ship cockpit", "gantry": "Raised balloon mount"},
    "zh_cn": {"title": "船只驾驶舱", "gantry": "高架气囊座"},
    "zh_hk": {"title": "船隻駕駛艙", "gantry": "高架氣囊座"},
    "zh_tw": {"title": "船隻駕駛艙", "gantry": "高架氣囊座"},
}

def ports(site):
    return [port("door", "walk", "south", point(0, 0, 0)),
            port("roof_mount", "mount", "up", point(0, 6 if site.flag("gantry") else 4, -2))]

def draw(site):
    parts = hull(site, 5, 5, 3, keep = doorway(site),
                 windows = {"left": [1], "right": [1], "front": [1, 2]})
    parts.extend(door(site))
    facing = BACK[way(site)]
    console = {}
    for r in [-1, 1]:
        console[across(site, r, 0, 4)] = BRASS
    for r in [-2, 2]:
        console[across(site, r, 0, 4)] = COPPER
    parts.append(blocks("console", console))
    parts.append(blocks("helm", {across(site, 0, 0, 4): "folkways_core:anonymous_typewriter[facing=%s]" % facing},
                        labels = ["helm"]))
    parts.append(blocks("seat", {across(site, 0, 0, 3): "create:brown_seat"}, labels = ["seat"]))
    parts.append(blocks("lamps", {across(site, -1, 2, 2): LAMP, across(site, 1, 2, 2): LAMP}))
    # A brass pedestal on the flat ceiling carries the balloon's plate clear of the neighbouring rooms' ceilings. The
    # gantry raises it two courses more, so the balloon also clears a conservatory's dome.
    top = 6 if site.flag("gantry") else 4
    parts.append(blocks("pedestal", {across(site, r, u, f): BRASS if r in [-1, 1] else COPPER
                                      for r in [-1, 0, 1] for f in [2, 3] for u in range(4, top + 1)}))
    return parts
