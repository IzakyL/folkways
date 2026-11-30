layer = "base"
field = "folkways_vanilla:farm"
# A fence round the field's edge, with a gate wherever a road meets it.
fence = "district_field_fence"
crossings = {"street": "district_field_gate"}
knobs = [choice("crop", [
    "minecraft:oak_sapling",
    "minecraft:spruce_sapling",
    "minecraft:birch_sapling",
    "minecraft:jungle_sapling",
    "minecraft:acacia_sapling",
    "minecraft:dark_oak_sapling",
    "minecraft:cherry_sapling",
    "minecraft:mangrove_propagule",
], default = "minecraft:oak_sapling", icon = "minecraft:oak_sapling")]
