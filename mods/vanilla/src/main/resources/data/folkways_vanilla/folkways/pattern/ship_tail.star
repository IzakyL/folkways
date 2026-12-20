load("folkways_vanilla:ship_kit.star", "BRASS", "COPPER", "POST", "across")

# A swept cruciform tail, attached only at its nose so the gas cell can change length and diameter.
accepts = ["zone"]
knobs = [
    count("span", 5, 13, default = 11, icon = "minecraft:feather"),
    flag("red", default = False, icon = "minecraft:red_wool"),
]
lang = {
    "en_us": {"title": "Cruciform tail", "span": "Fin reach", "red": "Crimson fins"},
    "zh_cn": {"title": "十字尾翼", "span": "尾翼半展长", "red": "绯红翼面"},
    "zh_hk": {"title": "十字尾翼", "span": "尾翼半展長", "red": "緋紅翼面"},
    "zh_tw": {"title": "十字尾翼", "span": "尾翼半展長", "red": "緋紅翼面"},
}

def ports(site):
    return [port("root", "mount", "north", point(0, 0, 0))]

def draw(site):
    span = site.count("span")
    cloth = "minecraft:red_wool" if site.flag("red") else "minecraft:cyan_wool"
    spine = {across(site, 0, 0, -z): BRASS if z in [0, 9] else POST for z in range(10)}
    fins = {}
    for k in range(1, span + 1):
        leading = 1 + (k - 1) * 5 // (span - 1)
        trailing = 9 if k < span else 8
        for z in range(leading, trailing + 1):
            material = cloth
            if z == leading or k == span:
                material = COPPER
            elif z == trailing:
                material = "minecraft:blue_terracotta"
            elif z == 7:
                material = "minecraft:white_wool"
            for r, u in [(k, 0), (-k, 0), (0, k), (0, -k)]:
                fins[across(site, r, u, -z)] = material
    return [blocks("spine", spine), blocks("fins", fins)]
