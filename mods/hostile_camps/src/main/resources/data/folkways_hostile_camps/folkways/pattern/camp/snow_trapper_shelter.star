load("folkways_hostile_camps:camp/kit.star", "trapper")

accepts = ["zone"]
knobs = [
    items("timber", ["minecraft:spruce_log", "minecraft:oak_log"], default = ["minecraft:spruce_log"]),
    items("deck", ["minecraft:spruce_planks"], default = ["minecraft:spruce_planks"]),
    items("roof", ["minecraft:brown_wool", "minecraft:white_wool"], default = ["minecraft:brown_wool"]),
]
lang = {
    "en_us": {
        "title": "Snow trapper camp · Shelter",
        "timber": "Timber",
        "deck": "Deck",
        "roof": "Roof"
    },
    "zh_cn": {
        "title": "雪地猎人营地 · 棚屋",
        "timber": "木材",
        "deck": "地板",
        "roof": "屋顶"
    },
    "zh_tw": {
        "title": "雪地獵人營地 · 棚屋",
        "timber": "木材",
        "deck": "地板",
        "roof": "屋頂"
    },
    "zh_hk": {
        "title": "雪地獵人營地 · 棚屋",
        "timber": "木材",
        "deck": "地板",
        "roof": "屋頂"
    }
}

def draw(site):
    return trapper(site, site.items("roof"), site.items("timber"), site.items("deck"))
