load("folkways_hostile_camps:camp/kit.star", "mine")

accepts = ["zone"]
knobs = [
    items("timber", ["minecraft:spruce_log", "minecraft:oak_log"], default = ["minecraft:spruce_log"]),
    items("masonry", ["minecraft:stone_bricks", "minecraft:cobblestone"], default = ["minecraft:stone_bricks"]),
]
lang = {
    "en_us": {
        "title": "Mountain bandit mine · Shelter",
        "timber": "Timber",
        "masonry": "Masonry"
    },
    "zh_cn": {
        "title": "山贼矿洞 · 棚屋",
        "timber": "木材",
        "masonry": "石料"
    },
    "zh_tw": {
        "title": "山賊礦洞 · 棚屋",
        "timber": "木材",
        "masonry": "石料"
    },
    "zh_hk": {
        "title": "山賊礦洞 · 棚屋",
        "timber": "木材",
        "masonry": "石料"
    }
}

def draw(site):
    return mine(site, site.items("timber"), site.items("masonry"))
