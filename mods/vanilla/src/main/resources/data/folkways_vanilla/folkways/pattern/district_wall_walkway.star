load("folkways_vanilla:district_mount_road.star", "mounted_road")

accepts = ["zone"]
mounts = ["wall", "ceiling"]
lang = {
    "en_us": {"title": "Cliff walkway"},
    "zh_cn": {"title": "贴崖栈道"},
    "zh_hk": {"title": "貼崖棧道"},
    "zh_tw": {"title": "貼崖棧道"},
}

def draw(site):
    return mounted_road(site)
