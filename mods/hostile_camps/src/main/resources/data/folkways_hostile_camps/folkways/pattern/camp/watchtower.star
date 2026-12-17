load("folkways_hostile_camps:camp/kit.star", "tower")

accepts = ["zone"]
knobs = [
    items("timber", ["minecraft:oak_log", "minecraft:spruce_log"], default = ["minecraft:oak_log"]),
]
lang = {
    "en_us": {
        "title": "Bandit camp · Lookout",
        "timber": "Timber"
    },
    "zh_cn": {
        "title": "强盗营地 · 瞭望塔",
        "timber": "木材"
    },
    "zh_hk": {
        "title": "強盜營地 · 瞭望塔",
        "timber": "木材"
    },
    "zh_tw": {
        "title": "強盜營地 · 瞭望塔",
        "timber": "木材"
    }
}

def draw(site):
    return tower(site, site.items("timber"), ["minecraft:oak_planks"], ["minecraft:oak_planks"])
