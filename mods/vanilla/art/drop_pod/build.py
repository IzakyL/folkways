"""Generate the drop pod models and textures in two styles, plus Blender previews.

The industrial launcher and crew pod are built from vanilla iron and anvil steel textures and ship in the mod.
The Create: Liberate stratagem pods ship as the built-in `droppod_liberate` resource pack. That pack holds
no Liberate pixels: every texel is a coordinate into `createliberate:entity/stratagem_materials`,
which the block atlas resolves at load time through a `paletted_permutations` source.
"""
import json
import os
import shutil
import struct
import tempfile
import zlib
from math import radians, sqrt
from pathlib import Path
from zipfile import ZipFile

import bpy
from mathutils import Matrix, Vector

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]
RESOURCES = HERE.parents[1] / "src/main/resources"
ASSETS = RESOURCES / "assets/folkways_vanilla"
PACK = RESOURCES / "resourcepacks/droppod_liberate"
PACK_ASSETS = PACK / "assets/folkways_vanilla"
CLIENT_JAR = Path.home() / ".gradle/caches/neoformruntime/artifacts/minecraft_1.21.1_client.jar"
# Only the previews read Liberate's texture; nothing derived from it is written into the mod.
LIBERATE_JARS = sorted(ROOT.glob(".blockwright-store/cache/*/createliberate-*.jar"))
PREVIEWS = Path(os.environ.get("DROP_POD_PREVIEWS", tempfile.gettempdir()))
SIDES = ("north", "south", "west", "east", "up", "down")
VANILLA_SOURCES = ("iron_block", "anvil", "spruce_planks")
LIBERATE_SHEET = "createliberate:entity/stratagem_materials"
KEY_BLUE = 0x5A  # a key texel is (x, y, KEY_BLUE); hand-picked colours never use this blue
LEAF_PIVOT = (-3, -3, 8)
PODS = ("crew_pod", "supply_pod", "emplacement_pod")
# The mod's own launcher and crew pod keep the industrial style; the stratagem pods exist only with
# Create: Liberate and are drawn only in its style.
BASE_PODS = ("crew_pod", "supply_pod")
LIBERATE_PODS = ("emplacement_pod",)


# ---------------------------------------------------------------- pixels

def clamp(c):
    return max(0, min(255, round(c)))


def shade(rgb, k, tint=(1, 1, 1)):
    return tuple(clamp(c * k * t) for c, t in zip(rgb, tint))


def hexrgb(text):
    return tuple(bytes.fromhex(text))


class Vanilla:
    """16 × 16 samplers over vanilla block textures."""

    def __init__(self, extracted):
        self.images = {}
        for name in VANILLA_SOURCES:
            image = bpy.data.images.load(
                str(extracted / f"assets/minecraft/textures/block/{name}.png"), check_existing=True)
            w, h = image.size
            px = list(image.pixels)
            self.images[name] = [[tuple(clamp(255 * px[4 * ((h - 1 - y) * w + x) + i]) for i in range(3))
                                  for x in range(16)] for y in range(16)]

    def __call__(self, name, x, y):
        return self.images[name][y % 16][x % 16]


