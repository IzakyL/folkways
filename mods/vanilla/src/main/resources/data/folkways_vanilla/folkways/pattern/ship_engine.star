load("folkways_vanilla:ship_kit.star", "RIGHT", "across", "way")

# An engine pod hung off a ship: a drive shaft runs through a clutch to the pod's far end, where a propeller bearing
# goes. The drive end is the pod's shaft socket and the clutch, open on its right, its terminal: the ship's drive
# joins the shaft while the helm links the receiver wirelessly.
accepts = ["socket"]
lang = {
    "en_us": {"title": "Engine pod"},
    "zh_cn": {"title": "推进舱"},
    "zh_hk": {"title": "推進艙"},
    "zh_tw": {"title": "推進艙"},
}

def draw(site):
    axis = "z" if way(site) in ["north", "south"] else "x"
    casing = {}
    for f in range(0, 4):
        for u in [-1, 0, 1]:
            casing[across(site, -1, u, f)] = "create:andesite_casing"
        casing[across(site, 0, -1, f)] = "create:andesite_casing"
        casing[across(site, 0, 1, f)] = "create:andesite_casing"
    shaft = "create:shaft[axis=%s]" % axis
    return [
        blocks("casing", casing),
        blocks("drive", {across(site, 0, 0, 0): shaft}, labels = ["socket:shaft"]),
        blocks("clutch", {across(site, 0, 0, 1): "create:clutch[axis=%s]" % axis}),
        blocks("terminal", {across(site, 1, 0, 1): "create:redstone_link[facing=%s,receiver=true]" % RIGHT[way(site)]},
               labels = ["terminal"]),
        blocks("shaft", {across(site, 0, 0, 2): shaft}),
        blocks("mount", {across(site, 0, 0, 3): shaft}, labels = ["propeller_mount"]),
    ]
