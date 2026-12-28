layer = "base"
field = "folkways_vanilla:farm"
# A fence round the field's edge, with a gate wherever a road meets it.
fence = "district_field_fence"
crossings = {"street": "district_field_gate"}
knobs = [choice("crop", [
    "minecraft:wheat",
    "minecraft:carrots",
    "minecraft:potatoes",
    "minecraft:beetroots",
], default = "minecraft:wheat", icon = "minecraft:wheat_seeds")]
