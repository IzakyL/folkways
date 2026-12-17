load("folkways_vanilla:ship_kit.star", "BACK", "POST", "RIGHT", "TRIM", "across", "axis_of", "way")

# A row of brick workshops. The drive faces the street above the loading doors. The RS2 disk drive
# opens into the back of the workshop with a cable socket on the service alley.
accepts = ["zone"]
knobs = [
    flag("drive", default = False, icon = "minecraft:grindstone"),
    flag("high", default = False, icon = "minecraft:ladder"),
    flag("reverse", default = False, icon = "minecraft:lever"),
    flag("storage", default = False, icon = "minecraft:barrel"),
]
lang = {
    "en_us": {
        "title": "Workshop row", "drive": "Create fan", "high": "Raise fan",
        "reverse": "Reverse rotation", "storage": "RS2 storage",
    },
    "zh_cn": {
        "title": "联排机修工坊", "drive": "机械动力鼓风机", "high": "抬高鼓风机",
        "reverse": "反转鼓风机", "storage": "RS2 仓储",
    },
    "zh_hk": {
        "title": "連排機修工坊", "drive": "機械動力鼓風機", "high": "升高鼓風機",
        "reverse": "反轉鼓風機", "storage": "RS2 倉儲",
    },
    "zh_tw": {
        "title": "連排機修工坊", "drive": "機械動力鼓風機", "high": "升高鼓風機",
        "reverse": "反轉鼓風機", "storage": "RS2 倉儲",
    },
}

def height(site):
    return 7 if site.flag("high") else 4

def ports(site):
    ends = []
    if site.flag("drive"):
        spin = "counter-clockwise" if site.flag("reverse") else "clockwise"
        ends.append(port("fan", "shaft", "south", point(0, height(site), 0), spin = spin))
    if site.flag("storage"):
        ends.append(port("disk", "rs2", "north", point(2, 1, -8)))
    return ends

def draw(site):
    tiles = {}
    for x in range(-4, 5):
        dx = max(x, -x)
        ridge = 10 - dx
        for f in range(9):
            tiles[across(site, x, -1, f)] = "minecraft:polished_andesite" if dx < 4 else "minecraft:stone_bricks"
            if f in [0, 8] or dx == 4:
                for y in range(ridge):
                    at = across(site, x, y, f)
                    if f == 0 and dx <= 1 and y < 3:
                        continue
                    wall = "minecraft:bricks"
                    if y == 0:
                        wall = "minecraft:deepslate_bricks"
                    elif dx == 4 and f in [0, 4, 8]:
                        wall = POST
                    elif y in [3, 5]:
                        wall = TRIM
                    elif dx == 4 and y in [1, 2, 4] or dx < 3 and y in [4, 6, 7]:
                        wall = "minecraft:light_blue_stained_glass"
                    elif dx == 3 and y in [1, 2]:
                        wall = "minecraft:stripped_spruce_log"
                    tiles[at] = wall
            if x == 0:
                tile = "minecraft:waxed_cut_copper_slab"
            elif dx in [1, 2] and f in [2, 3, 5, 6]:
                tile = "minecraft:light_blue_stained_glass"
            else:
                face = RIGHT[way(site)] if x < 0 else BACK[RIGHT[way(site)]]
                tile = "minecraft:waxed_oxidized_cut_copper_stairs[facing=%s]" % face
            tiles[across(site, x, ridge, f)] = tile

    for x in [-2, 2]:
        tiles[across(site, x, 2, 1)] = "minecraft:lantern[hanging=true]"
        tiles[across(site, x, 3, 1)] = TRIM
        for f in [2, 3, 6]:
            tiles[across(site, x, 0, f)] = "minecraft:barrel"
    for y in range(6, 11):
        tile = "minecraft:polished_blackstone_bricks" if y in [8, 10] else "minecraft:bricks"
        tiles[across(site, -3, y, 6)] = tile
    tiles[across(site, -3, 11, 6)] = "minecraft:iron_bars"
    tiles[across(site, 0, 8, 0)] = "minecraft:ochre_froglight"
    tiles[across(site, -3, 0, 4)] = "minecraft:blast_furnace[facing=%s]" % RIGHT[way(site)]
    tiles[across(site, -3, 0, 5)] = "minecraft:smithing_table"
    tiles[across(site, 3, 0, 4)] = "minecraft:crafting_table"
    if site.flag("storage"):
        tiles[across(site, 2, 1, 7)] = "refinedstorage:disk_drive"
        tiles[across(site, 2, 1, 8)] = "refinedstorage:cable"
    if site.flag("drive"):
        y = height(site)
        tiles[across(site, 0, y, 1)] = "create:encased_fan[facing=%s]" % way(site)
        tiles[across(site, 0, y, 0)] = "create:shaft[axis=%s]" % axis_of(way(site))
    return [blocks("workshop", tiles)]
