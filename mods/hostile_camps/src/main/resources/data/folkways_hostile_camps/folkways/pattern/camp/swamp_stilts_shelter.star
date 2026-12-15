load("folkways_hostile_camps:camp/kit.star", "stilt")

accepts = ["zone"]
knobs = [
    items("timber", ["minecraft:mangrove_log", "minecraft:oak_log"], default = ["minecraft:mangrove_log"]),
    items("deck", ["minecraft:mangrove_planks"], default = ["minecraft:mangrove_planks"]),
    items("roof", ["minecraft:mangrove_planks", "minecraft:white_wool"], default = ["minecraft:mangrove_planks"]),
]
lang = {
    "en_us": {
        "title": "Swamp stilt shacks · Shelter",
        "timber": "Timber",
        "deck": "Deck",
        "roof": "Roof"
    },
    "zh_cn": {
        "title": "沼泽高脚棚 · 棚屋",
        "timber": "木材",
        "deck": "地板",
        "roof": "屋顶"
    },
    "zh_tw": {
        "title": "沼澤高腳棚 · 棚屋",
        "timber": "木材",
        "deck": "地板",
        "roof": "屋頂"
    },
    "zh_hk": {
        "title": "沼澤高腳棚 · 棚屋",
        "timber": "木材",
        "deck": "地板",
        "roof": "屋頂"
    }
}

def draw(site):
    return stilt(site, site.items("timber"), site.items("deck"), site.items("roof"), False)
