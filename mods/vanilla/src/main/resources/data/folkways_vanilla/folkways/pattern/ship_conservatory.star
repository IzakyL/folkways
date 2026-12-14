load("folkways_vanilla:ship_kit.star", "BRASS", "COPPER", "GLASS", "LAMP", "PLANK", "POST", "TRIM", "across",
     "door", "doorway")

# A glasshouse for the side door of an eight-block corridor. The raised beds leave an aisle down the middle.
accepts = ["zone"]
lang = {
    "en_us": {"title": "Sky conservatory"},
    "zh_cn": {"title": "空中花房"},
    "zh_hk": {"title": "空中花房"},
    "zh_tw": {"title": "空中花房"},
}

def ports(site):
    return [port("door", "walk", "south", point(0, 0, 0))]

def draw(site):
    floor = {}
    walls = {}
    opening = doorway(site)
    for f in range(7):
        for r in range(-3, 4):
            edge = r in [-3, 3] or f in [0, 6]
            floor[across(site, r, -1, f)] = TRIM if edge else PLANK
            if not edge:
                continue
            corner = r in [-3, 3] and f in [0, 6]
            walls[across(site, r, 0, f)] = BRASS if corner else TRIM
            for u in [1, 2]:
                walls[across(site, r, u, f)] = POST if corner else GLASS
    for cell in opening:
        walls.pop(cell)

    # Three glazed courses behind copper ribs, with a clerestory over the centre of the garden.
    dome = {}
    for u in range(3, 6):
        radius = 6 - u
        for r in range(-radius, radius + 1):
            for f in range(3 - radius, 4 + radius):
                if r not in [-radius, radius] and f not in [3 - radius, 3 + radius]:
                    continue
                rib = r in [-radius, radius] and f in [3 - radius, 3 + radius]
                dome[across(site, r, u, f)] = COPPER if rib or r == 0 or f == 3 else GLASS
                if u > 3 and (r == 0 or f == 3):
                    dome[across(site, r, u - 1, f)] = BRASS
    dome[across(site, 0, 5, 3)] = BRASS
    dome[across(site, 0, 4, 3)] = LAMP

    beds = {}
    for r in [-2, 2]:
        for f, plant in [(1, "poppy"), (2, "flowering_azalea"), (3, "allium"), (4, "azalea"), (5, "oxeye_daisy")]:
            beds[across(site, r, 0, f)] = "minecraft:moss_block"
            beds[across(site, r, 1, f)] = "minecraft:" + plant
    for r in [-1, 0, 1]:
        beds[across(site, r, 0, 5)] = PLANK
        beds[across(site, r, 1, 5)] = "minecraft:potted_fern" if r != 0 else "minecraft:potted_red_tulip"
    return [
        blocks("floor", floor),
        blocks("walls", walls),
        blocks("copper dome", dome),
        blocks("flower beds", beds),
    ] + door(site)
