load("folkways_vanilla:ship_kit.star", "across", "door", "room")

# A small living cabin for a ship: a bed and a lamp behind a door. Set it against a doorway aboard, or anywhere on
# the deck, and a corridor joins its door to the nearest one.
accepts = ["socket"]
lang = {
    "en_us": {"title": "Ship cabin"},
    "zh_cn": {"title": "船舱居室"},
    "zh_hk": {"title": "船艙居室"},
    "zh_tw": {"title": "船艙居室"},
}

def draw(site):
    door_cell = across(site, 0, 0, 0)
    parts = room(site, 3, 4, 3, "minecraft:spruce_planks", "minecraft:spruce_planks", "minecraft:spruce_slab",
                 keep = [door_cell, across(site, 0, 1, 0)])
    parts.extend(door(site, "minecraft:spruce_door"))
    parts.append(blocks("lamp", {across(site, 0, 2, 2): "minecraft:lantern[hanging=true]"}))
    return parts
