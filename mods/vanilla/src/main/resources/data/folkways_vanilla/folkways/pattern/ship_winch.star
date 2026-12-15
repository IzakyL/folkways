load("folkways_vanilla:ship_kit.star", "COPPER", "RIGHT", "across", "axis_of", "door", "doorway", "hull", "way")

accepts = ["zone"]
knobs = [flag("rope_guard", default = True, icon = "minecraft:spruce_fence")]
lang = {
    "en_us": {"title": "Rescue winch", "rope_guard": "Side railings"},
    "zh_cn": {"title": "救援绞盘", "rope_guard": "两侧护栏"},
    "zh_hk": {"title": "救援絞盤", "rope_guard": "兩側護欄"},
    "zh_tw": {"title": "救援絞盤", "rope_guard": "兩側護欄"},
}

def ports(site):
    return [port("door", "walk", "south", point(0, 0, 0)),
            port("drive", "shaft", "west", point(-4, 3, -4), spin = "clockwise")]

def draw(site):
    forward = way(site)
    axis = axis_of(RIGHT[forward])
    # Like linear chassis attach to one another, including the centre column up to the pulley.
    chassis = "create:linear_chassis[axis=%s]" % axis
    floor = {across(site, r, -1, f): chassis for r in range(-1, 2) for f in range(3, 6)}
    drive = {across(site, -4, 3, 4): "create:shaft[axis=%s]" % axis}
    parts = hull(site, 7, 7, 4, keep = doorway(site) + list(floor.keys()) + list(drive.keys()),
                 windows = {"front": [1, 2]})
    parts.extend(door(site))
    parts.append(blocks("drive", drive, labels = ["drive", "rotation_consumer"]))
    parts.append(blocks("basket", floor))
    parts.append(blocks("post", {across(site, 0, u, 4): chassis for u in range(3)}))
    parts.append(blocks("drive train", {
        across(site, -3, 3, 4): "create:gearshift[axis=%s,powered=false]" % axis,
        across(site, -2, 3, 4): "create:clutch[axis=%s,powered=true]" % axis,
        across(site, -1, 3, 4): "create:shaft[axis=%s]" % axis,
        across(site, 0, 3, 4): "create:rope_pulley[axis=%s]" % axis,
        across(site, -3, 3, 3): COPPER,
    }))
    parts.append(blocks("drum", {across(site, -2, 3, 3): "folkways_vanilla:winch_drum[facing=%s]" % forward},
                        labels = ["winch"]))
    parts.append(blocks("seat", {across(site, -2, 0, 2): "create:brown_seat"}, labels = ["seat"]))
    if site.flag("rope_guard"):
        parts.append(blocks("railings", {across(site, r, 0, f): "minecraft:spruce_fence"
                                         for r in [-2, 2] for f in range(3, 6)}))
    return parts
