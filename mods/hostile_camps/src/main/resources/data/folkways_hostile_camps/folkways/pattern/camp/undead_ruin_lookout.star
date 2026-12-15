load("folkways_hostile_camps:camp/kit.star", "tower")

accepts = ["zone"]
knobs = [
    items("timber", ["minecraft:dark_oak_log", "minecraft:oak_log"], default = ["minecraft:dark_oak_log"]),
    items("deck", ["minecraft:cracked_stone_bricks"], default = ["minecraft:cracked_stone_bricks"]),
]
lang = {
    "en_us": {
        "title": "Undead ruins · Lookout",
        "timber": "Timber",
        "deck": "Deck"
    },
    "zh_cn": {
        "title": "亡灵废墟 · 瞭望塔",
        "timber": "木材",
        "deck": "地板"
    },
    "zh_tw": {
        "title": "亡靈廢墟 · 瞭望塔",
        "timber": "木材",
        "deck": "地板"
    },
    "zh_hk": {
        "title": "亡靈廢墟 · 瞭望塔",
        "timber": "木材",
        "deck": "地板"
    }
}

def draw(site):
    return tower(site, site.items("timber"), site.items("deck"), site.items("deck"))
