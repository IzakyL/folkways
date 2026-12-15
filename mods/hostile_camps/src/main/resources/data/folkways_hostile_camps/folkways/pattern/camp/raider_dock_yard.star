load("folkways_hostile_camps:camp/kit.star", "yard")

accepts = ["zone"]
knobs = [
    items("timber", ["minecraft:dark_oak_log", "minecraft:oak_log"], default = ["minecraft:dark_oak_log"]),
    items("deck", ["minecraft:dark_oak_planks"], default = ["minecraft:dark_oak_planks"]),
    items("decoration", ["minecraft:barrel"], default = ["minecraft:barrel"]),
]
lang = {
    "en_us": {
        "title": "Raider dock · Enclosure",
        "timber": "Timber",
        "deck": "Deck",
        "decoration": "Decoration"
    },
    "zh_cn": {
        "title": "掠夺者码头 · 围场",
        "timber": "木材",
        "deck": "地板",
        "decoration": "装饰"
    },
    "zh_tw": {
        "title": "掠奪者碼頭 · 圍場",
        "timber": "木材",
        "deck": "地板",
        "decoration": "裝飾"
    },
    "zh_hk": {
        "title": "掠奪者碼頭 · 圍場",
        "timber": "木材",
        "deck": "地板",
        "decoration": "裝飾"
    }
}

def draw(site):
    return yard(site, site.items("timber"), site.items("deck"), site.items("decoration"))