def liberate(col, row, sub):
    """Key colour of a texel in one 16 × 16 quarter of a stratagem_materials swatch.

    Swatches are 32 × 32: sub 0 is the framed plate, 1 the plain fill, 2 the vents, 3 the lined plate.
    """
    ox, oy = 32 * col + 16 * (sub % 2), 32 * row + 16 * (sub // 2)
    return lambda x, y: (ox + x, oy + y, KEY_BLUE)


# ---------------------------------------------------------------- styles

def vanilla_style(v):
    # Vanilla iron_block is near white; darken it to read as worked iron beside the steel.
    iron = lambda x, y: shade(v("iron_block", x, y), 0.8)
    steel_tint = (0.93, 0.98, 1.06)
    steel = lambda x, y: shade(v("anvil", x, y), 1.32, steel_tint)
    dark = lambda x, y: shade(v("anvil", x, y), 0.95, steel_tint)
    spruce = lambda x, y: v("spruce_planks", x, y)

    def casing(rim, inner, rivets=True):
        """A plate inside a two-pixel bevelled rim, riveted at the corners."""
        def pixel(x, y):
            if x in (0, 15) or y in (0, 15):
                return shade(rim(x, y), 0.55)
            if x in (1, 14) or y in (1, 14):
                return shade(rim(x, y), 1.0 if x == 1 or y == 1 else 0.78)
            if rivets and (x, y) in ((3, 3), (12, 3), (3, 12), (12, 12)):
                return shade(iron(x, y), 1.05)
            if rivets and (x, y) in ((4, 4), (13, 4), (4, 13), (13, 13)):
                return shade(inner(x, y), 0.6)
            if x == 2 or y == 2:
                return shade(inner(x, y), 0.72)
            return inner(x, y)
        return pixel

    yellow, black = hexrgb("e9b02a"), hexrgb("2c2d31")

    def hazard(x, y):
        stripe = yellow if (x + y) // 3 % 2 == 0 else black
        row = y % 4
        if row == 0:
            return shade(iron(x, y), 0.95)
        if row == 3:
            return shade(iron(x, y), 0.55)
        return shade(stripe, 1.0 if row == 1 else 0.86)

    def crate(x, y):
        # A paper seal survives the crop on the larger parcels.
        if 4 <= x <= 11 and 3 <= y <= 6:
            return colours["I" if y < 5 or x > 8 else "+"]
        if 3 <= x <= 12 and 9 <= y <= 12:
            return shade(spruce(x, y), 1.17)
        if x in (0, 15) or y in (0, 15):
            return shade(iron(x, y), 0.62)
        if y in (7, 8):
            return shade(iron(x, y), 0.9 if y == 7 else 0.7)
        return spruce(x, y)

    def tread(x, y):
        # Raised diamond plate, like a vanilla iron trapdoor seen from above.
        if (x + y) % 4 == 0 and (x - y) % 8 == 0:
            return shade(iron(x, y), 0.95)
        if (x + y) % 4 == 1 and (x - y - 1) % 8 == 0:
            return shade(dark(x, y), 0.7)
        return dark(x, y)

    # Draw at the final face resolution. Dots sample the underlying block material.
    palette = {
        "#": "222632", "-": "383e49", "=": "545d66", "+": "80878a",
        "i": "b4b2a6", "I": "dad6c4", "*": "fff3d1",
        "o": "984925", "a": "de792c", "A": "ffbc51",
        "t": "16404b", "g": "226572", "G": "449f9e", "L": "94ebd6",
    }
    colours = {key: hexrgb(value) for key, value in palette.items()}

    def panel(material, *rows):
        assert len(rows) <= 16 and all(len(row) == len(rows[0]) <= 16 for row in rows)
        left = (16 - len(rows[0])) // 2

        def pixel(x, y):
            key = rows[min(y, len(rows) - 1)][max(0, min(x - left, len(rows[0]) - 1))]
            return material(x, y) if key == "." else colours[key]
        return pixel

    shell = lambda x, y: shade(iron(x, y), 1.03, (1.04, 1.0, 0.92))
    window = panel(shell,
        "+iiiiiiiii=",
        "I.........+",
        "i..+++++..+",
        "i.+#####=.+",
        "i.#GLGgt#.+",
        "i.#LGggt#.+",
        "i.#gggtt#.+",
        "i.#ttttt#.+",
        "i.=#####-.+",
        "i..IIIII..+",
        "i.........+",
        "GGGGGGGGGGG",
        "ggggggggggg")
    hatch = panel(shell,
        "ttttttttttt",
        "i..IIIII..+",
        "i.+-----=.+",
        "i.+.....-.+",
        "i.+.....-.+",
        "i.+...#=-.+",
        "i.+...#I-.+",
        "i.+.....-.+",
        "i.+=====#.+",
        "i..iiiii..+",
        "+iiiiiiiii=",
        "-=+====+=-#",
        "#--------##")
    seat = panel(dark,
        "############",
        "#-========-#",
        "#-+......=-#",
        "#-========-#",
        "##--------##",
        "#=+======+=#",
        "#=a......a=#",
        "#=o......o=#",
        "#=o......o=#",
        "#=o......o=#",
        "#=-......-=#",
        "#==========#",
        "############")
    cargo = panel(spruce,
        "============",
        "I.#i....#i.+",
        "i.-=....-=.+",
        "i.-=....-=.+",
        "i.-=....-=.+",
        "i.-=....-=.+",
        "i.-=....-=.+",
        "i.-=....-=.+",
        "i.-=....-=.+",
        "i.-=....-=.+",
        "i.-=....-=.+",
        "i.-=....-=.+",
        "i.#i....#i.+",
        "============")
    label = panel(spruce,
        "============",
        "I.#i....#i.+",
        "i.-=....-=.+",
        "i.-=....-=.+",
        "i.-=IIII-=.+",
        "i.-=I--I-=.+",
        "i.-=IIII-=.+",
        "i.-=I+II-=.+",
        "i.-=....-=.+",
        "i.-=....-=.+",
        "i.I+....I+.+",
        "i.##....##.+",
        "aaAAAIIAAAaa",
        "oooaa==aaooo")
    # The upper and lower vents mirror each other, with safety stripes at both rims.
    grille = panel(steel,
        "++++++++++++++++",
        "----------------",
        "=i............i-",
        "=..----------..-",
        "=..++++++++++..-",
        "=..##########..-",
        "=..==========..-",
        "=..##########..-",
        "=..==========..-",
        "=..##########..-",
        "=..==========..-",
        "=i............i-",
        "----------------",
        "aaa###aaa###aaa#",
        "aa###aaa###aaa##",
        "################")
    rail = panel(dark,
        "######",
        "++++++",
        "aa###a",
        "a###aa",
        "------",
        "=++++-",
        "+=ii=-",
        "+=--=-",
        "+=..=-",
        "+=..=-",
        "+=..=-",
        "+=..=-",
        "+=ii=-",
        "+=--=-",
        "======",
        "######")

    return {
        "collar": casing(iron, iron),
        "crew_pod": casing(shell, steel),
        "crew_pod_window": window,
        "crew_pod_hatch": hatch,
        "crew_pod_seat": seat,
        "supply_pod_cargo": cargo,
        "supply_pod_label": label,
        # Landed walls are one pixel shorter. The awning uses UV rows 1..13,
        # with its free edge at the north end and the hinge at the south end.
        "supply_pod_side": lambda x, y: label(x, y + 1 if y >= 10 else y),
        "supply_pod_awning": lambda x, y: label(x, max(0, 14 - y)),
        "supply_pod": casing(iron, spruce),
        "supply_pod_inner": casing(steel, dark, rivets=False),
        "supply_crate": crate,
        "leaf": tread,
        "launcher_grille": grille,
        "launcher_rail": rail,
        "launcher_rim": hazard,
        "launcher_base": lambda x, y: shade(iron(x, y), 0.6),
    }


def liberate_style():
    grey, black = (1, 0), (2, 0)
    olive = (6, 1)
    # Hand-picked accents in Liberate's own swatch colours (no key blue).
    amber, ink = hexrgb("ccad3b"), hexrgb("2c3233")
    plate = lambda swatch: liberate(*swatch, 0)
    fill = lambda swatch: liberate(*swatch, 1)

    def hazard(x, y):
        if y % 4 in (0, 3):
            return fill(black)(x, y)
        return amber if (x + y) // 3 % 2 == 0 else ink

    return {
        "collar": plate(grey),
        "emplacement_pod": plate(olive),
        "emplacement_pod_band": hazard,
    }


class Style:
    def __init__(self, name, roles):
        self.name = name
        self.roles = roles
        self.textures = {}  # stem -> pixel(x, y)
        self.models = {}    # model name -> (particle, parts)

    @property
    def liberate(self):
        return self.name == "liberate"

    def ref(self, stem):
        if self.liberate:
            return f"folkways_vanilla:droppod_liberate/{stem}_liberate"
        return f"folkways_vanilla:block/{stem}"

    def texture_dir(self):
        return PACK_ASSETS / "textures/droppod_liberate" if self.liberate else ASSETS / "textures/block"

    def model_dir(self):
        return (PACK_ASSETS if self.liberate else ASSETS) / "models/block"

    def plain(self, role):
        stem = role if role.startswith(("crew_pod_", "supply_pod_")) else f"drop_pod_{role}"
        self.textures[stem] = self.roles[role]
        return self.ref(stem)


# ---------------------------------------------------------------- geometry

def box(start, end, texture, overrides=None):
    dx, dy, dz = (b - a for a, b in zip(start, end))
    dimensions = ((dx, dy), (dx, dy), (dz, dy), (dz, dy), (dx, dz), (dx, dz))
    faces = {}
    for side, (width, height) in zip(SIDES, dimensions):
        ref = (overrides or {}).get(side, texture)
        # Large panels span one full sprite.
        faces[side] = {"uv": [0, 0, min(width, 16), min(height, 16)], "texture": ref}
    return {"from": start, "to": end, "faces": faces}


def frame_coordinate(position, size):
    # Keep the two outer edges instead of cropping the casing.
    if size == 1:
        return 0
    if position == 0 or position == size - 1:
        return 0 if position == 0 else 15
    return 1 + round((position - 1) * 13 / max(1, size - 3))


def framed_box(style, start, end, name, role):
    source = style.roles[role]
    part = box(start, end, None)
    for side, face in part["faces"].items():
        _, _, width, height = face["uv"]
        u = (16 - width) // 2
        v = (16 - height) // 2 if side in ("up", "down") else 0
        stem = f"{name}_{width}x{height}_{v}"

        def pixel(x, y, u=u, v=v, width=width, height=height):
            return source(frame_coordinate(max(0, min(width - 1, x - u)), width),
                          frame_coordinate(max(0, min(height - 1, y - v)), height))
        style.textures[stem] = pixel
        face.update(texture=style.ref(stem), uv=[u, v, u + width, v + height])
    return part


def paint_faces(style, part, sides, role):
    texture = style.plain(role)
    for side in sides:
        part["faces"][side]["texture"] = texture


def bevels(bottom, top, radius, cut, depth, texture, caps=None):
    """Four 45-degree plates spanning the clipped corners of a square in plan."""
    half = cut / sqrt(2)
    # Recess the exposed caps slightly where the plates overlap the flats,
    # but keep consecutive sections touching, especially at the deck seam.
    low = bottom + .01 if bottom in (-5, -3) else bottom
    high = top - .01 if top >= 31.98 else top
    for sx in (-1, 1):
        for sz in (-1, 1):
            # Rotate about the centre of the outer face. The ends tuck into
            # the adjacent flat walls.
            x = 8 + sx * (radius - cut / 2)
            z = 8 + sz * (radius - cut / 2)
            inner = z - sz * depth
            part = box((x - half, low, min(z, inner)),
                       (x + half, high, max(z, inner)), texture, caps)
            part["rotation"] = {"origin": [x, 8, z], "axis": "y", "angle": sx * sz * 45}
            for side in ("north", "south"):
                part["faces"][side]["uv"] = [5, 0, 11, min(16, top - bottom)]
            yield part


def octagonal_plate(part):
    """A solid pod section. Preserve the panel artwork on the four flats."""
    _, y, _ = part["from"]
    _, top, _ = part["to"]
    faces = part["faces"]
    yield {**part, "from": (0, y, -2), "to": (16, top, 18)}
    for x in (-2, 16):
        yield {**part, "from": (x, y, 0), "to": (x + 2, top, 16)}
    # Centre the seals on the flats, running the metal straps around the bevels.
    for part in bevels(y, top, 10, 2, sqrt(2), faces["north"]["texture"]):
        if faces["north"]["texture"].endswith("supply_pod_label"):
            for side in ("north", "south"):
                part["faces"][side]["uv"] = [3, 0, 6, min(16, top - y)]
        yield part


def open_shell(style, name):
    """Three walls with bevelled corners, leaving the north face open for entry."""
    parts = []
    for bottom, top in ((1, 14), (14, 27)):
        left = framed_box(style, (2, bottom, 2), (3, top, 13), name, name)
        right = framed_box(style, (13, bottom, 2), (14, top, 13), name, name)
        back = framed_box(style, (2, bottom, 13), (14, top, 14), name, name)
        if name == "crew_pod":
            detail = "crew_pod_hatch" if bottom == 1 else "crew_pod_window"
            if bottom == 14:
                paint_faces(style, back, ("north",), "crew_pod_seat")
                paint_faces(style, left, ("east",), detail)
                paint_faces(style, right, ("west",), detail)
        else:
            detail = "supply_pod_cargo" if bottom == 1 else "supply_pod_side"
            paint_faces(style, back, ("south",), detail)
        paint_faces(style, left, ("west",), detail)
        paint_faces(style, right, ("east",), detail)
        # Lay out the existing artwork on the full-size cabin panels.
        bottom, top = (-2, 14) if bottom == 1 else (14, 31)
        left.update({"from": (-2, bottom, 0), "to": (-1, top, 16)})
        right.update({"from": (17, bottom, 0), "to": (18, top, 16)})
        back.update({"from": (0, bottom, 17), "to": (16, top, 18)})
        parts.extend([left, right, back])
        parts.extend(bevels(bottom, top, 10, 2, 1, style.plain("launcher_base")))
    return parts


def supply_pod_landed(style, collar):
    """The supply pod after landing: the front door split open, crates stacked inside."""
    name, inner = "supply_pod", "supply_pod_inner"
    parts = [*octagonal_plate(collar(-3)), *open_shell(style, name), *octagonal_plate(collar(31))]
    # A shelf halfway up, then crates on the floor and on the shelf.
    shelf = framed_box(style, (3, 13, 3), (13, 14, 13), "supply_pod_shelf", inner)
    shelf.update({"from": (-1, 13, -1), "to": (17, 14, 17)})
    parts.append(shelf)
    for start, end in (((4, 1, 5), (11, 8, 12)), ((11, 1, 7), (13, 5, 12)), ((5, 8, 7), (10, 12, 12)),
                       ((4, 14, 6), (10, 20, 12)), ((10, 14, 8), (13, 18, 12)), ((5, 20, 8), (9, 23, 12))):
        size = "x".join(str(b - a) for a, b in zip(start, end))
        crate = framed_box(style, start, end, f"supply_crate_{size}", "supply_crate")
        for corner in ("from", "to"):
            x, y, z = crate[corner]
            y = 13 + (y - 13) * 15 / 12 if y < 14 else 14 + (y - 14) * 17 / 13
            crate[corner] = (8 + (x - 8) * 1.8, y, 8 + (z - 8) * 1.8)
        parts.append(crate)
    # The front door, split across: the lower leaf lies flat as a ramp, the upper leaf props up as an awning.
    for door in (framed_box(style, (2, 0, -11), (14, 1, 2), "supply_pod_door", name),
                 framed_box(style, (2, 28, -11), (14, 29, 2), "supply_pod_door", name)):
        open_side = "up" if door["from"][1] == 0 else "down"
        door["faces"][open_side] = framed_box(style, door["from"], door["to"], "supply_pod_door_inner",
                                              "leaf")["faces"][open_side]
        if open_side == "down":
            paint_faces(style, door, ("up",), "supply_pod_awning")
        else:
            paint_faces(style, door, ("down",), "supply_pod_cargo")
        y = 30 if open_side == "down" else -3
        door.update({"from": (0, y, -16), "to": (16, y + 1, -2)})
        parts.append(door)
    return parts


def build_models(style, particles, pods, launcher):
    def collar(y):
        return framed_box(style, (2, y, 2), (14, y + 1, 14), "drop_pod_collar", "collar")

    for name in pods:
        if name == "crew_pod":
            # The floor rises independently and the roof slides apart in two leaves.
            parts = []
            for suffix, pieces in (("lift", list(octagonal_plate(collar(-3)))), ("walls", open_shell(style, name)),
                                   ("roof", list(octagonal_plate(collar(31))))):
                style.models[f"{name}_{suffix}"] = (particles(name, pieces), pieces)
                parts.extend(pieces)
            style.models[name] = (particles(name, parts), parts)
            continue

        parts = [collar(-3)]
        if f"{name}_band" in style.roles:
            parts.extend([
                framed_box(style, (2, -2, 2), (14, 14, 14), name, name),
                box((2, 14, 2), (14, 17, 14), style.plain(f"{name}_band")),
                framed_box(style, (2, 17, 2), (14, 31, 14), name, name),
            ])
        else:
            for bottom, top in ((1, 15), (15, 29)):
                part = framed_box(style, (2, bottom, 2), (14, top, 14), name, name)
                paint_faces(style, part, ("north", "south", "west", "east"),
                            "supply_pod_label" if bottom == 15 else "supply_pod_cargo")
                low, high = (-2, 14) if bottom == 1 else (14, 31)
                part.update({"from": (2, low, 2), "to": (14, high, 14)})
                parts.append(part)
        parts.append(collar(31))
        parts = [piece for block in parts for piece in octagonal_plate(block)]
        style.models[name] = (particles(name, parts), parts)
        if name == "supply_pod":
            landed = supply_pod_landed(style, collar)
            style.models["supply_pod_landed"] = (particles(name, landed), landed)

    if not launcher:
        return
    walls = []
    rim, base = style.plain("launcher_rim"), style.plain("launcher_base")
    caps = {"up": rim, "down": base}
    # The flats clear the pod by one pixel, the bevels by just over 0.8.
    # Keep the overhanging rims off the deck faces to avoid flicker.
    for bottom, top in ((-5, 0), (0, 16), (16, 31.98)):
        upper = bottom == 16
        ref = base if bottom < 0 else style.plain("launcher_grille")
        for x, z, end_x, end_z in ((-1, -5, 17, -3), (-1, 19, 17, 21),
                                   (-5, -1, -3, 17), (19, -1, 21, 17)):
            part = box((x, bottom, z), (end_x, top, end_z), ref, caps)
            for side in ("north", "south", "east", "west"):
                part["faces"][side]["uv"] = [0, 16, 16, 0] if upper else [0, 0, 16, 16]
            walls.append(part)
        rail = base if bottom < 0 else style.plain("launcher_rail")
        for part in bevels(bottom, top, 13, 4, 2, rail, caps):
            if bottom == 0:
                for side in ("north", "south"):
                    part["faces"][side]["uv"] = [5, 16, 11, 0]
            walls.append(part)

    metal = style.plain("leaf")
    leaf = box((-3, -5, -3), (8, -3, 19), metal)
    opposite = box((8, -5, -3), (19, -3, 19), metal)
    particle = particles("drop_pod_launcher", walls)
    style.models["drop_pod_launcher"] = (particle, walls)
    style.models["drop_pod_launcher_upper"] = (particle, [])
    style.models["drop_pod_launcher_leaf"] = (particle, [leaf])
    style.models["drop_pod_launcher_closed"] = (particle, walls + [leaf, opposite])


# ---------------------------------------------------------------- output

def write_png(path, width, height, pixel, alpha=False):
    def chunk(tag, data):
        return struct.pack(">I", len(data)) + tag + data + struct.pack(">I", zlib.crc32(tag + data))

    channels = 4 if alpha else 3
    data = b"".join(b"\0" + b"".join(bytes(pixel(x, y)[:channels]) for x in range(width))
                    for y in range(height))
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(b"\x89PNG\r\n\x1a\n" +
                     chunk(b"IHDR", struct.pack(">IIBBBBB", width, height, 8, 6 if alpha else 2, 0, 0, 0)) +
                     chunk(b"IDAT", zlib.compress(data, 9)) + chunk(b"IEND", b""))


def write_json(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=2) + "\n")


