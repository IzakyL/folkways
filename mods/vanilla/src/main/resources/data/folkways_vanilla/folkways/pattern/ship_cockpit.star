load("folkways_vanilla:ship_kit.star", "BACK", "across", "door", "room", "way")

# A cockpit: a typewriter at the helm and a redstone link receiver in the right wall, the ship's control socket.
# Once built, the typewriter takes the receiver as its terminal, and the redstone line laid from it carries the
# helm's commands to the module it was joined to.
accepts = ["socket"]
lang = {
    "en_us": {"title": "Ship cockpit"},
    "zh_cn": {"title": "船只驾驶舱"},
    "zh_hk": {"title": "船隻駕駛艙"},
    "zh_tw": {"title": "船隻駕駛艙"},
}

def draw(site):
    door_cell = across(site, 0, 0, 0)
    terminal = across(site, 2, 0, 2)
    parts = room(site, 3, 4, 3, "minecraft:spruce_planks", "minecraft:spruce_planks", "minecraft:glass",
                 keep = [door_cell, across(site, 0, 1, 0), terminal])
    parts.extend(door(site, "minecraft:spruce_door"))
    parts.append(blocks("helm", {across(site, 0, 0, 3): "folkways_core:anonymous_typewriter[facing=%s]"
                                 % BACK[way(site)]}, labels = ["helm"]))
    parts.append(blocks("terminal", {terminal: "create:redstone_link[facing=up,receiver=true]"},
                        labels = ["socket:control"]))
    return parts

def on_built(b):
    helm = b.find(label = "helm")
    terminals = b.find(label = "socket:control")
    if helm and terminals:
        set(b.block_path(helm[0]) + "/links", terminals)
