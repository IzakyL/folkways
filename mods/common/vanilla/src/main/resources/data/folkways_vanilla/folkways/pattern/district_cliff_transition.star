load("folkways_vanilla:district_mount_road.star", "mounted_road")

accepts = ["zone"]
mounts = ["wall", "ceiling"]
lang = {
    "en_us": {"title": "Cliff transition"},
    "zh_cn": {"title": "崖壁过渡栈道"},
    "zh_hk": {"title": "崖壁過渡棧道"},
    "zh_tw": {"title": "崖壁過渡棧道"},
}

def draw(site):
    return mounted_road(site)