def model_json(particle, parts):
    refs = dict.fromkeys(face["texture"] for part in parts for face in part["faces"].values())
    aliases = {ref: ref.rsplit("/", 1)[-1].removesuffix("_liberate") for ref in refs}
    elements = [
        {**part,
         "faces": {side: {**face, "texture": "#" + aliases[face["texture"]]}
                   for side, face in part["faces"].items()}}
        for part in parts
    ]
    return {"parent": "minecraft:block/block",
            "textures": {"particle": particle, **{alias: ref for ref, alias in aliases.items()}},
            "elements": elements}


GENERATED = ("crew_pod_", "supply_pod_", "emplacement_pod_", "armory_pod_", "drop_pod_")


def write_style(style):
    textures = style.texture_dir()
    for old in textures.glob("*.png"):
        if old.name.startswith(GENERATED):
            old.unlink()
    for stem, pixel in style.textures.items():
        write_png(textures / f"{stem}.png", 16, 16, pixel)
    for name, (particle, parts) in style.models.items():
        write_json(style.model_dir() / f"{name}.json", model_json(particle, parts))


def write_item_models():
    for name in PODS:
        # Liberate pods resolve their block model from the pack.
        write_json(ASSETS / f"models/item/{name}.json", {
            "parent": f"folkways_vanilla:block/{name}",
            "display": {
                "gui": {"rotation": [30, 225, 0], "translation": [0, -4, 0], "scale": [0.43] * 3},
                "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 0, 0], "scale": [0.35] * 3},
                "thirdperson_lefthand": {"rotation": [75, 225, 0], "translation": [0, 0, 0], "scale": [0.35] * 3},
                "ground": {"translation": [0, 2, 0], "scale": [0.33] * 3},
                "fixed": {"translation": [0, -4, 0], "scale": [0.45] * 3},
            },
        })
    write_json(ASSETS / "models/item/drop_pod_launcher.json",
               {"parent": "folkways_vanilla:block/drop_pod_launcher_closed",
                "display": {"gui": {"rotation": [30, 225, 0], "translation": [0, -4, 0],
                                    "scale": [0.4] * 3},
                            "fixed": {"translation": [0, -4, 0], "scale": [0.45] * 3},
                            "ground": {"translation": [0, 2, 0], "scale": [0.33] * 3}}})


