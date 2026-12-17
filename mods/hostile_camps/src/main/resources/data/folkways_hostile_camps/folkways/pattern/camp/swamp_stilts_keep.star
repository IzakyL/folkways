load("folkways_hostile_camps:camp/kit.star", "keep")

accepts = ["zone"]
knobs = [
    items("timber", ["minecraft:mangrove_log", "minecraft:oak_log"], default = ["minecraft:mangrove_log"]),
    items("masonry", ["minecraft:mossy_cobblestone", "minecraft:cobblestone"], default = ["minecraft:mossy_cobblestone"]),
    items("deck", ["minecraft:mangrove_planks"], default = ["minecraft:mangrove_planks"]),
]
lang = {
    "en_us": {
        "title": "Swamp stilt shacks · Keep",
        "timber": "Timber",
        "masonry": "Masonry",
        "deck": "Deck"
    },
    "zh_cn": {
        "title": "沼泽高脚棚 · 堡垒",
        "timber": "木材",
        "masonry": "石料",
        "deck": "地板"
    },
    "zh_tw": {
        "title": "沼澤高腳棚 · 堡壘",
        "timber": "木材",
        "masonry": "石料",
        "deck": "地板"
    },
    "zh_hk": {
        "title": "沼澤高腳棚 · 堡壘",
        "timber": "木材",
        "masonry": "石料",
        "deck": "地板"
    }
}

def draw(site):
    return keep(site, site.items("timber"), site.items("masonry"), site.items("deck"))
