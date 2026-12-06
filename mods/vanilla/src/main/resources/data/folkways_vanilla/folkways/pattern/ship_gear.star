load("folkways_vanilla:ship_kit.star", "BACK", "RIGHT", "across", "axis_of", "deck", "way")

# Landing gear for a ship: two wheel mounts under the deck, one either side, each with its tire and joined by an
# axle. Every mount has three redstone links: one between it and the deck brakes it, and one on either side of
# it steers it. They are the module's terminals, which the helm links wirelessly.
accepts = ["socket"]
lang = {
    "en_us": {"title": "Landing gear"},
    "zh_cn": {"title": "起落架"},
    "zh_hk": {"title": "起落架"},
    "zh_tw": {"title": "起落架"},
}

WIDTH = 3

def link(facing):
    return "create:redstone_link[facing=%s,receiver=true,powered=false]" % facing

def draw(site):
    forward = way(site)
    under = deck(site) - 2
    parts = []
    axle = {}
    for r in range(-WIDTH + 1, WIDTH):
        axle[across(site, r, under, 1)] = "create:shaft[axis=%s]" % axis_of(RIGHT[forward])
    parts.append(blocks("axle", axle))
    for side, r in [("left", -WIDTH), ("right", WIDTH)]:
        x, y, z = r, under, 1
        parts.append(stamp("wheel", template("folkways_vanilla:ship_wheel_" + side), site.zone.at(x = x, y = y, z = z),
                           labels = ["wheel"]))
        parts.append(blocks("brake", {across(site, r, under + 1, 1): link("up")}, labels = ["terminal", "brake"]))
        parts.append(blocks("steering", {across(site, r, under, 0): link(BACK[forward]),
                                         across(site, r, under, 2): link(forward)}, labels = ["terminal", "steering"]))
    return parts
