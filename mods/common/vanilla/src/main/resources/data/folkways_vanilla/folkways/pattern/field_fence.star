# What a field district's fence is built of: the wood of the trees a forestry plants, and a wood or a fieldstone
# for each farm crop, so neighbouring fields read apart.

CROPS = [
    "minecraft:wheat",
    "minecraft:carrots",
    "minecraft:potatoes",
    "minecraft:beetroots",
    "minecraft:oak_sapling",
    "minecraft:spruce_sapling",
    "minecraft:birch_sapling",
    "minecraft:jungle_sapling",
    "minecraft:acacia_sapling",
    "minecraft:dark_oak_sapling",
    "minecraft:cherry_sapling",
    "minecraft:mangrove_propagule",
]

LAMP = "minecraft:lantern[hanging=false]"

# Crop: wood of the rails and gates, and the fieldstone of the posts, or None for posts of the same wood.
FARM = {
    "minecraft:wheat": ("oak", None),
    "minecraft:carrots": ("birch", None),
    "minecraft:potatoes": ("spruce", "cobblestone"),
    "minecraft:beetroots": ("dark_oak", "mossy_cobblestone"),
}

# What a rail joins up with beside it, as the game's own fences do: rails, gates, posts and solid ground.
JOINS = ("#minecraft:fences|#minecraft:fence_gates|#minecraft:logs|#folkways_core:field_fence|#minecraft:dirt"
    + "|minecraft:grass_block|#minecraft:base_stone_overworld|#minecraft:sand|minecraft:farmland")

def materials(crop):
    if crop in FARM:
        wood, stone = FARM[crop]
    else:
        wood = crop.split(":")[1].replace("_sapling", "").replace("_propagule", "")
        stone = None
    if stone != None:
        post = "minecraft:%s" % stone
        cap = "minecraft:%s_wall" % stone
        brick = "mossy_stone_brick" if stone == "mossy_cobblestone" else "stone_brick"
        gate_post = "minecraft:%ss" % brick
        gate_cap = "minecraft:%s_wall" % brick
    else:
        post = "minecraft:%s_log[axis=y]" % wood
        cap = None
        gate_post = "minecraft:stripped_%s_log[axis=y]" % wood
        gate_cap = None
    return {
        "rail": "minecraft:%s_fence" % wood,
        "gate": "minecraft:%s_fence_gate" % wood,
        "post": post,
        "cap": cap,
        "gate_post": gate_post,
        "gate_cap": gate_cap,
    }

def connected(site, fence, laid, x, y, z, sides):
    joined = []
    for (dx, dz, name) in sides:
        at = (x + dx, y, z + dz)
        if at in laid:
            what = laid[at]
            join = what == "rail" or not what.endswith("_wall")
        else:
            join = site.matches(point(x + dx, y, z + dz), JOINS)
        joined.append("%s=%s" % (name, "true" if join else "false"))
    return "%s[%s]" % (fence, ",".join(joined))
