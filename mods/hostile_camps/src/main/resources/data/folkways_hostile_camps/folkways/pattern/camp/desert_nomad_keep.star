load("folkways_hostile_camps:camp/kit.star", "keep")

accepts = ["zone"]
knobs = [
    items("timber", ["minecraft:acacia_log", "minecraft:oak_log"], default = ["minecraft:acacia_log"]),
    items("masonry", ["minecraft:sandstone", "minecraft:cobblestone"], default = ["minecraft:sandstone"]),
    items("deck", ["minecraft:smooth_sandstone"], default = ["minecraft:smooth_sandstone"]),
]
lang = {
    "en_us": {
        "title": "Desert nomad camp · Keep",
        "timber": "Timber",
        "masonry": "Masonry",
        "deck": "Deck"
    },
    "zh_cn": {
        "title": "沙漠游牧营地 · 堡垒",
        "timber": "木材",
        "masonry": "石料",
        "deck": "地板"
    },
    "zh_tw": {
        "title": "沙漠遊牧營地 · 堡壘",
        "timber": "木材",
        "masonry": "石料",
        "deck": "地板"
    },
    "zh_hk": {
        "title": "沙漠遊牧營地 · 堡壘",
        "timber": "木材",
        "masonry": "石料",
        "deck": "地板"
    }
}

def draw(site):
    return keep(site, site.items("timber"), site.items("masonry"), site.items("deck"))
