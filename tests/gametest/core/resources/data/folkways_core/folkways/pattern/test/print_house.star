accepts = ["zone"]
footprint = footprint(width = (2, 3), depth = (2, 3), front = "street")

def draw(site):
    return [part("house", box(site.zone.sized(height = 1)), ["minecraft:bricks"])]
