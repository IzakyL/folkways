def on_built(b):
    if b.name == "Unrecorded" and b.id != None:
        fail("an unrecorded structure has no state path")
    for cell in b.find(block = "#minecraft:beds"):
        if b.delegation(cell) != None:
            set(b.block_path(cell), {"as": "bed"})
    p = b.local(0, 0, 0)
    corner = {"x": p[0], "y": p[1], "z": p[2]}
    set("facilities/hall", {"kind": "folkways_vanilla:damage_control", "dimension": b.dim,
                           "from": corner, "to": corner})
