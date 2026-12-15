load("folkways_hostile_camps:camp/kit.star", "yard")

accepts = ["zone"]
knobs = [
    items("timber", ["minecraft:spruce_log", "minecraft:oak_log"], default = ["minecraft:spruce_log"]),
    items("deck", ["minecraft:spruce_planks"], default = ["minecraft:spruce_planks"]),
    items("decoration", ["minecraft:brown_wool"], default = ["minecraft:brown_wool"]),
]
lang = {
    "en_us": {
        "title": "Snow trapper camp · Enclosure",
        "timber": "Timber",
        "deck": "Deck",
        "decoration": "Decoration"
    },
    "zh_cn": {
        "title": "雪地猎人营地 · 围场",
        "timber": "木材",
        "deck": "地板",
        "decoration": "装饰"
    },
    "zh_tw": {
        "title": "雪地獵人營地 · 圍場",
        "timber": "木材",
        "deck": "地板",
        "decoration": "裝飾"
    },
    "zh_hk": {
        "title": "雪地獵人營地 · 圍場",
        "timber": "木材",
        "deck": "地板",
        "decoration": "裝飾"
    }
}

def draw(site):
    return yard(site, site.items("timber"), site.items("deck"), site.items("decoration"))
