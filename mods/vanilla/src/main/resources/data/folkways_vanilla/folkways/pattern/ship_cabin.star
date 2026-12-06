load("folkways_vanilla:ship_kit.star", "LAMP", "across", "door", "doorway", "hull", "way")

# A small living cabin for a ship: a bed, a chest and a lamp behind a door, lit by a window on either side. Set it
# against a doorway aboard, or anywhere on the deck, and a corridor joins its door to the nearest one.
accepts = ["socket"]
lang = {
    "en_us": {"title": "Ship cabin"},
    "zh_cn": {"title": "船舱居室"},
    "zh_hk": {"title": "船艙居室"},
    "zh_tw": {"title": "船艙居室"},
}

def draw(site):
    parts = hull(site, 3, 4, 3, keep = doorway(site), windows = {"left": [1], "right": [1]})
    parts.extend(door(site))
    parts.append(blocks("lamp", {across(site, 0, 2, 2): LAMP}))
    # A bed along the left wall, its head toward the far end, and a chest at its foot across the cabin.
    ahead = way(site)
    parts.append(blocks("bed", {across(site, -1, 0, 2): "minecraft:red_bed[facing=%s,part=foot]" % ahead,
                                across(site, -1, 0, 3): "minecraft:red_bed[facing=%s,part=head]" % ahead},
                        labels = ["bed"]))
    parts.append(blocks("chest", {across(site, 1, 0, 3): "minecraft:chest[facing=%s]" % ahead}))
    return parts
