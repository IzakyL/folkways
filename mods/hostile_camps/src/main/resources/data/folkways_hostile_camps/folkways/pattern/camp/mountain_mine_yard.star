load("folkways_hostile_camps:camp/kit.star", "yard")

accepts = ["zone"]
knobs = [
    items("timber", ["minecraft:spruce_log", "minecraft:oak_log"], default = ["minecraft:spruce_log"]),
    items("deck", ["minecraft:spruce_planks"], default = ["minecraft:spruce_planks"]),
    items("decoration", ["minecraft:rail"], default = ["minecraft:rail"]),
]
lang = {
    "en_us": {
        "title": "Mountain bandit mine · Enclosure",
        "timber": "Timber",
        "deck": "Deck",
        "decoration": "Decoration"
    },
    "zh_cn": {
        "title": "山贼矿洞 · 围场",
        "timber": "木材",
        "deck": "地板",
        "decoration": "装饰"
    },
    "zh_tw": {
        "title": "山賊礦洞 · 圍場",
        "timber": "木材",
        "deck": "地板",
        "decoration": "裝飾"
    },
    "zh_hk": {
        "title": "山賊礦洞 · 圍場",
        "timber": "木材",
        "deck": "地板",
        "decoration": "裝飾"
    }
}

def draw(site):
    return yard(site, site.items("timber"), site.items("deck"), site.items("decoration"))
