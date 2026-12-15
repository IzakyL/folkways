load("folkways_hostile_camps:camp/kit.star", "ruin")

accepts = ["zone"]
knobs = [
    items("masonry", ["minecraft:mossy_stone_bricks", "minecraft:cobblestone"], default = ["minecraft:mossy_stone_bricks"]),
]
lang = {
    "en_us": {
        "title": "Undead ruins · Shelter",
        "masonry": "Masonry"
    },
    "zh_cn": {
        "title": "亡灵废墟 · 棚屋",
        "masonry": "石料"
    },
    "zh_tw": {
        "title": "亡靈廢墟 · 棚屋",
        "masonry": "石料"
    },
    "zh_hk": {
        "title": "亡靈廢墟 · 棚屋",
        "masonry": "石料"
    }
}

def draw(site):
    return ruin(site, site.items("masonry"))
