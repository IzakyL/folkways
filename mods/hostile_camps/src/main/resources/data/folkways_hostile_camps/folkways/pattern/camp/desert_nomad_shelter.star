load("folkways_hostile_camps:camp/kit.star", "nomad")

accepts = ["zone"]
knobs = [
    items("timber", ["minecraft:acacia_log", "minecraft:oak_log"], default = ["minecraft:acacia_log"]),
    items("deck", ["minecraft:smooth_sandstone"], default = ["minecraft:smooth_sandstone"]),
    items("roof", ["minecraft:white_wool"], default = ["minecraft:white_wool"]),
]
lang = {
    "en_us": {
        "title": "Desert nomad camp · Shelter",
        "timber": "Timber",
        "deck": "Deck",
        "roof": "Roof"
    },
    "zh_cn": {
        "title": "沙漠游牧营地 · 棚屋",
        "timber": "木材",
        "deck": "地板",
        "roof": "屋顶"
    },
    "zh_tw": {
        "title": "沙漠遊牧營地 · 棚屋",
        "timber": "木材",
        "deck": "地板",
        "roof": "屋頂"
    },
    "zh_hk": {
        "title": "沙漠遊牧營地 · 棚屋",
        "timber": "木材",
        "deck": "地板",
        "roof": "屋頂"
    }
}

def draw(site):
    return nomad(site, site.items("roof"), site.items("timber"), site.items("deck"))
