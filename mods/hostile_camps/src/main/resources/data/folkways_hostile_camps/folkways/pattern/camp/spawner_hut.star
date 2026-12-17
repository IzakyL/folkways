load("folkways_hostile_camps:camp/kit.star", "hut")

accepts = ["zone"]
knobs = [
    items("roof", ["minecraft:brown_wool", "minecraft:white_wool"], default = ["minecraft:brown_wool"]),
    items("timber", ["minecraft:oak_log", "minecraft:spruce_log"], default = ["minecraft:oak_log"]),
]
lang = {
    "en_us": {
        "title": "Bandit camp · Shelter",
        "roof": "Roof",
        "timber": "Timber"
    },
    "zh_cn": {
        "title": "强盗营地 · 棚屋",
        "roof": "屋顶",
        "timber": "木材"
    },
    "zh_hk": {
        "title": "強盜營地 · 棚屋",
        "roof": "屋頂",
        "timber": "木材"
    },
    "zh_tw": {
        "title": "強盜營地 · 棚屋",
        "roof": "屋頂",
        "timber": "木材"
    }
}

def draw(site):
    return hut(site, True, site.items("roof"), site.items("timber"), ["minecraft:cobblestone"])
