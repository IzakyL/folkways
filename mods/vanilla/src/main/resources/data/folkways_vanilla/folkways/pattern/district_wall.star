accepts = ["zone"]
lang = {
    "en_us": {"title": "District wall"},
    "zh_cn": {"title": "区划城墙"},
    "zh_hk": {"title": "區劃城牆"},
    "zh_tw": {"title": "區劃城牆"},
}

def draw(site):
    wall = conform(box(site.zone.sized(height = 4)))
    return [part("wall", wall, ["minecraft:stone_bricks"])]
