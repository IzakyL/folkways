load("folkways_hostile_camps:camp/kit.star", "keep")

accepts = ["zone"]
knobs = [
    items("timber", ["minecraft:dark_oak_log", "minecraft:oak_log"], default = ["minecraft:dark_oak_log"]),
    items("masonry", ["minecraft:mossy_stone_bricks", "minecraft:cobblestone"], default = ["minecraft:mossy_stone_bricks"]),
    items("deck", ["minecraft:cracked_stone_bricks"], default = ["minecraft:cracked_stone_bricks"]),
]
lang = {
    "en_us": {
        "title": "Undead ruins · Keep",
        "timber": "Timber",
        "masonry": "Masonry",
        "deck": "Deck"
    },
    "zh_cn": {
        "title": "亡灵废墟 · 堡垒",
        "timber": "木材",
        "masonry": "石料",
        "deck": "地板"
    },
    "zh_tw": {
        "title": "亡靈廢墟 · 堡壘",
        "timber": "木材",
        "masonry": "石料",
        "deck": "地板"
    },
    "zh_hk": {
        "title": "亡靈廢墟 · 堡壘",
        "timber": "木材",
        "masonry": "石料",
        "deck": "地板"
    }
}

def draw(site):
    return keep(site, site.items("timber"), site.items("masonry"), site.items("deck"))
