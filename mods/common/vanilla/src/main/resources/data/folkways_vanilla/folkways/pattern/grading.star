lang = {
    "zh_hk": {
        "error.road.points": "道路至少需要兩個不同的點",
        "error.road.bend": "路徑在第 %s 個點處折返，轉角不得超過 135°",
        "error.internal": "繪製時發生內部錯誤",
        "error.road.ground": "道路 (%s, %s) 附近下方沒有地面",
        "error.road.water_depth": "水深超過 %s 格，請改用拱橋",
        "error.road.water_crossing": "水面超過 %s 格，請改用拱橋",
        "error.road.grade": "坡度過陡：兩端高差 %s 格，路長僅 %s 格",
        "error.road.point_grade": "坡度過陡：第 %s、%s 個點高差 %s 格，相距僅 %s 格",
        "error.road.water_grade": "道路無法既高出水面又與兩端地面銜接",
        "error.road.earthworks": "地形起伏過大，需要挖填 %s 格；請增加路徑點或改建橋樑",
        "error.road.side_ground": "道路旁 (%s, %s) 沒有地面",
    },
    "zh_tw": {
        "error.road.points": "道路至少需要兩個不同的點",
        "error.road.bend": "路徑在第 %s 個點處折返，轉角不得超過 135°",
        "error.internal": "繪製時發生內部錯誤",
        "error.road.ground": "道路 (%s, %s) 附近下方沒有地面",
        "error.road.water_depth": "水深超過 %s 格，請改用拱橋",
        "error.road.water_crossing": "水面超過 %s 格，請改用拱橋",
        "error.road.grade": "坡度過陡：兩端高差 %s 格，路長僅 %s 格",
        "error.road.point_grade": "坡度過陡：第 %s、%s 個點高差 %s 格，相距僅 %s 格",
        "error.road.water_grade": "道路無法既高出水面又與兩端地面銜接",
        "error.road.earthworks": "地形起伏過大，需要挖填 %s 格；請增加路徑點或改建橋梁",
        "error.road.side_ground": "道路旁 (%s, %s) 沒有地面",
    },
    "en_us": {
        "error.road.points": "A road needs two different points",
        "error.road.bend": "The path doubles back at point %s; bends up to 135° are allowed",
        "error.internal": "An internal drawing error occurred",
        "error.road.ground": "No ground under the road near (%s, %s)",
        "error.road.water_depth": "Water deeper than %s blocks — build an arch bridge here",
        "error.road.water_crossing": "Water crossing longer than %s blocks — build an arch bridge here",
        "error.road.grade": "Too steep: the ends differ by %s blocks over %s",
        "error.road.point_grade": "Too steep: points %s and %s differ by %s blocks over %s",
        "error.road.water_grade": "The road cannot climb clear of the water and still meet the ground at both ends",
        "error.road.earthworks": "The ground is too uneven: it would take %s blocks of cut or fill; add points or bridge the gap",
        "error.road.side_ground": "No ground beside the road at (%s, %s)",
    },
    "zh_cn": {
        "error.road.points": "道路至少需要两个不同的点",
        "error.road.bend": "路径在第 %s 个点处折返，转角不得超过 135°",
        "error.internal": "绘制时发生内部错误",
        "error.road.ground": "道路 (%s, %s) 附近下方没有地面",
        "error.road.water_depth": "水深超过 %s 格，请改用拱桥",
        "error.road.water_crossing": "水面超过 %s 格，请改用拱桥",
        "error.road.grade": "坡度过陡：两端高差 %s 格，路长仅 %s 格",
        "error.road.point_grade": "坡度过陡：第 %s、%s 个点高差 %s 格，相距仅 %s 格",
        "error.road.water_grade": "道路无法既高出水面又与两端地面衔接",
        "error.road.earthworks": "地形起伏过大，需要挖填 %s 格；请增加路径点或改建桥梁",
        "error.road.side_ground": "道路旁 (%s, %s) 没有地面",
    },
}

NEARLY = 0.000001
FAR = 1000000.0

def floor(value):
    whole = int(value)
    return whole - 1 if whole > value else whole

def size(value):
    return -value if value < 0 else value

def ceil(value):
    whole = int(value)
    return whole + 1 if whole < value else whole

def root(value):
    if value <= 0:
        return 0.0
    guess = max(1.0, value / 2.0)
    for _ in range(64):
        better = (guess + value / guess) / 2.0
        if size(better - guess) < 0.000000001:
            return better
        guess = better
    return guess

