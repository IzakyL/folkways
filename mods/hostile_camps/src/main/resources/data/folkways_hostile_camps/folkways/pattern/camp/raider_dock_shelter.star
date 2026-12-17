load("folkways_hostile_camps:camp/kit.star", "stilt")

accepts = ["zone"]
knobs = [
    items("timber", ["minecraft:dark_oak_log", "minecraft:oak_log"], default = ["minecraft:dark_oak_log"]),
    items("deck", ["minecraft:dark_oak_planks"], default = ["minecraft:dark_oak_planks"]),
    items("roof", ["minecraft:white_wool"], default = ["minecraft:white_wool"]),
]
lang = {
    "en_us": {
        "title": "Raider dock · Shelter",
        "timber": "Timber",
        "deck": "Deck",
        "roof": "Roof"
    },
    "zh_cn": {
        "title": "掠夺者码头 · 棚屋",
        "timber": "木材",
        "deck": "地板",
        "roof": "屋顶"
    },
    "zh_tw": {
        "title": "掠奪者碼頭 · 棚屋",
        "timber": "木材",
        "deck": "地板",
        "roof": "屋頂"
    },
    "zh_hk": {
        "title": "掠奪者碼頭 · 棚屋",
        "timber": "木材",
        "deck": "地板",
        "roof": "屋頂"
    }
}

def draw(site):
    return stilt(site, site.items("timber"), site.items("deck"), site.items("roof"), True)
