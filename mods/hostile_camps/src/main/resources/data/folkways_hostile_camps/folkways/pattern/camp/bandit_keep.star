load("folkways_hostile_camps:camp/kit.star", "keep")

accepts = ["zone"]
knobs = [
    items("timber", ["minecraft:oak_log"], default = ["minecraft:oak_log"]),
    items("masonry", ["minecraft:cobblestone"], default = ["minecraft:cobblestone"]),
    items("deck", ["minecraft:oak_planks"], default = ["minecraft:oak_planks"]),
]
lang = {
    "en_us": {
        "title": "Bandit camp · Keep",
        "timber": "Timber",
        "masonry": "Masonry",
        "deck": "Deck"
    },
    "zh_cn": {
        "title": "强盗营地 · 堡垒",
        "timber": "木材",
        "masonry": "石料",
        "deck": "地板"
    },
    "zh_tw": {
        "title": "強盜營地 · 堡壘",
        "timber": "木材",
        "masonry": "石料",
        "deck": "地板"
    },
    "zh_hk": {
        "title": "強盜營地 · 堡壘",
        "timber": "木材",
        "masonry": "石料",
        "deck": "地板"
    }
}

def draw(site):
    return keep(site, site.items("timber"), site.items("masonry"), site.items("deck"))
