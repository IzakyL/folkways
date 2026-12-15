load("folkways_hostile_camps:camp/kit.star", "mine")

accepts = ["zone"]
knobs = [
    items("timber", ["minecraft:spruce_log", "minecraft:oak_log"], default = ["minecraft:spruce_log"]),
    items("masonry", ["minecraft:stone_bricks", "minecraft:cobblestone"], default = ["minecraft:stone_bricks"]),
]
lang = {
    "en_us": {
        "title": "Mountain mine bandits · Shelter",
        "timber": "Timber",
        "masonry": "Masonry"
    },
    "zh_cn": {
        "title": "山地矿洞强盗 · 棚屋",
        "timber": "木材",
        "masonry": "石料"
    },
    "zh_tw": {
        "title": "山地礦洞強盜 · 棚屋",
        "timber": "木材",
        "masonry": "石料"
    },
    "zh_hk": {
        "title": "山地礦洞強盜 · 棚屋",
        "timber": "木材",
        "masonry": "石料"
    }
}

def draw(site):
    return mine(site, site.items("timber"), site.items("masonry"))
