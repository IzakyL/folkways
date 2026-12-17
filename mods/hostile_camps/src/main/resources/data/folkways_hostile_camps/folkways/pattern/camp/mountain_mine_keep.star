load("folkways_hostile_camps:camp/kit.star", "keep")

accepts = ["zone"]
knobs = [
    items("timber", ["minecraft:spruce_log", "minecraft:oak_log"], default = ["minecraft:spruce_log"]),
    items("masonry", ["minecraft:stone_bricks", "minecraft:cobblestone"], default = ["minecraft:stone_bricks"]),
    items("deck", ["minecraft:spruce_planks"], default = ["minecraft:spruce_planks"]),
]
lang = {
    "en_us": {
        "title": "Mountain bandit mine · Keep",
        "timber": "Timber",
        "masonry": "Masonry",
        "deck": "Deck"
    },
    "zh_cn": {
        "title": "山贼矿洞 · 堡垒",
        "timber": "木材",
        "masonry": "石料",
        "deck": "地板"
    },
    "zh_tw": {
        "title": "山賊礦洞 · 堡壘",
        "timber": "木材",
        "masonry": "石料",
        "deck": "地板"
    },
    "zh_hk": {
        "title": "山賊礦洞 · 堡壘",
        "timber": "木材",
        "masonry": "石料",
        "deck": "地板"
    }
}

def draw(site):
    return keep(site, site.items("timber"), site.items("masonry"), site.items("deck"))
