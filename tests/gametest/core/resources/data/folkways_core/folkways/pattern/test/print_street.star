accepts = ["zone"]

def draw(site):
    return [part("paving", conform(box(site.zone.sized(height = 1)), offset = -1), ["minecraft:stone_bricks"])]