def write_liberate_pack(style):
    for generated in (PACK_ASSETS, PACK / "assets/minecraft"):
        if generated.exists():
            shutil.rmtree(generated)
    write_png(PACK_ASSETS / "textures/droppod_liberate/key.png", 256, 128,
              lambda x, y: (x, y, KEY_BLUE, 255), alpha=True)
    write_style(style)
    write_json(PACK / "assets/minecraft/atlases/blocks.json", {"sources": [{
        "type": "paletted_permutations",
        "textures": [f"folkways_vanilla:droppod_liberate/{stem}" for stem in style.textures],
        "palette_key": "folkways_vanilla:droppod_liberate/key",
        "permutations": {"liberate": LIBERATE_SHEET},
    }]})


# ---------------------------------------------------------------- previews

# Blender uses X right, Y back, Z up; model coordinates use Y up, -Z forward.
def world(point):
    x, y, z = point
    return Vector(((x - 8) / 16, (z - 8) / 16, y / 16))


def leaf_open(point):
    x, y, z = point
    px, py, _ = LEAF_PIVOT
    return px + y - py, py - (x - px), z


def opposite_yaw(point):
    x, y, z = point
    return 16 - x, y, 16 - z


class Previews:
    def __init__(self, extracted, sheet):
        self.extracted = extracted
        self.sheet = sheet  # Liberate's texture, read from the local jar for previews only
        self.decoded = Path(tempfile.mkdtemp())

    def texture_file(self, ref):
        namespace, path = ref.split(":")
        if namespace == "minecraft":
            return self.extracted / f"assets/minecraft/textures/{path}.png"
        if path.startswith("droppod_liberate/"):
            stem = path.removeprefix("droppod_liberate/").removesuffix("_liberate")
            out = self.decoded / f"{stem}.png"
            if not out.exists():
                self.decode(PACK_ASSETS / f"textures/droppod_liberate/{stem}.png", out)
            return out
        return ASSETS / f"textures/{path}.png"

    def decode(self, source, out):
        image = bpy.data.images.load(str(source))
        px = list(image.pixels)
        sw, sh, sheet = self.sheet

        def pixel(x, y):
            i = 4 * ((15 - y) * 16 + x)
            r, g, b = (clamp(255 * c) for c in px[i:i + 3])
            if b != KEY_BLUE or sheet is None:
                return r, g, b
            j = 4 * ((sh - 1 - g) * sw + r)
            return tuple(clamp(255 * c) for c in sheet[j:j + 3])
        write_png(out, 16, 16, pixel)

    def material(self, ref, light):
        name = f"{ref}:{light}"
        if name in bpy.data.materials:
            return bpy.data.materials[name]
        material = bpy.data.materials.new(name)
        material.use_nodes = True
        nodes = material.node_tree.nodes
        nodes.clear()
        texture = nodes.new("ShaderNodeTexImage")
        texture.image = bpy.data.images.load(str(self.texture_file(ref)), check_existing=True)
        texture.image.pack()
        texture.interpolation = "Closest"
        emission = nodes.new("ShaderNodeEmission")
        # Minecraft multiplies the displayed (sRGB) texture color by the face shade.
        emission.inputs["Strength"].default_value = light ** 2.2
        links = material.node_tree.links
        links.new(texture.outputs["Color"], emission.inputs["Color"])
        output = nodes.new("ShaderNodeOutputMaterial")
        links.new(emission.outputs[0], output.inputs[0])
        return material

    def instantiate(self, scene, name, part, offset=(0, 0, 0), transform=lambda p: p):
        x, y, z = part["from"]
        X, Y, Z = part["to"]
        quads = [
            [(x, y, z), (X, y, z), (X, Y, z), (x, Y, z)],
            [(X, y, Z), (x, y, Z), (x, Y, Z), (X, Y, Z)],
            [(x, y, Z), (x, y, z), (x, Y, z), (x, Y, Z)],
            [(X, y, z), (X, y, Z), (X, Y, Z), (X, Y, z)],
            [(x, Y, z), (X, Y, z), (X, Y, Z), (x, Y, Z)],
            [(x, y, Z), (X, y, Z), (X, y, z), (x, y, z)],
        ]
        if "rotation" in part:
            rotation = part["rotation"]
            origin = Vector(rotation["origin"])
            spin = Matrix.Rotation(radians(rotation["angle"]), 3, "Y")
            quads = [[origin + spin @ (Vector(point) - origin) for point in quad] for quad in quads]
        vertices = [world(transform(point)) + Vector(offset) for quad in quads for point in quad]
        mesh = bpy.data.meshes.new(name)
        mesh.from_pydata(vertices, [], [tuple(range(i, i + 4)) for i in range(0, 24, 4)])
        mesh.update()
        uv = mesh.uv_layers.new()
        for polygon, side in zip(mesh.polygons, SIDES):
            face = part["faces"][side]
            u, v, U, V = face["uv"]
            coords = [(u / 16, 1 - V / 16), (U / 16, 1 - V / 16),
                      (U / 16, 1 - v / 16), (u / 16, 1 - v / 16)]
            for index, coord in zip(polygon.loop_indices, coords):
                uv.data[index].uv = coord
            nx, ny, nz = polygon.normal
            light = 1.0 if nz > 0.5 else 0.5 if nz < -0.5 else 0.8 if abs(ny) > 0.5 else 0.6
            mesh.materials.append(self.material(face["texture"], light))
            polygon.material_index = len(mesh.materials) - 1
        obj = bpy.data.objects.new(name, mesh)
        scene.collection.objects.link(obj)

    def add_model(self, scene, style, name, offset=(0, 0, 0), transform=lambda p: p):
        for part in style.models[name][1]:
            self.instantiate(scene, name, part, offset, transform)

    def add_gate(self, scene, style, opened, offset=(0, 0, 0)):
        self.add_model(scene, style, "drop_pod_launcher", offset)
        self.add_model(scene, style, "drop_pod_launcher_leaf", offset,
                       transform=leaf_open if opened else lambda p: p)
        self.add_model(scene, style, "drop_pod_launcher_leaf", offset,
                       transform=(lambda p: opposite_yaw(leaf_open(p))) if opened else opposite_yaw)


