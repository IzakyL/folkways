load("folkways_vanilla:district_mount_road.star", "mounted_road")

accepts = ["zone"]
mounts = ["wall", "ceiling"]
lang = {
    "en_us": {"title": "Switchback stairs"},
    "zh_cn": {"title": "盘山楼梯"},
    "zh_hk": {"title": "盤山樓梯"},
    "zh_tw": {"title": "盤山樓梯"},
}

def draw(site):
    return mounted_road(site)
