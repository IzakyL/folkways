def on_built(b):
    for cell in b.find(block = "#minecraft:beds"):
        if cell == b.local(0, 1, 0):
            set(b.block_path(cell), {"as": "bed"})
