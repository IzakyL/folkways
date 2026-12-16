def draw(site):
    return [blocks("floor", {point(0, 0, 0): "minecraft:stone"})]

def on_built(b):
    set("fields/allowed", {"field": "comfort", "at": b.local(0, 0, 0), "strength": 3, "radius": 8})
