load("folkways_vanilla:field_fence.star", "CROPS", "LAMP", "materials")

# A gate in a field district's fence, marked on its three ground cells across the fence line: a post, the gate,
# and a post. The gate is left standing open, so the field stays open to whoever works it.
accepts = ["path"]
knobs = [choice("crop", CROPS, default = "minecraft:wheat", icon = "minecraft:oak_fence_gate")]
lang = {
    "en_us": {"title": "Field gate", "crop": "Crop", "error.gate.points": "A field gate needs three cells"},
    "zh_cn": {"title": "田地栅栏门", "crop": "作物", "error.gate.points": "田地栅栏门需要三格"},
    "zh_hk": {"title": "田地柵欄門", "crop": "作物", "error.gate.points": "田地柵欄門需要三格"},
    "zh_tw": {"title": "田地柵欄門", "crop": "作物", "error.gate.points": "田地柵欄門需要三格"},
}

def draw(site):
    points = site.path.points
    if len(points) != 3:
        reject("error.gate.points")
    looks = materials(site.choice("crop"))
    left, gate, right = points[0], points[1], points[2]
    # The gate swings across the line it stands in: a line running east-west takes a gate facing north.
    facing = "south" if left.x != right.x else "east"
    top = max(left.y, gate.y, right.y) + 2
    laid = {point(gate.x, gate.y, gate.z): "%s[facing=%s,open=true]" % (looks["gate"], facing)}
    for side in [left, right]:
        for y in range(side.y, top):
            laid[point(side.x, y, side.z)] = looks["gate_post"]
        laid[point(side.x, top, side.z)] = looks["gate_cap"] if looks["gate_cap"] != None else looks["gate_post"]
        laid[point(side.x, top + 1, side.z)] = LAMP
    parts = [blocks("gate", laid)]
    # Whoever comes through needs headroom over the gate.
    above = point(gate.x, gate.y + 1, gate.z)
    if not site.matches(above, "air"):
        parts.append(clear("passage", cells([above])))
    return parts
