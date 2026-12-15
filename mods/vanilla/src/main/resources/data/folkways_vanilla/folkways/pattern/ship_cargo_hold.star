load("folkways_vanilla:ship_kit.star", "LAMP", "across", "axis_of", "door", "doorway", "hull", "way")

accepts = ["zone"]
knobs = [count("length", 1, 3, default = 3, icon = "create:item_vault")]
lang = {
    "en_us": {"title": "Cargo hold", "length": "Vault length"},
    "zh_cn": {"title": "货舱", "length": "物品保险库长度"},
    "zh_hk": {"title": "貨艙", "length": "物品保險庫長度"},
    "zh_tw": {"title": "貨艙", "length": "物品保險庫長度"},
}

def ports(site):
    return [port("door", "walk", "south", point(0, 0, 0))]

def draw(site):
    length = site.count("length")
    parts = hull(site, 3, length + 2, 3, keep = doorway(site), windows = {"front": [1]})
    parts.extend(door(site))
    # A single-wide vault can be three blocks long. Rotation can put its controller at either end.
    vault = "create:item_vault[axis=%s]" % axis_of(way(site))
    parts.append(blocks("vault", {across(site, -1, 0, f): vault for f in range(2, length + 2)},
                        labels = ["cargo_hold"]))
    parts.append(blocks("lamp", {across(site, 0, 2, 2): LAMP}))
    return parts
