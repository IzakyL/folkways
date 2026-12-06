load("folkways_vanilla:ship_kit.star", "COPPER", "ENVELOPE", "ENVELOPE_BAND", "LAMP", "POST", "TRIM", "RIGHT", "across",
     "way")

# A hot air balloon for a ship: a rounded envelope, open at the bottom, stands on four dark oak posts over a hot air
# burner. The redstone link beside the burner is the module's terminal; the helm links it wirelessly, and the signal
# it sends sets how much hot air the burner gives, so the ship climbs as it rises and settles as it falls.
accepts = ["zone"]
lang = {
    "en_us": {"title": "Lift balloon"},
    "zh_cn": {"title": "升力气囊"},
    "zh_hk": {"title": "升力氣囊"},
    "zh_tw": {"title": "升力氣囊"},
}

# The crew walks under the envelope, which starts this high above the deck.
LOW = 3
# The hot air inside: a rounded square body and a smaller crown, counted from the module's middle.
BODY = 4
MIDDLE = 3

def magnitude(n):
    return -n if n < 0 else n

def hot(r, u, f):
    """Whether a cell, counted from the middle of the footprint, holds hot air."""
    c = f - MIDDLE
    if u >= LOW and u < LOW + BODY:
        return magnitude(r) <= 2 and magnitude(c) <= 2 and not (magnitude(r) == 2 and magnitude(c) == 2)
    if u == LOW + BODY:
        return magnitude(r) <= 1 and magnitude(c) <= 1
    return False

def ports(site):
    return [port("mount", "mount", "needs", "down", point(0, -1, -3))]

def draw(site):
    # The envelope holds every cell beside the hot air, save under it, where the burner blows in.
    envelope = {}
    for r in range(-3, 4):
        for f in range(0, 2 * MIDDLE + 1):
            for u in range(LOW, LOW + BODY + 2):
                if hot(r, u, f):
                    continue
                if any([hot(r + 1, u, f), hot(r - 1, u, f), hot(r, u, f + 1), hot(r, u, f - 1), hot(r, u - 1, f)]):
                    envelope[across(site, r, u, f)] = ENVELOPE_BAND if u == LOW + 1 else ENVELOPE
    posts = {}
    for r in [-3, 3]:
        for f in [MIDDLE - 1, MIDDLE + 1]:
            for u in range(0, LOW):
                posts[across(site, r, u, f)] = POST
    lamps = {across(site, 0, LOW - 1, 0): LAMP, across(site, 0, LOW - 1, 2 * MIDDLE): LAMP}
    # Its own mounting plate replaces the old deck; the burner and receiver stand above the shared layer.
    base = {across(site, r, -1, f): TRIM for r in range(-3, 4) for f in range(1, 2 * MIDDLE)}
    return [
        blocks("mounting plate", base),
        blocks("posts", posts),
        blocks("envelope", envelope, labels = ["balloon"]),
        blocks("lamps", lamps),
        blocks("burner", {across(site, 0, 0, MIDDLE): "aeronautics:adjustable_burner[powered=false,variant=fire]"},
               labels = ["burner"]),
        blocks("burner plinth", {across(site, -1, 0, MIDDLE): COPPER}),
        blocks("terminal", {across(site, 1, 0, MIDDLE): "create:redstone_link[facing=%s,receiver=true,powered=false]"
                            % RIGHT[way(site)]}, labels = ["terminal"]),
    ]