def scene_for(name, target, direction, scale, resolution):
    scene = bpy.data.scenes.new(name)
    scene.render.engine = "BLENDER_EEVEE"
    scene.world = bpy.data.worlds.new(name)
    scene.world.use_nodes = True
    scene.world.node_tree.nodes["Background"].inputs[0].default_value = (0.055, 0.064, 0.075, 1)
    scene.view_settings.view_transform = "Standard"
    scene.render.resolution_x, scene.render.resolution_y = resolution
    scene.render.resolution_percentage = 100
    scene.render.image_settings.file_format = "PNG"
    camera = bpy.data.objects.new("Orthographic", bpy.data.cameras.new("Orthographic"))
    scene.collection.objects.link(camera)
    camera.location = Vector(target) + Vector(direction).normalized() * 12
    camera.rotation_euler = (-Vector(direction)).to_track_quat("-Z", "Y").to_euler()
    camera.data.type = "ORTHO"
    camera.data.ortho_scale = scale
    scene.camera = camera
    return scene


def build_previews(previews, base, compat):
    bpy.ops.wm.read_factory_settings(use_empty=True)
    owner = {**{name: base for name in BASE_PODS}, **{name: compat for name in LIBERATE_PODS}}

    pods = scene_for("pods", (0.8, 0, 0.95), (3, -9, 3), 8.1, (1500, 750))
    for i, name in enumerate(PODS):
        previews.add_model(pods, owner[name], name, ((i - 1.5) * 1.65, 0, 0))
    previews.add_model(pods, base, "supply_pod_landed", (3.3, 0, 0))

    landed = scene_for("supply_pod_landed", (0, -0.3, 0.9), (3, -7, 3), 3.9, (1000, 1000))
    previews.add_model(landed, base, "supply_pod_landed")

    loaded = scene_for("launchers", (2, 0, 1.4), (4, -6, 5), 8.5, (1500, 1000))
    for i, name in enumerate(PODS):
        previews.add_gate(loaded, base, False, (2 * i, 0, 0))
        # Half lowered into the tube, so the pod and the gate both show.
        previews.add_model(loaded, owner[name], name, (2 * i, 0, 1))

    gate = scene_for("launcher_open", (0, 0, 1), (4, -6, 7), 4.2, (900, 1000))
    previews.add_gate(gate, base, True)

    bottom = scene_for("launcher_bottom", (0, 0, 0.55), (4, -7, -4), 4.2, (900, 1000))
    previews.add_gate(bottom, base, True)
    previews.add_model(bottom, base, "crew_pod", (0, 0, -15 / 16))
    scenes = [pods, landed, loaded, gate, bottom]

    bpy.context.window.scene = scenes[0]
    bpy.context.preferences.filepaths.save_version = 0
    bpy.ops.wm.save_as_mainfile(filepath=str(HERE / "drop_pods.blend"))
    for scene in scenes:
        scene.render.filepath = str(PREVIEWS / (scene.name + ".png"))
        bpy.ops.render.render(write_still=True, scene=scene.name)


