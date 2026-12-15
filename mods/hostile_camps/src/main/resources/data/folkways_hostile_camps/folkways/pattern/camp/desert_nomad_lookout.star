load("folkways_hostile_camps:camp/kit.star", "tower")

accepts = ["zone"]
knobs = [
    items("timber", ["minecraft:acacia_log", "minecraft:oak_log"], default = ["minecraft:acacia_log"]),
    items("deck", ["minecraft:smooth_sandstone"], default = ["minecraft:smooth_sandstone"]),
]
lang = {
    "en_us": {
        "title": "Desert nomad camp · Lookout",
        "timber": "Timber",
        "deck": "Deck"
    },
    "zh_cn": {
        "title": "沙漠游牧营地 · 瞭望塔",
        "timber": "木材",
        "deck": "地板"
    },
    "zh_tw": {
        "title": "沙漠遊牧營地 · 瞭望塔",
        "timber": "木材",
        "deck": "地板"
    },
    "zh_hk": {
        "title": "沙漠遊牧營地 · 瞭望塔",
        "timber": "木材",
        "deck": "地板"
    }
}

def draw(site):
    return tower(site, site.items("timber"), site.items("deck"), site.items("deck"))
