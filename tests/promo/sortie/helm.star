load("@std//math", "atan2", "pi", "sqrt")

# The sortie ship keeps altitude when the director picks a point on land or water.
def reference(pose, args):
    order = args["order"]
    if order == "stop":
        return {}
    x, y, z = pose["position"]
    yaw = pose["yaw"]
    if order in ("climb", "descend"):
        x, y, z = pose["destination"]
        y += 5 if order == "climb" else -5
    elif order != "hold":
        tx, _, tz = args["target"]
        dx, dz = tx + 0.5 - x, tz + 0.5 - z
        distance = sqrt(dx * dx + dz * dz)
        if order == "fly":
            x, z = tx + 0.5, tz + 0.5
        elif distance > 0.01:
            yaw = atan2(-dx, dz) * 180 / pi
            if order in ("cruise", "fast"):
                scale = (8 if order == "fast" else 4) / distance
                return {"velocity": [dx * scale, 0, dz * scale], "yaw": yaw}
    return {"position": [x, y, z], "yaw": yaw}

def step(state, readings, args):
    if readings["_failure"]:
        return None, [fail_permanent(readings["_failure"])]
    if state:
        return None, [done()]
    return True, [write("servo", reference(readings["servo.pose"], args))]
