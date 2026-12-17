load("folkways_vanilla:ship_kit.star", "COPPER", "LAMP", "PLANK", "POST", "TRIM", "across", "way")

# A timber landing with a copper customs canopy, a gangway and an optional moored balloon.
accepts = ["zone"]
knobs = [
    count("height", 6, 18, default = 9, icon = "minecraft:ladder"),
    flag("balloon", default = True, icon = "minecraft:lead"),
    choice("color", [
        option("red", icon = "minecraft:red_wool"),
        option("blue", icon = "minecraft:blue_wool"),
        option("green", icon = "minecraft:green_wool"),
    ], default = "red", icon = "minecraft:shears"),
]
lang = {
    "en_us": {
        "title": "Balloon mooring tower", "height": "Deck height", "balloon": "Moored balloon",
        "color": "Balloon color", "color.red": "Sunset", "color.blue": "Ocean", "color.green": "Orchard",
    },
    "zh_cn": {
        "title": "热气球系泊塔", "height": "平台高度", "balloon": "停靠热气球",
        "color": "气囊配色", "color.red": "落霞", "color.blue": "海潮", "color.green": "果园",
    },
    "zh_hk": {
        "title": "熱氣球繫泊塔", "height": "平台高度", "balloon": "停泊熱氣球",
        "color": "氣囊配色", "color.red": "晚霞", "color.blue": "海潮", "color.green": "果園",
    },
    "zh_tw": {
        "title": "熱氣球繫泊塔", "height": "平臺高度", "balloon": "停靠熱氣球",
        "color": "氣囊配色", "color.red": "晚霞", "color.blue": "海潮", "color.green": "果園",
    },
}

FABRIC = {
    "red": ("minecraft:red_wool", "minecraft:orange_wool"),
    "blue": ("minecraft:blue_wool", "minecraft:light_blue_wool"),
    "green": ("minecraft:green_wool", "minecraft:lime_wool"),
}
PATINA = "minecraft:waxed_oxidized_cut_copper"
RIM = "minecraft:waxed_weathered_cut_copper"
RAIL = "minecraft:spruce_fence"
GOLD = "minecraft:yellow_wool"
IVORY = "minecraft:white_wool"

def handles(site):
    return {"height": across(site, -4, site.count("height") + 2, -4)}

def tower(site, h):
    frame = {}
    for r in [-2, 2]:
        for f in [-2, 2]:
            for y in range(h):
                block = "minecraft:stone_bricks" if y < 2 else POST
                if y in [2, h - 2]:
                    block = COPPER
                frame[across(site, r, y, f)] = block
            # Forked braces carry the projecting corners of the deck.
            for d in [1, 2]:
                frame[across(site, r + d * r // 2, h - 3 + d, f)] = TRIM
                frame[across(site, r, h - 3 + d, f + d * f // 2)] = TRIM
    for y in range(h):
        frame[across(site, 0, y, 0)] = POST
    for y in range(h + 1):
        frame[across(site, 0, y, 1)] = "minecraft:ladder[facing=%s]" % way(site)
    for r in range(-4, 5):
        for f in range(-4, 5):
            if r == 0 and f == 1:
                continue
            edge = r in [-4, 4] or f in [-4, 4]
            frame[across(site, r, h, f)] = TRIM if edge else PLANK
            if edge and not (r == 4 and -2 < f and f < 2):
                frame[across(site, r, h + 1, f)] = RAIL
    for r in [-4, 4]:
        for f in [-4, 4]:
            frame[across(site, r, h + 1, f)] = COPPER
            frame[across(site, r, h + 2, f)] = "minecraft:lantern"
    for r in [-2, 2]:
        for f in [-2, 2]:
            for y in range(1, 6):
                frame[across(site, r, h + y, f)] = POST
    for r in range(-3, 4):
        for f in range(-3, 4):
            ring = max(r, -r, f, -f)
            roof = [COPPER, PATINA, RIM, "minecraft:waxed_cut_copper_slab[type=top]"][ring]
            frame[across(site, r, h + 8 - ring, f)] = roof
            if ring < 3 and (r != 0 or f not in [-2, 2]):
                frame[across(site, r, h + 7 - ring, f)] = PLANK
    for f in [-2, 2]:
        frame[across(site, 0, h + 5, f)] = LAMP
    for y in range(9, 13):
        frame[across(site, 0, h + y, 0)] = "minecraft:dark_oak_fence"
    for d in range(1, 6):
        frame[across(site, -d, h + (12 if d < 4 else 11), 0)] = IVORY if d % 2 == 0 else "minecraft:red_wool"
    frame[across(site, -3, h + 11, 0)] = "minecraft:red_wool"
    return frame

def gangway(site, h, moored):
    deck = {}
    for r in range(5, 10):
        for f in range(-2, 3):
            edge = f in [-2, 2]
            deck[across(site, r, h, f)] = TRIM if edge else PLANK
            if edge or (r == 9 and not moored):
                deck[across(site, r, h + 1, f)] = RAIL
        if r < 8:
            for f in [-2, 2]:
                for y in range(r - 8, 0):
                    deck[across(site, r, h + y, f)] = TRIM
    for f in [-2, 2]:
        deck[across(site, 9, h + 1, f)] = COPPER
        deck[across(site, 9, h + 2, f)] = "minecraft:lantern"
    return deck

def gondola(site, h):
    basket = {}
    for r in range(10, 15):
        for f in range(-2, 3):
            basket[across(site, r, h, f)] = "minecraft:bamboo_mosaic"
            if (r in [10, 14] or f in [-2, 2]) and (r != 10 or f != 0):
                basket[across(site, r, h + 1, f)] = "minecraft:barrel"
    for r in [10, 14]:
        for f in [-1, 1]:
            for y in range(2, 5):
                basket[across(site, r, h + y, f)] = "minecraft:chain"
    basket[across(site, 12, h + 3, 0)] = "minecraft:shroomlight"
    for f in range(-2, 3):
        basket[across(site, 12, h + 4, f)] = "minecraft:waxed_copper_grate"
    return basket

# Eight alternating gores with a double gold belt and white diamonds at the equator.
RADII = [2, 3, 4, 5, 6, 6, 7, 7, 7, 7, 6, 6, 5, 4, 2]

def envelope(site, h):
    skin = {}
    dark, light = FABRIC[site.choice("color")]
    for y in range(len(RADII)):
        radius = RADII[y]
        inner = min(radius - 2, RADII[y + 1] - 1) if y + 1 < len(RADII) else -1
        for r in range(-radius, radius + 1):
            for f in range(-radius, radius + 1):
                a, b = max(r, -r), max(f, -f)
                if a + b > radius + radius // 2:
                    continue
                if max(a, b) <= inner and a + b <= inner + inner // 2:
                    continue
                block = dark if min(a, b) * 2 <= max(a, b) else light
                if y in [0, 14]:
                    block = COPPER
                elif y in [4, 10]:
                    block = GOLD
                elif min(a, b) + max(y - 7, 7 - y) <= 2:
                    block = IVORY
                skin[across(site, 12 + r, h + 5 + y, f)] = block
    return skin

def draw(site):
    h = site.count("height")
    moored = site.flag("balloon")
    parts = [blocks("tower", tower(site, h)), blocks("gangway", gangway(site, h, moored))]
    if moored:
        parts.extend([blocks("gondola", gondola(site, h)), blocks("envelope", envelope(site, h))])
    return parts
