load("folkways_hostile_camps:camp/kit.star", "tower")

accepts = ["zone"]
knobs = [
    items("timber", ["minecraft:mangrove_log", "minecraft:oak_log"], default = ["minecraft:mangrove_log"]),
    items("deck", ["minecraft:mangrove_planks"], default = ["minecraft:mangrove_planks"]),
]
lang = {
    "en_us": {
        "title": "Swamp stilt shacks · Lookout",
        "timber": "Timber",
        "deck": "Deck"
    },
    "zh_cn": {
        "title": "沼泽高脚棚 · 瞭望塔",
        "timber": "木材",
        "deck": "地板"
    },
    "zh_tw": {
        "title": "沼澤高腳棚 · 瞭望塔",
        "timber": "木材",
        "deck": "地板"
    },
    "zh_hk": {
        "title": "沼澤高腳棚 · 瞭望塔",
        "timber": "木材",
        "deck": "地板"
    }
}

def draw(site):
    return tower(site, site.items("timber"), site.items("deck"), site.items("deck"))
