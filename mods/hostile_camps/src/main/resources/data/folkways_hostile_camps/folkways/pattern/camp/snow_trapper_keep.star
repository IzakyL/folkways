load("folkways_hostile_camps:camp/kit.star", "keep")

accepts = ["zone"]
knobs = [
    items("timber", ["minecraft:spruce_log", "minecraft:oak_log"], default = ["minecraft:spruce_log"]),
    items("deck", ["minecraft:spruce_planks"], default = ["minecraft:spruce_planks"]),
]
lang = {
    "en_us": {
        "title": "Snow trapper camp · Keep",
        "timber": "Timber",
        "deck": "Deck"
    },
    "zh_cn": {
        "title": "雪地猎人营地 · 堡垒",
        "timber": "木材",
        "deck": "地板"
    },
    "zh_tw": {
        "title": "雪地獵人營地 · 堡壘",
        "timber": "木材",
        "deck": "地板"
    },
    "zh_hk": {
        "title": "雪地獵人營地 · 堡壘",
        "timber": "木材",
        "deck": "地板"
    }
}

def draw(site):
    return keep(site, site.items("timber"), site.items("timber"), site.items("deck"))
