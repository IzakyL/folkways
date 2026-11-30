load("folkways_vanilla:district_mount_road.star", "mounted_road")

accepts = ["zone"]
mounts = ["wall", "ceiling"]
lang = {
    "en_us": {"title": "Suspension bridge"},
    "zh_cn": {"title": "天花板吊桥"},
    "zh_hk": {"title": "天花板吊橋"},
    "zh_tw": {"title": "天花板吊橋"},
}

def draw(site):
    return mounted_road(site)
