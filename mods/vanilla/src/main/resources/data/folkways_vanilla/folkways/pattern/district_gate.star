accepts = ["zone"]
lang = {
    "en_us": {"title": "District gate"},
    "zh_cn": {"title": "区划城门"},
    "zh_hk": {"title": "區劃城門"},
    "zh_tw": {"title": "區劃城門"},
}

def draw(site):
    gate = site.zone.sized(height = 1)
    return [part("paving", gate.at(y = -1), ["minecraft:stone_bricks"]),
        clear("passage", gate.sized(height = 3)),
        part("lintel", gate.at(y = 3), ["minecraft:stone_bricks"])]