def runs_of(marks):
    runs = []
    start = 0.0
    for i in range(len(marks) - 1):
        ax, az = marks[i]
        bx, bz = marks[i + 1]
        length = root((bx - ax) * (bx - ax) + (bz - az) * (bz - az))
        runs.append({"ax": ax, "az": az, "bx": bx, "bz": bz, "ux": (bx - ax) / length,
            "uz": (bz - az) / length, "length": length, "start": start})
        start += length
    return {"runs": runs, "length": start}

def low_normal(run):
    x, z = -run["uz"], run["ux"]
    return (-x, -z) if x > 0 or (x == 0 and z > 0) else (x, z)

def centreline(site, width):
    marks = []
    heights = []
    for p in site.path.points:
        spot = (p.x + 0.5, p.z + 0.5)
        if not marks or marks[-1] != spot:
            marks.append(spot)
            heights.append(p.y)
    if len(marks) < 2:
        reject("error.road.points")
    line = runs_of(marks)
    line["heights"] = heights
    runs = line["runs"]
    for j in range(1, len(runs)):
        if runs[j - 1]["ux"] * runs[j]["ux"] + runs[j - 1]["uz"] * runs[j]["uz"] < -0.7072:
            reject("error.road.bend", j + 1)
    if width % 2 == 1:
        return line
    shifted = []
    for i in range(len(marks)):
        before = runs[max(0, i - 1)]
        after = runs[min(len(runs) - 1, i)]
        ax, az = low_normal(before)
        bx, bz = low_normal(after)
        scale = 0.5 / (1.0 + ax * bx + az * bz)
        shifted.append((marks[i][0] + (ax + bx) * scale, marks[i][1] + (az + bz) * scale))
    line = runs_of(shifted)
    line["heights"] = heights
    return line

def locate(line, cx, cz, half):
    runs = line["runs"]
    last = len(runs) - 1
    best = None
    for j in range(len(runs)):
        run = runs[j]
        rx = cx - run["ax"]
        rz = cz - run["az"]
        t = rx * run["ux"] + rz * run["uz"]
        side = size(rz * run["ux"] - rx * run["uz"])
        over = 0.0
        if t < 0:
            if j == 0:
                over = -t - 0.5
            else:
                before = runs[j - 1]
                if (cx - before["ax"]) * before["ux"] + (cz - before["az"]) * before["uz"] <= before["length"]:
                    continue
                side = root(rx * rx + rz * rz)
            t = 0.0
        elif t > run["length"]:
            if j == last:
                over = t - run["length"] - 0.5
            else:
                after = runs[j + 1]
                if (cx - after["ax"]) * after["ux"] + (cz - after["az"]) * after["uz"] >= 0:
                    continue
                ex = cx - run["bx"]
                ez = cz - run["bz"]
                side = root(ex * ex + ez * ez)
            t = run["length"]
        beyond = side - half
        if over > 0:
            beyond = over if beyond <= 0 else root(beyond * beyond + over * over)
        if best == None or beyond < best[0]:
            best = (beyond, run["start"] + t)
    return best

def at(line, s):
    for run in line["runs"]:
        if s <= run["start"] + run["length"] or run == line["runs"][-1]:
            d = max(0.0, min(run["length"], s - run["start"]))
            return run["ax"] + run["ux"] * d, run["az"] + run["uz"] * d, run
    reject("error.internal")

def landings(line, half):
    runs = line["runs"]
    spans = []
    for j in range(1, len(runs)):
        dot = runs[j - 1]["ux"] * runs[j]["ux"] + runs[j - 1]["uz"] * runs[j]["uz"]
        if dot > 0.9999:
            continue
        cross = size(runs[j - 1]["ux"] * runs[j]["uz"] - runs[j - 1]["uz"] * runs[j]["ux"])
        reach = half * cross / (1.0 + dot) + 1.0
        spans.append((runs[j]["start"] - reach, runs[j]["start"] + reach))
    return spans

def flat(spans, a, b):
    covered = 0.0
    for low, high in spans:
        covered += max(0.0, min(b, high) - max(a, low))
    return min(b - a, covered)

