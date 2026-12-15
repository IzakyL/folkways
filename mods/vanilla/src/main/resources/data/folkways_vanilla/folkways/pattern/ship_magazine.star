load("folkways_vanilla:ship_kit.star", "BACK", "across", "door", "doorway", "hull", "left", "way")

accepts = ["zone"]
knobs = [flag("windows", default = True, icon = "create:chute")]
lang = {
    "en_us": {"title": "Magazine", "windows": "Chute windows"},
    "zh_cn": {"title": "弹药库", "windows": "溜槽观察窗"},
    "zh_hk": {"title": "彈藥庫", "windows": "溜槽觀察窗"},
    "zh_tw": {"title": "彈藥庫", "windows": "溜槽觀察窗"},
}

def ports(site):
    return [port("door", "walk", "south", point(0, 0, 0)),
            port("drive", "shaft", "down", point(1, -1, -2), spin = "clockwise"),
            port("hoist", "hoist", "up", point(0, 6, -2))]

def draw(site):
    drive = across(site, 1, -1, 2)
    shape = "window" if site.flag("windows") else "normal"
    column = {across(site, 0, u, 2): "create:chute[facing=down,shape=%s]" % shape for u in range(3, 7)}
    parts = hull(site, 3, 4, 4, keep = doorway(site) + [drive] + list(column.keys()))
    parts.extend(door(site))
    parts.append(blocks("drive", {drive: "create:shaft[axis=y]"}, labels = ["drive", "rotation_consumer"]))
    parts.append(blocks("rack", {across(site, 0, 1, 2): "minecraft:barrel[facing=%s]" % BACK[way(site)]},
                        labels = ["magazine"]))
    # The fan pushes air into the junction diagonally, leaving its underside free to extract from the rack.
    parts.append(blocks("blower", {
        across(site, 1, 0, 2): "create:encased_fan[facing=up]",
        across(site, 1, 1, 2): "create:chute[facing=down,shape=intersection]",
        across(site, 0, 2, 2): "create:chute[facing=%s,shape=intersection]" % left(site),
    }))
    parts.append(blocks("hoist", column))
    return parts
