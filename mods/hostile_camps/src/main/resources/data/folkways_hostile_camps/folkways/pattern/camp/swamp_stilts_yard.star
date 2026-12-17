load("folkways_hostile_camps:camp/kit.star", "yard")

accepts = ["zone"]
knobs = [
    items("timber", ["minecraft:mangrove_log", "minecraft:oak_log"], default = ["minecraft:mangrove_log"]),
    items("deck", ["minecraft:mangrove_planks"], default = ["minecraft:mangrove_planks"]),
    items("decoration", ["minecraft:moss_block"], default = ["minecraft:moss_block"]),
]
lang = {
    "en_us": {
        "title": "Swamp stilt shacks · Enclosure",
        "timber": "Timber",
        "deck": "Deck",
        "decoration": "Decoration"
    },
    "zh_cn": {
        "title": "沼泽高脚棚 · 围场",
        "timber": "木材",
        "deck": "地板",
        "decoration": "装饰"
    },
    "zh_tw": {
        "title": "沼澤高腳棚 · 圍場",
        "timber": "木材",
        "deck": "地板",
        "decoration": "裝飾"
    },
    "zh_hk": {
        "title": "沼澤高腳棚 · 圍場",
        "timber": "木材",
        "deck": "地板",
        "decoration": "裝飾"
    }
}

def draw(site):
    return yard(site, site.items("timber"), site.items("deck"), site.items("decoration"))
