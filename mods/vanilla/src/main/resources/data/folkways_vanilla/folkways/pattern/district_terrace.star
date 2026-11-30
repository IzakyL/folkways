load("folkways_vanilla:grading.star", "terrace")

knobs = [
    count("west", 0, 32, default = 0, icon = "minecraft:dirt"),
    count("east", 0, 32, default = 0, icon = "minecraft:dirt"),
    count("north", 0, 32, default = 0, icon = "minecraft:dirt"),
    count("south", 0, 32, default = 0, icon = "minecraft:dirt"),
]
lang = {
    "en_us": {"title": "District terrace", "west": "West margin", "east": "East margin",
              "north": "North margin", "south": "South margin"},
    "zh_cn": {"title": "区划台地", "west": "西侧留边", "east": "东侧留边", "north": "北侧留边", "south": "南侧留边"},
    "zh_hk": {"title": "區劃台地", "west": "西側留邊", "east": "東側留邊", "north": "北側留邊", "south": "南側留邊"},
    "zh_tw": {"title": "區劃台地", "west": "西側留邊", "east": "東側留邊", "north": "北側留邊", "south": "南側留邊"},
}

def draw(site):
    return terrace(site)
