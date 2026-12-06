load("folkways_vanilla:ship_kit.star", "BACK", "across", "door", "room", "way")

# A cockpit: the typewriter at its helm links the modules aboard wirelessly.
accepts = ["socket"]
lang = {
    "en_us": {"title": "Ship cockpit"},
    "zh_cn": {"title": "船只驾驶舱"},
    "zh_hk": {"title": "船隻駕駛艙"},
    "zh_tw": {"title": "船隻駕駛艙"},
}

def draw(site):
    door_cell = across(site, 0, 0, 0)
    parts = room(site, 3, 4, 3, "minecraft:spruce_planks", "minecraft:spruce_planks", "minecraft:glass",
                 keep = [door_cell, across(site, 0, 1, 0)])
    parts.extend(door(site, "minecraft:spruce_door"))
    parts.append(blocks("helm", {across(site, 0, 0, 3): "folkways_core:anonymous_typewriter[facing=%s]"
                                 % BACK[way(site)]}, labels = ["helm"]))
    return parts
