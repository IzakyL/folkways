load("folkways_hostile_camps:camp/kit.star", "keep")

accepts = ["zone"]
knobs = [
    items("timber", ["minecraft:spruce_log", "minecraft:oak_log"], default = ["minecraft:spruce_log"]),
    items("masonry", ["minecraft:stone_bricks", "minecraft:cobblestone"], default = ["minecraft:stone_bricks"]),
    items("deck", ["minecraft:spruce_planks"], default = ["minecraft:spruce_planks"]),
]
lang = {
    "en_us": {
        "title": "Mountain mine bandits · Keep",
        "timber": "Timber",
        "masonry": "Masonry",
        "deck": "Deck"
    },
    "zh_cn": {
        "title": "山地矿洞强盗 · 堡垒",
        "timber": "木材",
        "masonry": "石料",
        "deck": "地板"
    },
    "zh_tw": {
        "title": "山地礦洞強盜 · 堡壘",
        "timber": "木材",
        "masonry": "石料",
        "deck": "地板"
    },
    "zh_hk": {
        "title": "山地礦洞強盜 · 堡壘",
        "timber": "木材",
        "masonry": "石料",
        "deck": "地板"
    }
}

def draw(site):
    return keep(site, site.items("timber"), site.items("masonry"), site.items("deck"))
