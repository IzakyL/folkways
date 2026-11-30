# Rectangular houses in local coordinates: the entrance is on z = 0, the
# ground-floor feet are at y = 0. Material palettes and morphology are supplied
# by the caller; stateful fittings use individual block IDs.
def volume(room, x, y, z, width = 1, height = 1, depth = 1):
    return room.at(x = x, y = y, z = z).sized(width = width, height = height, depth = depth)

def fitting(role, room, state):
    return stamp(role, piece(key = {"#": state}, layers = [["#"]]), room, fit = "exact")

def floor_attachment(site, room, style):
    base = room.at(y = -style["base_height"]).sized(height = style["base_height"])
    out = [part("base", base, style["base"])]
    below = fill_below(base.sized(height = 1))
    if below != None:
        out.append(part("footing", below, style["base"]))
    out.append(part("floor", room.at(y = -1).sized(height = 1), style["floor"]))
    # A level threshold, including space to stand immediately outside the door.
    threshold = volume(room, room.width // 2 - 1, -1, -1, width = 3)
    out.append(part("threshold", threshold, style["base"]))
    out.append(clear("entry", threshold.at(y = 1).sized(height = 2)))
    if style["entry_step"]:
        out.append(strip("entry_step", threshold.at(z = -1), style["entry_step"]))
        step_footing = fill_below(threshold.at(z = -1))
        if step_footing != None:
            out.append(part("footing", step_footing, style["base"]))
    approach = fill_below(threshold)
    if approach != None:
        out.append(part("footing", approach, style["base"]))
    return out

def attach(site, room, style):
    if site.mount == "floor":
        return floor_attachment(site, room, style)
    beam = style["beam"]
    out = [part("floor", room.at(y = -1).sized(height = 1), style["floor"])]
    if site.mount == "wall":
        # Local z increases towards the wall. A stepped brace joins each
        # rear beam to the deck, including across irregular rock.
        for x in [0, room.width - 1]:
            anchors = [a for a in site.anchors if a[0] == x and a[2] >= room.depth]
            if not anchors:
                continue
            anchor = anchors[0]
            for candidate in anchors:
                if max(candidate[1], -candidate[1]) < max(anchor[1], -anchor[1]):
                    anchor = candidate
            y, z = anchor[1] - 1, anchor[2]
            out.append(part("wall_beam", volume(room, x, y, room.depth - 1,
                depth = z - room.depth + 1), beam))
            out.append(part("wall_brace", volume(room, x, min(-1, y), room.depth - 1,
                height = max(y + 1, -y - 1) + 1), beam))
            lower = anchor
            for candidate in anchors:
                if candidate[1] < lower[1]:
                    lower = candidate
            drop = -lower[1]
            if drop > 0:
                start = max(0, room.depth - 1 - drop)
                for step in range(drop):
                    out.append(part("diagonal_brace", volume(room, x, -2 - step,
                        min(room.depth - 1, start + step), height = 2), beam))
                last = min(room.depth - 1, start + drop - 1)
                out.append(part("brace_socket", volume(room, x, -1 - drop, last,
                    depth = lower[2] - last), beam))
    else:
        # The ceiling above the deck is tied to the painted roof by rods.
        roof = room.height
        for a in site.anchors:
            x, y, z = a
            if x >= 0 and x < room.width and z >= 0 and z < room.depth and y > roof + 1:
                if x in [0, room.width - 1] or z in [0, room.depth - 1]:
                    out.append(part("hanger", volume(room, x, roof, z, height = y - roof - 1), beam))
        out.append(part("hanging_beam", room.at(y = roof).sized(height = 1), beam))
    return out

def door(room, style):
    block = style["door"]
    return stamp("door", piece(key = {
        "l": block + "[facing=north,half=lower]",
        "u": block + "[facing=north,half=upper]",
    }, layers = [["l"], ["u"]]), room, fit = "exact")

def strip(role, scope, state, labels = []):
    return stamp(role, piece(key = {"#": state}, layers = [["#"]]), scope, fit = "tile", labels = labels)

def fascia(role, face, y, state):
    return strip(role, volume(face, 0, y, -1, width = face.width), state)

def walls(room, style, bays, entrance = True):
    h = room.height
    out = [part("wall", hollow(room), style["wall"], labels = ["wall"])]
    out.append(part("sill", hollow(room.sized(height = style.get("skirt_height", 1))), style["base"]))
    for turn in range(4):
        face = room.rotate(turn)
        span = face.width
        if style["waist"]:
            out.append(fascia("waist", face, -1, style["waist"]))
            if entrance and turn == 0:
                out.append(part("threshold", volume(face, span // 2 - 1, -1, -1, width = 3), style["base"]))
        if style["cornice"]:
            out.append(fascia("cornice", face, h - 1, style["cornice"]))
        if style.get("rafter") and turn % 2 == 0:
            for x in range(1, span - 1, 2):
                out.append(strip("rafter", volume(face, x, h - 1, -1), style["rafter"]))
            if style.get("eave_bracket"):
                for x in [0, span - 1]:
                    out.append(strip("eave_bracket", volume(face, x, h - 1, -1), style["eave_bracket"]))
        if style["corner_post"]:
            for x in [0, span - 1]:
                out.append(part("post", volume(face, x, 1, 0, height = h - 1),
                    style["beam"], orient = "y"))
                out.append(part("pilaster", volume(face, x, 1, -1, height = h - 2),
                    style["corner_post"], orient = "y"))
        shares = ["~1"] * bays if turn % 2 == 0 or bays != 3 else ["~1", "1", "~1"]
        if turn % 2 and style.get("side_center_window"):
            shares = ["~1"] * bays
        panels = split(face.at(x = 1).sized(width = span - 2), "x", shares,
            symmetric = True)
        ww, wh = style["window_size"]
        for i in range(len(panels)):
            panel = panels[i]
            if entrance and turn == 0 and i == bays // 2:
                continue
            if turn % 2 and style.get("side_center_window") and i != len(panels) // 2:
                continue
            if panel.width < ww:
                continue
            opening = volume(panel, (panel.width - ww) // 2, style["window_y"], 0,
                width = ww, height = wh)
            out += window(opening, style)
        if entrance and turn == 0:
            out.append(door(volume(face, span // 2, 0, 0, height = 2), style))
            if style.get("door_frame"):
                for x in [span // 2 - 1, span // 2 + 1]:
                    out.append(part("door_jamb", volume(face, x, 0, 0, height = 3),
                        style["door_frame"]))
                out.append(part("door_lintel", volume(face, span // 2 - 1, 2, 0, width = 3),
                    style["door_frame"]))
            if style.get("door_canopy"):
                canopy = volume(face, span // 2 - 1, 3, -1, width = 3)
                out.append(strip("door_canopy", canopy, style["door_canopy"]))
                out.append(strip("door_finial", volume(canopy, 0, 0, 0), style["cap_left"]))
                out.append(strip("door_finial", volume(canopy, 2, 0, 0), style["cap_right"]))
                out.append(strip("door_canopy_support", volume(face, span // 2 - 1, 2, -1, width = 3),
                    style["door_canopy_support"]))
            if style["door_hood"]:
                hood = volume(face, span // 2 - 1, 2, -2, width = 3, depth = 2)
                out.append(part("door_hood", shed(hood.sized(height = 2), rise = 1, run = 2),
                    style["door_hood"], fit = "stepped"))
    return out

def window(room, style):
    state = style["window"]
    if style["window_type"] == "shutter":
        state += "[facing=north,open=true]"
    else:
        state += "[east=true,west=true]"
    out = [strip("window", room, state)]
    if style["window_hood"]:
        out.append(strip("window_hood", volume(room, 0, room.height, -1, width = room.width),
            style["window_hood"]))
    if style["window_sill"]:
        out.append(strip("window_sill", volume(room, 0, -1, style.get("sill_offset", -1), width = room.width),
            style["window_sill"]))
    return out

def floor(room, style, y, ladder = False):
    deck = room.at(y = y).sized(height = 1)
    if ladder:
        return part("floor", subtract(deck, volume(room, 1, y, 1)), style["floor"])
    return part("floor", deck, style["floor"])

def ladder(room, height):
    return stamp("ladder", piece(key = {"l": "minecraft:ladder[facing=east]"},
        layers = [["l"] for _ in range(height)]), volume(room, 1, 0, 1, height = height), fit = "exact")

def courses(across, rise, run):
    return (across // 2 * rise + run - 1) // run + 2

def horse_wall(room, style):
    # Horizontal white wall sections, each with its own projecting tile coping.
    rise, run = style["pitch"]
    out = []
    for turn in [1, 3]:
        end = room.rotate(turn).sized(depth = 1)
        if style.get("horse_tiers"):
            end = end.outset(x = style["eaves"])
            sections = split(end, "x", ["~1", "~1", "~2", "~1", "~1"], symmetric = True)
            for i in range(len(sections)):
                section = sections[i]
                tier = min(i, len(sections) - i - 1)
                height = style["horse_tiers"][tier]
                out.append(part("firewall", section.sized(height = height), style["wall"]))
                cap = section.at(y = height, z = -1).sized(height = 1, depth = 2)
                out.append(strip("firewall_cap", cap, style["gable_cap"]))
                out.append(strip("firewall_coping", section.at(y = height), style["cap_ridge"]))
                out.append(strip("firewall_finial", volume(section, 0, height, 0),
                    style["cap_left"]))
                out.append(strip("firewall_finial", volume(section, section.width - 1, height, 0),
                    style["cap_right"]))
            continue
        sections = split(end, "x", ["~1", "~1", "~1"], symmetric = True)
        for i in range(len(sections)):
            section = sections[i]
            distance = room.depth // 2 if i == 1 else section.width - 1
            height = 2 + ((distance + style["eaves"]) * rise + run - 1) // run
            out.append(part("firewall", section.sized(height = height), style["wall"]))
            cap = section.at(y = height, z = -1).sized(height = 1, depth = 2)
            out.append(strip("firewall_cap", cap, style["gable_cap"]))
    return out

def roof(room, style):
    # The ceiling is continuous independently of the roof's fitted skin.
    out = [floor(room, style, 0), part("ceiling_edge", hollow(room), style["wall"])]
    rise, run = style["pitch"]
    kind = style["roof_type"]
    end = style["gable_type"]
    overhang = style["eaves"]
    x_eaves = overhang if end == "overhang" or kind != "gable" else 0
    roof_y = style.get("roof_y", 1)
    eaves = room.at(y = roof_y).outset(x = x_eaves, z = overhang)
    if kind == "gable":
        shape = gable(eaves.sized(height = courses(eaves.depth, rise, run)), rise = rise, run = run)
    elif kind == "hip":
        shape = hip(eaves.sized(height = courses(min(eaves.width, eaves.depth), rise, run)),
            rise = rise, run = run)
    elif kind == "shed":
        shape = shed(eaves.sized(height = courses(2 * eaves.depth, rise, run)), rise = rise, run = run)
    else:
        shape = box(eaves)
    if kind == "gable" and end in ["plain", "overhang"]:
        ends = group(comp(room.at(y = 1).sized(height = courses(eaves.depth, rise, run)), "left") +
            comp(room.at(y = 1).sized(height = courses(eaves.depth, rise, run)), "right"))
        out.append(part("gable", intersect(under(shape, eaves), ends), style["wall"]))
    out.append(part("tiles", shape, style["roof"], fit = "stepped", labels = ["roof"]))
    if kind == "gable" and style.get("eave_tile"):
        for z in [0, eaves.depth - 1]:
            out.append(strip("eave_tile", volume(eaves, 0, 0, z, width = eaves.width),
                style["eave_tile"]))
    if kind in ["gable", "shed"]:
        out.append(part("ridge", group(comp(shape, "ridge")), style["ridge"], fit = "stepped",
            labels = ["roof"]))
    if kind == "gable" and end == "horse":
        out += horse_wall(room.at(y = roof_y), style)
    return out

def bed(room, style):
    block = style["bed"]
    return stamp("bed", piece(key = {
        "f": block + "[facing=north,part=foot]",
        "h": block + "[facing=north,part=head]",
    }, layers = [["h", "f"]]), room.sized(width = 1, height = 1, depth = 2), fit = "exact")

def furniture(room, style, occupants):
    w, d, h = room.width, room.depth, room.height
    out = []
    first = w // 2 - occupants + 1
    for i in range(occupants):
        out.append(bed(volume(room, first + i * 2, 0, d - 3), style))
    out += [
        fitting("storage", volume(room, 1, 0, d - 2), style["storage"]),
        fitting("decoration", volume(room, w - 2, 0, d - 2), style["decoration"]),
        fitting("table", volume(room, w - 2, 0, 3), style["table"]),
        fitting("tabletop", volume(room, w - 2, 1, 3), style["tabletop"]),
        part("carpet", volume(room, w // 2 - 1, 0, 3, width = 3, depth = 2), [style["carpet"]]),
    ]
    # A grid of hanging lights, at most four cells apart, leaves the
    # walking plane unobstructed and lights even the corners at night.
    lamp_y = min(h - 1, 4)
    for z in range(2, d - 1, 3):
        for x in range(2, w - 1, 3):
            out.append(fitting("lamp", volume(room, x, lamp_y, z), style["lamp"] + "[hanging=true]"))
            if lamp_y < h - 1:
                out.append(strip("lamp_chain", volume(room, x, lamp_y + 1, z, height = h - lamp_y - 1),
                    "minecraft:chain[axis=y]"))
    return out

def house(site, room, style, bays, occupants, storeys = 1):
    h = style["storey_height"]
    tall = storeys * h + storeys - 1
    out = [clear("interior", room.sized(height = tall + room.depth + 2))]
    out += attach(site, room, style)
    for i in range(storeys):
        level = room.at(y = i * (h + 1)).sized(height = h)
        out += walls(level, style, bays, entrance = i == 0)
        if i == 0:
            out += furniture(level, style, occupants)
        if i < storeys - 1:
            out.append(floor(level, style, h, ladder = True))
            out += [ladder(level, h + 1)]
    out += roof(room.at(y = tall).sized(height = 1), style)
    return out