def liberate_sheet(directory):
    if not LIBERATE_JARS:
        print("Create: Liberate jar not found; Liberate previews show key colours")
        return 0, 0, None
    member = "assets/createliberate/textures/entity/stratagem_materials.png"
    with ZipFile(LIBERATE_JARS[-1]) as jar:
        jar.extract(member, directory)
    image = bpy.data.images.load(str(directory / member))
    return image.size[0], image.size[1], list(image.pixels)


VANILLA_PARTICLES = {"drop_pod_launcher": "minecraft:block/iron_block"}


def first_sprite(name, parts):
    # In the pack a particle must be one of its own sprites; take the model's first face.
    return parts[0]["faces"]["north"]["texture"]


if __name__ == "__main__":
    with tempfile.TemporaryDirectory() as directory, ZipFile(CLIENT_JAR) as client:
        extracted = Path(directory)
        client.extractall(extracted, [f"assets/minecraft/textures/block/{name}.png" for name in VANILLA_SOURCES])
        base = Style("vanilla", vanilla_style(Vanilla(extracted)))
        compat = Style("liberate", liberate_style())
        build_models(base, lambda name, parts: VANILLA_PARTICLES.get(name, "minecraft:block/anvil"),
                     BASE_PODS, launcher=True)
        build_models(compat, first_sprite, LIBERATE_PODS, launcher=False)
        for name in LIBERATE_PODS:
            (ASSETS / f"models/block/{name}.json").unlink(missing_ok=True)
        for retired in ("armory_pod", "bombard_shell"):
            (ASSETS / f"models/item/{retired}.json").unlink(missing_ok=True)
            (ASSETS / f"models/block/{retired}.json").unlink(missing_ok=True)
        write_style(base)
        write_item_models()
        write_liberate_pack(compat)
        build_previews(Previews(extracted, liberate_sheet(extracted)), base, compat)