def survey(site, line, width):
    stations = []
    runs = line["runs"]
    for j in range(len(runs)):
        run = runs[j]
        steps = max(1, ceil(run["length"] - NEARLY))
        for m in range(0 if j == 0 else 1, steps + 1):
            d = run["length"] * m / steps
            stations.append({"s": run["start"] + d, "x": run["ax"] + run["ux"] * d,
                "z": run["az"] + run["uz"] * d, "run": j})
    reach = width // 2
    for station in stations:
        run = runs[station["run"]]
        heights = []
        water = None
        for o in range(-reach, reach + 1):
            cx = floor(station["x"] - run["uz"] * o)
            cz = floor(station["z"] + run["ux"] * o)
            ground = site.ground(cx, cz)
            if ground == None:
                # The verge of a road may fall away into nothing; its middle may not.
                if o != 0:
                    continue
                reject("error.road.ground", cx, cz)
            heights.append(ground)
            if o == 0:
                station["centre"] = ground
            above = point(cx, ground + 1, cz)
            if site.matches(above, "fluid"):
                depth = site.probe(above, "up", until = "!fluid", max = 32)
                top = ground + (depth if depth != None else 32)
                water = top if water == None else max(water, top)
                station["bed"] = ground if "bed" not in station else min(station["bed"], ground)
        heights = sorted(heights)
        station["ground"] = heights[len(heights) // 2]
        station["water"] = water
    return stations

def profile(site, line, width, grade = 0.5, smoothing = 4.0, deepest = 8, crossing = 24, drowned = 6):
    stations = survey(site, line, width)
    count = len(stations)
    floors = []
    for station in stations:
        wet = station["water"]
        floors.append(None if wet == None else wet + 1)
        station["dry"] = station["ground"] if wet == None else max(station["ground"], wet + 1)
    wet_from = None
    for i in range(count):
        station = stations[i]
        if station["water"] != None:
            if station["water"] - station["bed"] > drowned:
                reject("error.road.water_depth", drowned)
            if wet_from == None:
                wet_from = station["s"]
            if station["s"] - wet_from > crossing:
                reject("error.road.water_crossing", crossing)
        else:
            wet_from = None
    spans = landings(line, width / 2.0)
    run = [0.0]
    for i in range(1, count):
        a = stations[i - 1]["s"]
        b = stations[i]["s"]
        run.append(run[i - 1] + (b - a) - flat(spans, a, b))
    total = run[count - 1]

    # A point left on the ground lets the road follow the ground there. A point lifted off it or sunk into it is the
    # middle of the road at that height, and the stretches that meet at it run straight to it: in a cutting where
    # they pass under a little ground, in a tunnel where they pass under more than deepest of it.
    runs = line["runs"]
    at_mark = [0]
    for one in runs:
        at_mark.append(at_mark[-1] + max(1, ceil(one["length"] - NEARLY)))
    ends = []
    held = []
    for m in range(len(at_mark)):
        station = stations[at_mark[m]]
        given = line["heights"][m]
        moved = given > station["dry"] + 1 or given < station["centre"] - 1
        held.append(moved)
        ends.append(given if moved else station["centre"] if m == 0 or m == len(at_mark) - 1 else station["dry"])
    first = ends[0]
    last = ends[-1]
    if True not in held and size(last - first) > grade * total + NEARLY:
        reject("error.road.grade", size(last - first), int(line["length"]))
    fixed = [None] * count
    ruled = [False] * count
    fixed[0] = first
    fixed[count - 1] = last
    for j in range(len(runs)):
        if not (held[j] or held[j + 1]):
            continue
        a = at_mark[j]
        b = at_mark[j + 1]
        length = run[b] - run[a]
        if size(ends[j + 1] - ends[j]) > grade * length + NEARLY:
            reject("error.road.point_grade", j + 1, j + 2, size(ends[j + 1] - ends[j]), int(runs[j]["length"]))
        for i in range(a, b + 1):
            fixed[i] = ends[j] + (ends[j + 1] - ends[j]) * ((run[i] - run[a]) / length if length > 0 else 0.0)
            ruled[i] = True

    targets = []
    for i in range(count):
        summed = 0.0
        taken = 0
        for k in range(max(0, i - 3 * int(smoothing)), min(count, i + 3 * int(smoothing) + 1)):
            if size(stations[k]["s"] - stations[i]["s"]) <= smoothing:
                summed += stations[k]["dry"]
                taken += 1
        targets.append(summed / taken)
    # How low and how high the road may stand at each station: as fixed where it is, clear of any water, and
    # within the grade of what is fixed on either side.
    low = []
    high = []
    for i in range(count):
        if fixed[i] != None:
            low.append(fixed[i])
            high.append(fixed[i])
        else:
            low.append(floors[i] if floors[i] != None else -FAR)
            high.append(FAR)
    for i in range(1, count):
        step = grade * (run[i] - run[i - 1])
        low[i] = max(low[i], low[i - 1] - step)
        high[i] = min(high[i], high[i - 1] + step)
    for i in range(count - 2, -1, -1):
        step = grade * (run[i + 1] - run[i])
        low[i] = max(low[i], low[i + 1] - step)
        high[i] = min(high[i], high[i + 1] + step)
    heights = []
    for i in range(count):
        if low[i] > high[i] + NEARLY:
            reject("error.road.water_grade")
        heights.append(max(low[i], min(high[i], targets[i])))
    for i in range(1, count):
        step = grade * (run[i] - run[i - 1])
        heights[i] = max(heights[i - 1] - step, min(heights[i - 1] + step, heights[i]))
    for i in range(count - 2, -1, -1):
        step = grade * (run[i + 1] - run[i])
        heights[i] = max(heights[i + 1] - step, min(heights[i + 1] + step, heights[i]))
    worst = 0
    for i in range(count):
        stations[i]["y"] = heights[i]
        cut = stations[i]["dry"] - heights[i]
        stations[i]["bored"] = ruled[i] and cut > deepest and stations[i]["water"] == None
        if not stations[i]["bored"]:
            worst = max(worst, ceil(size(cut)))
    if worst > deepest:
        reject("error.road.earthworks", worst)
    return {"stations": stations, "depth": worst}

# Whether the road runs under the hill at s: the nearer station tells.
def bored(profile, s):
    stations = profile["stations"]
    low = 0
    high = len(stations) - 1
    for _ in range(32):
        if high - low <= 1:
            break
        middle = (low + high) // 2
        if stations[middle]["s"] <= s:
            low = middle
        else:
            high = middle
    return stations[low if s - stations[low]["s"] <= stations[high]["s"] - s else high]["bored"]

def level(profile, s):
    stations = profile["stations"]
    low = 0
    high = len(stations) - 1
    if s <= stations[low]["s"]:
        return stations[low]["y"]
    if s >= stations[high]["s"]:
        return stations[high]["y"]
    for _ in range(32):
        if high - low <= 1:
            break
        middle = (low + high) // 2
        if stations[middle]["s"] <= s:
            low = middle
        else:
            high = middle
    a = stations[low]
    b = stations[high]
    span = b["s"] - a["s"]
    return a["y"] if span <= 0 else a["y"] + (b["y"] - a["y"]) * (s - a["s"]) / span

def trace(profile):
    return [[station["x"] - 0.5, station["y"], station["z"] - 0.5] for station in profile["stations"]]

def bed(y):
    return ceil(y - 0.75)

def earthworks(site, line, profile, width, shoulder = 1, headroom = 4, canopy = 8):
    half = width / 2.0
    spread = int(half) + shoulder + profile["depth"] + 2
    xs = [run["ax"] for run in line["runs"]] + [line["runs"][-1]["bx"]]
    zs = [run["az"] for run in line["runs"]] + [line["runs"][-1]["bz"]]
    columns = {}
    fill = []
    dig = []
    crown = []
    for x in range(floor(min(xs)) - spread, floor(max(xs)) + spread + 1):
        for z in range(floor(min(zs)) - spread, floor(max(zs)) + spread + 1):
            beyond, s = locate(line, x + 0.5, z + 0.5, half)
            if beyond > spread:
                continue
            ground = site.ground(x, z)
            if ground == None:
                # Beside the road the ground may end, at a drop or the edge of the world: nothing is banked there.
                if beyond > 0:
                    continue
                reject("error.road.side_ground", x, z)
            top = bed(level(profile, s))
            k = 0 if beyond < -NEARLY else max(1, ceil(beyond))
            if bored(profile, s) and ground - top > headroom + 1:
                # Under a hill only the way itself is dug, as high as its headroom, and the hill is left standing.
                if k <= shoulder:
                    columns[(x, z)] = (k, top)
                if k == 0:
                    for y in range(top + 1, top + headroom + 1):
                        dig.append((x, y, z))
                continue
            slope = max(0, k - shoulder)
            low = top - 1 if k == 0 else top - slope
            high = top if k == 0 else top + slope
            for y in range(ground + 1, low + 1):
                if k == 0 or site.matches(point(x, y, z), "air|replaceable"):
                    fill.append((x, y, z))
            if k <= shoulder:
                columns[(x, z)] = (k, top)
            if k == 0:
                cleared = max(high, top + headroom)
                if ground > high:
                    cleared = max(cleared, ground + 2)
                for y in range(cleared + 1, top + canopy + 1):
                    crown.append((x, y, z))
                for y in range(high + 1, cleared + 1):
                    dig.append((x, y, z))
    return {"columns": columns, "fill": fill, "dig": dig, "crown": crown}

def band(site, reach, low, high, of):
    found = []
    for stretch in site.path.stretches:
        room = stretch.sized(width = 2 * reach + 1, anchor = "center").at(z = -reach - 1)
        room = room.sized(depth = stretch.depth + 2 * reach + 2).at(y = low - stretch.origin.y)
        cells = terrain(room.sized(height = high - low + 1), of = of)
        if cells != None:
            found.append(cells)
    return group(found) if found else None

def only(site, listed, reach, of):
    if not listed:
        return None
    ys = [cell[1] for cell in listed]
    around = band(site, reach, min(ys), max(ys), of)
    if around == None:
        return None
    return trim(cells(listed), to = around)

# The blocks a graded lot may wear on top, and what lies under each where the lot is filled.
SURFACES = {
    "minecraft:grass_block": "minecraft:dirt",
    "minecraft:podzol": "minecraft:dirt",
    "minecraft:mycelium": "minecraft:dirt",
    "minecraft:coarse_dirt": "minecraft:dirt",
    "minecraft:dirt": "minecraft:dirt",
    "minecraft:moss_block": "minecraft:dirt",
    "minecraft:mud": "minecraft:mud",
    "minecraft:snow_block": "minecraft:dirt",
    "minecraft:sand": "minecraft:sand",
    "minecraft:red_sand": "minecraft:red_sand",
    "minecraft:gravel": "minecraft:gravel",
    "minecraft:stone": "minecraft:stone",
}
WALLS = {
    "minecraft:sand": ["minecraft:sandstone"],
    "minecraft:red_sand": ["minecraft:red_sandstone"],
}
RETAINED = 2

def surface(site):
    for block in site.survey(site.zone).blocks:
        if block in SURFACES:
            return block
    return "minecraft:grass_block"

# A district terrace levels a pad for a building on a slope and grades the rest of its lot back into the ground
# around it. The zone is the lot, its top the first clear height over the pad, and the knobs how far the pad stands
# in from each side of the lot. Around the pad the ground is cut and filled to within a step of one cell per cell of
# the pad, so the lot meets its neighbours as a bank in the soil it already wears; only where a lot edge would still
# stand more than RETAINED cells over the ground beyond it is the fill faced with a low stone wall.
def terrace(site):
    zone = site.zone
    near = zone.origin
    far = zone.at(x = zone.width - 1, z = zone.depth - 1).origin
    x0 = min(near.x, far.x)
    x1 = max(near.x, far.x)
    z0 = min(near.z, far.z)
    z1 = max(near.z, far.z)
    px0 = x0 + site.count("west")
    px1 = x1 - site.count("east")
    pz0 = z0 + site.count("north")
    pz1 = z1 - site.count("south")
    pad = zone.height - 2
    top = surface(site)
    soil = SURFACES[top]
    # Bare rock rather than masonry: the lot still reads as ground the district may build over again.
    wall = WALLS.get(top, mix({"minecraft:stone": 3, "minecraft:andesite": 2, "minecraft:tuff": 1}))
    dig = []
    fill = []
    faced = []
    skin = []
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            ground = site.ground(x, z)
            if ground == None:
                continue
            dx = max(px0 - x, 0, x - px1)
            dz = max(pz0 - z, 0, z - pz1)
            if dx == 0 and dz == 0:
                target = pad
            else:
                # A seeded quarter-cell of slack keeps the banks from running in ruled lines.
                reach = int(root(dx * dx + dz * dz) + 0.25 * site.rand(4))
                target = max(pad - reach, min(pad + reach, ground))
            if target == ground:
                continue
            edge = x == x0 or x == x1 or z == z0 or z == z1
            if ground > target:
                for y in range(target + 1, ground + 1):
                    dig.append((x, y, z))
                # Plants and trees on the dug ground go with it rather than float.
                for y in range(ground + 1, ground + 12):
                    if not site.matches(point(x, y, z), "foliage|replaceable"):
                        break
                    dig.append((x, y, z))
            else:
                held = edge and target - ground > RETAINED
                for y in range(ground + 1, target):
                    (faced if held else fill).append((x, y, z))
            skin.append((x, target, z))
    out = []
    if dig:
        out.append(clear("terrace_cut", cells(dig)))
    if fill:
        out.append(part("terrace_fill", cells(fill), [soil]))
    if faced:
        out.append(part("terrace_wall", cells(faced), wall))
    if skin:
        out.append(part("terrace_surface", cells(skin), [top]))
    return out
