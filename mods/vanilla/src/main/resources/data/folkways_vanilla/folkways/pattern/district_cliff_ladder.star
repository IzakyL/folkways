accepts = ["zone"]
mounts = ["wall"]
lang = {
    "en_us": {"title": "Cliff ladder"},
    "zh_cn": {"title": "崖壁梯道"},
    "zh_hk": {"title": "崖壁梯道"},
    "zh_tw": {"title": "崖壁梯道"},
}

def draw(site):
    x, _, z = site.anchors[0]
    facing = "west" if x > 0 else "east" if x < 0 else "south" if z > 0 else "north"
    ladder = piece(key = {"#": "minecraft:ladder[facing=%s]" % facing}, layers = [["#"]])
    return [stamp("ladder", ladder, site.zone, fit = "exact")]
