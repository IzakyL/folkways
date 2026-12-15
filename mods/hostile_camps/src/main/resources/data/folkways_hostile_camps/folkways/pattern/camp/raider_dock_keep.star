load("folkways_hostile_camps:camp/kit.star", "keep")

accepts = ["zone"]
knobs = [
    items("timber", ["minecraft:dark_oak_log", "minecraft:oak_log"], default = ["minecraft:dark_oak_log"]),
    items("deck", ["minecraft:dark_oak_planks"], default = ["minecraft:dark_oak_planks"]),
]
lang = {
    "en_us": {
        "title": "Raider dock · Keep",
        "timber": "Timber",
        "deck": "Deck"
    },
    "zh_cn": {
        "title": "掠夺者码头 · 堡垒",
        "timber": "木材",
        "deck": "地板"
    },
    "zh_tw": {
        "title": "掠奪者碼頭 · 堡壘",
        "timber": "木材",
        "deck": "地板"
    },
    "zh_hk": {
        "title": "掠奪者碼頭 · 堡壘",
        "timber": "木材",
        "deck": "地板"
    }
}

def draw(site):
    return keep(site, site.items("timber"), site.items("timber"), site.items("deck"))
