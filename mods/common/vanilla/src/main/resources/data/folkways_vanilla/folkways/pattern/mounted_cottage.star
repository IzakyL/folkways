load("folkways_vanilla:house_kit.star", "attach", "volume")

mounts = ["floor", "wall", "ceiling"]
footprint = footprint(width = (3, 64), depth = (3, 64), front = "street", turns = 2)
lang = {
    "en_us": {"title": "Mounted cottage", "error.size": "Mark at least three blocks across"},
    "zh_cn": {"title": "挂载小屋", "error.size": "请至少标记三格宽"},
    "zh_hk": {"title": "掛載小屋", "error.size": "請至少標記三格寬"},
    "zh_tw": {"title": "掛載小屋", "error.size": "請至少標記三格寬"},
}

def draw(site):
    zone = site.zone
    if zone.width < 3 or zone.depth < 3:
        reject("error.size")
    if site.mount == "floor":
        zone = site.settle(zone.sized(height = 1), at = "max", offset = -1)
    room = zone.at(y = 1).sized(height = 3)
    # The cottage and its street can share a beam at the rock without replacing the earlier structure.
    style = {"beam": ["minecraft:oak_planks"], "floor": ["minecraft:oak_planks"]}
    out = [
        clear("interior", room),
        part("wall", hollow(room), ["minecraft:spruce_planks"]),
        clear("entry", volume(room, room.width // 2, 0, 0, height = 2)),
        part("roof", room.at(y = 3).sized(height = 1), ["minecraft:oak_planks"]),
    ]
    if site.mount == "floor":
        deck = room.at(y = -1).sized(height = 1)
        out.append(part("floor", deck, style["floor"]))
        footing = fill_below(deck)
        if footing != None:
            out.append(part("footing", footing, ["minecraft:cobblestone"]))
    else:
        out += attach(site, room, style)
    return out
