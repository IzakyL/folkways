layer = "base"
knobs = [choice("style", [option("timber"), option("jp"), option("med"), option("hui"), option("nordic"), option("desert"), option("tropical")], default = "timber")]
lots = {"lotWidth": (17, 27), "lotDepth": (17, 36), "lotAreaMax": 972, "streetWidth": 3, "streetSpacing": 64,
        "irregularity": 0.8}
# Streets are drawn along their middle by the road pattern, as narrow, kerbed and lit as the town's roads; a
# street on a mounted floor is laid cell by cell.
street = "road"
fixed = {"kerb_lights": True, "spacing": 24, "surface": "minecraft:stone_bricks", "edge": "minecraft:polished_andesite"}
roles = {
    "home": [
        variant("{style}/house", weight = 3, knobs = {"occupants": ["2", "4"]}),
        variant("{style}/cottage", weight = 1, knobs = {"occupants": ["1", "2"]}),
    ],
    "small_home": "{style}/cottage",
    "shop": "{style}/shop",
    "well": "{style}/well",
    "tavern": "{style}/tavern",
}
layout = [
    place("well", per = 12),
    place("tavern", per = 20),
    fill({"home": 3, "small_home": 1}),
]

grading = "district_terrace"
mounted_streets = {"floor_stair": "district_road"}
mounted_roles = {"home": "mounted_cottage", "small_home": "mounted_cottage"}
mounted_lots = {"lotWidth": (3, 8), "lotDepth": (5, 9), "lotAreaMin": 15, "lotAreaMax": 72,
                "streetWidth": 1, "streetSpacing": 12}
