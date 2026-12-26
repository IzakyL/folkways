load("folkways_vanilla:materials.star", "MASONRY", "offer")

# A road is painted as a band; each stroke of it is drawn along its centre line by the road pattern, with the
# band's width as the road's. Water and gaps the line crosses are spanned by an arch bridge.
layer = "right_of_way"
pattern = "road"
bridge = "arch_bridge"
knobs = [
    items("surface", offer(["minecraft:stone_bricks", "minecraft:bricks", "minecraft:smooth_stone"], MASONRY,
        ["minecraft:gravel"]), default = ["minecraft:stone_bricks"]),
    items("edge", offer(["minecraft:polished_andesite"], MASONRY), default = ["minecraft:polished_andesite"]),
    flag("lights", default = True),
]
# The band is the road's whole ground: its lamps stand on its kerb, not on the lots beside it.
fixed = {"kerb_lights": True}
# A bridge is paved with the road's own surface.
bridge_knobs = {"deck": "surface"}
