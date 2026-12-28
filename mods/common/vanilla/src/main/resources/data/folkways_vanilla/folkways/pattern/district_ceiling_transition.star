load("folkways_vanilla:district_mount_road.star", "mounted_road")

accepts = ["zone"]
mounts = ["wall", "ceiling"]
lang = {
    "en_us": {"title": "Ceiling transition"},
    "zh_cn": {"title": "天花板转角栈道"},
    "zh_hk": {"title": "天花板轉角棧道"},
    "zh_tw": {"title": "天花板轉角棧道"},
}

def draw(site):
    return mounted_road(site)
