load("folkways_hostile_camps:camp/kit.star", "yard")

accepts = ["zone"]
knobs = [
    items("timber", ["minecraft:oak_log"], default = ["minecraft:oak_log"]),
    items("deck", ["minecraft:oak_planks"], default = ["minecraft:oak_planks"]),
    items("decoration", ["minecraft:barrel"], default = ["minecraft:barrel"]),
]
lang = {
    "en_us": {
        "title": "Bandit camp · Enclosure",
        "timber": "Timber",
        "deck": "Deck",
        "decoration": "Decoration"
    },
    "zh_cn": {
        "title": "强盗营地 · 围场",
        "timber": "木材",
        "deck": "地板",
        "decoration": "装饰"
    },
    "zh_tw": {
        "title": "強盜營地 · 圍場",
        "timber": "木材",
        "deck": "地板",
        "decoration": "裝飾"
    },
    "zh_hk": {
        "title": "強盜營地 · 圍場",
        "timber": "木材",
        "deck": "地板",
        "decoration": "裝飾"
    }
}

def draw(site):
    return yard(site, site.items("timber"), site.items("deck"), site.items("decoration"))
