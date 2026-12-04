"""Build the Folkways octagonal drop pod, its atlas, and its previews."""
import math
import random
import struct
import zlib
from pathlib import Path

import bpy
from mathutils import Vector

HERE = Path(__file__).resolve().parent
ASSETS = HERE.parents[1] / "src/main/resources/assets/folkways_vanilla"
OBJ_DIR = ASSETS / "models/obj"
TEXTURE_DIR = ASSETS / "textures/entity"
PREVIEWS = Path("/tmp/claude-1000/s/615836267903/scratchpad")
HINGE = (0, 0.10, -0.445)

# Atlas coordinates are pixel boundaries, counted from the bottom left.
TILES = {
    "copper": (1, 1, 15, 31),
    "brass": (17, 1, 31, 15),
    "wood": (33, 1, 47, 31),
    "iron": (49, 1, 63, 15),
    "glass": (17, 17, 31, 31),
    "dark": (49, 17, 63, 31),
    "panel": (1, 33, 15, 63),
    "rim": (17, 33, 31, 47),
    "canvas": (33, 33, 47, 47),
    "stone": (49, 33, 63, 47),
    "band": (17, 49, 31, 63),
    "strap": (33, 49, 47, 63),
}
PALETTES = {
    "copper": ("874c38", "a55c42", "b66b4b", "db9463", "633e33"),
    "brass": ("a77c42", "c49a50", "e4bd72", "f2d28b", "69503a"),
    "wood": ("795136", "936742", "ab7950", "74503b", "4b392d"),
    "iron": ("514f4c", "64645b", "77776a", "9c9680", "343637"),
    "glass": ("234a4b", "35676a", "488687", "85b9a4", "1d393e"),
    "dark": ("35322e", "403a31", "51463b", "5a5041", "282727"),
    "panel": ("9a583c", "bc7850", "d58e5d", "e8aa74", "6e4534"),
    "rim": ("806137", "ad8545", "d8af63", "efcb84", "5a4833"),
    "canvas": ("afa27a", "c5ba90", "dcd0a4", "eee0b3", "80765b"),
    "stone": ("696e66", "777d71", "898e80", "969a8b", "50564e"),
    "band": ("775d39", "b08a4f", "d2ab6c", "efd08e", "493b2b"),
    "strap": ("48362a", "62452f", "805d40", "ac8050", "322921"),
}


VARIANTS = {
    "crew_pod": {},
    "bombard_shell": {
        "copper": ("303436", "41474a", "51585c", "737b7c", "232728"),
        "panel": ("383b3c", "42484a", "555a5c", "7a8384", "252829"),
        "band": ("762a26", "a83931", "c44f40", "e37957", "552623"),
    },
    "emplacement_pod": {
        "copper": ("565d63", "707b80", "899599", "aebbbc", "383f44"),
        "panel": ("4e565c", "697479", "899498", "b5bdbb", "3a4247"),
        "glass": ("555c60", "697477", "899599", "aebbbc", "383f44"),
        "band": ("28292a", "dfb64b", "eac95f", "ffdf74", "292a2b"),
    },
    "armory_pod": {
        "copper": ("454a35", "626c43", "7f8957", "a2a977", "34392d"),
        "panel": ("4a5037", "66754a", "83935c", "a9b27e", "383e2c"),
        "glass": ("795136", "936742", "ab7950", "c79969", "4b392d"),
        "band": ("4b3727", "725035", "956b46", "bd8b55", "352a21"),
    },
}
HATCH_VARIANTS = ("crew_pod", "emplacement_pod", "armory_pod")


def write_atlas(path, variant=None):
    rng = random.Random(37)
    pixels = [[(52, 45, 38)] * 64 for _ in range(64)]
    for name, (x0, y0, x1, y1) in TILES.items():
        colors = [tuple(bytes.fromhex(color)) for color in VARIANTS.get(variant, {}).get(name, PALETTES[name])]
        for y in range(y0 - 1, y1 + 1):
            for x in range(x0 - 1, x1 + 1):
                u = max(0, min(x - x0, x1 - x0 - 1))
                v = max(0, min(y - y0, y1 - y0 - 1))
                w, h = x1 - x0, y1 - y0
                shade = rng.choices([0, 1, 2], [2, 7, 2])[0]
                if name in ("copper", "panel", "brass", "rim", "iron"):
                    if u == 0 or v == 0:
                        shade = 4
                    elif u == w - 1 or v == h - 1:
                        shade = 2
                    elif u in (2, w - 3) and v % 8 == 3:
                        shade = 3
                    elif u in (2, w - 3) and v % 8 == 2:
                        shade = 4
                elif name == "band":
                    if variant == "emplacement_pod":
                        shade = 1 if ((u + v) // 4) % 2 else 0
                    elif v in (0, h - 1):
                        shade = 4
                    elif u in (2, w - 3) and v % 5 == 1:
                        shade = 3
                elif name == "strap":
                    shade = 4 if u in (0, w - 1) else (3 if v % 7 == 1 else 1)
                elif name == "wood":
                    if u % 5 == 0:
                        shade = 4
                    elif u % 5 == 1:
                        shade = 2
                    elif (u + 2 * v) % 13 == 0:
                        shade = 0
                elif name == "glass" and variant in (None, "crew_pod"):
                    shade = 1 if u + v > 13 else 0
                    if 4 <= u + v - 10 <= 5 or 2 <= u + v - 10 <= 2:
                        shade = 2
                    if u in (3, 4) and v in (10, 11):
                        shade = 3
                elif name == "canvas" and (u % 7 == 0 or v in (0, h - 1)):
                    shade = 4
                pixels[y][x] = colors[shade]
    raw = b"".join(b"\0" + bytes(c for p in row for c in p) for row in reversed(pixels))

    def chunk(kind, data):
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))

    path.write_bytes(
        b"\x89PNG\r\n\x1a\n"
        + chunk(b"IHDR", struct.pack(">IIBBBBB", 64, 64, 8, 2, 0, 0, 0))
        + chunk(b"IDAT", zlib.compress(raw))
        + chunk(b"IEND", b"")
    )


def to_blender(point):
    x, y, z = point
    return (x, -z, y)


def to_game(point):
    x, y, z = point
    return (x, z, -y)


class Model:
    def __init__(self, name, origin=(0, 0, 0)):
        self.name = name
        self.origin = Vector(origin)
        self.vertices = []
        self.faces = []
        self.uvs = []

    def face(self, points, tile, uv=None):
        start = len(self.vertices)
        self.vertices.extend(to_blender(Vector(p) - self.origin) for p in points)
        self.faces.append(tuple(range(start, start + len(points))))
        x0, y0, x1, y1 = TILES[tile]
        if uv is None:
            uv = [(x0, y0), (x0, y1), (x1, y1), (x1, y0)]
        self.uvs.append([(u / 64, v / 64) for u, v in uv])

    def box(self, lo, hi, tile):
        x, y, z = lo
        X, Y, Z = hi
        a, b, c, d = (x, y, z), (X, y, z), (X, y, Z), (x, y, Z)
        A, B, C, D = (x, Y, z), (X, Y, z), (X, Y, Z), (x, Y, Z)
        for points in [(a, A, B, b), (b, B, C, c), (c, C, D, d),
                       (d, D, A, a), (d, a, b, c), (A, D, C, B)]:
            self.face(points, tile)

    def create(self, material):
        mesh = bpy.data.meshes.new(self.name)
        mesh.from_pydata(self.vertices, [], self.faces)
        mesh.update()
        layer = mesh.uv_layers.new(name="Atlas")
        for polygon, coords in zip(mesh.polygons, self.uvs):
            for index, uv in zip(polygon.loop_indices, coords):
                layer.data[index].uv = uv
        obj = bpy.data.objects.new(self.name, mesh)
        bpy.context.collection.objects.link(obj)
        obj.data.materials.append(material)
        obj.location = to_blender(self.origin)
        return obj


def ring(y, width, depth, front_width):
    """Chamfered octagon, starting at the left-hand door jamb."""
    return [
        (-front_width, y, -depth), (front_width, y, -depth),
        (width, y, -front_width), (width, y, front_width),
        (front_width, y, depth), (-front_width, y, depth),
        (-width, y, front_width), (-width, y, -front_width),
    ]


def join(model, lower, upper, tile, skip=(), inward=False):
    for i in range(8):
        if i in skip:
            continue
        j = (i + 1) % 8
        points = [lower[i], upper[i], upper[j], lower[j]]
        model.face(points[::-1] if inward else points, tile)


def cap(model, points, tile, top):
    # A triangle fan keeps the octagonal silhouette low-poly.
    centre = tuple(sum(p[k] for p in points) / 8 for k in range(3))
    x0, y0, x1, y1 = TILES[tile]
    uv_c = ((x0 + x1) // 2, (y0 + y1) // 2)
    uv_ring = [(x0 + 3, y0), (x1 - 3, y0), (x1, y0 + 3), (x1, y1 - 3),
               (x1 - 3, y1), (x0 + 3, y1), (x0, y1 - 3), (x0, y0 + 3)]
    for i in range(8):
        j = (i + 1) % 8
        vertices = [centre, points[i], points[j]]
        uv = [uv_c, uv_ring[i], uv_ring[j]]
        model.face(vertices[::-1] if top else vertices, tile, uv[::-1] if top else uv)


def translated_ring(y, radius, x=0, z=0):
    return [(px + x, py, pz + z)
            for px, py, pz in ring(y, radius, radius, radius * .414)]


def nozzle(model, x, z, radius, bottom, top, recessed=False):
    outer = translated_ring(bottom, radius, x, z)
    upper = translated_ring(top, radius * .76, x, z)
    mouth = translated_ring(bottom, radius * .65, x, z)
    join(model, outer, upper, "iron")
    join(model, mouth, outer, "rim", inward=True)
    if recessed:
        recess = translated_ring(bottom + .045, radius * .48, x, z)
        join(model, mouth, recess, "dark", inward=True)
        cap(model, recess, "dark", False)
    else:
        cap(model, mouth, "dark", False)


def body_model(variant):
    model = Model(f"{variant}_body")
    has_hatch = variant in HATCH_VARIANTS
    sharp = variant == "bombard_shell"
    levels = [
        ring(.10, .43, .43, .30),
        ring(.16, .49, .49, .34),
        ring(.24, .49, .49, .34),
        ring(.36, .455, .47, .34),
        ring(1.36, .455, .47, .34),
        ring(1.47, .48, .48, .34),
        ring(1.51, .46, .47, .34),
        ring(1.58, .43, .43, .31),
        ring(1.80, .22 if sharp else .29, .22 if sharp else .29, .15 if sharp else .20),
        ring(1.96, .055 if sharp else .13, .055 if sharp else .13, .04 if sharp else .09),
        ring(2.00, .018 if sharp else .075, .018 if sharp else .075, .012 if sharp else .05),
    ]
    for i, tile in enumerate(("iron", "rim", "brass", "copper", "band",
                              "band", "rim", "copper", "copper", "panel")):
        join(model, levels[i], levels[i + 1], tile,
             skip=(0,) if has_hatch and i < 6 else ())
    cap(model, levels[0], "iron", False)
    cap(model, levels[-1], "panel", True)
    if has_hatch:
        inner = [ring(.17, .39, .40, .32), ring(.36, .41, .43, .32),
                 ring(1.51, .41, .43, .32)]
        for a, b in zip(inner, inner[1:]):
            join(model, a, b, "wood", skip=(0,), inward=True)
        cap(model, inner[0], "dark", True)
        cap(model, inner[-1], "dark", False)
        for sign in (-1, 1):
            lo, hi = sorted((sign * .34, sign * .38))
            model.box((lo, .10, -.472), (hi, 1.51, -.415), "brass")
        model.box((-.20, .44, .36), (.20, .98, .405), "dark")
        model.box((-.20, .40, .28), (.20, .46, .405), "wood")

    # Side hardware remains within the square clearance of the tube.
    for sign in (-1, 1):
        lo, hi = sorted((sign * .452, sign * .495))
        if variant == "emplacement_pod":
            for z in (-.22, .22):
                model.box((lo, .35, z - .055), (hi, 1.31, z + .055), "iron")
                model.box((lo, .39, z - .085), (hi, .49, z + .085), "brass")
                model.box((lo, 1.20, z - .085), (hi, 1.30, z + .085), "rim")
            model.box((lo, .61, -.26), (hi, .70, .26), "band")
        elif variant == "armory_pod":
            for z in (-.22, 0, .22):
                model.box((lo, .37, z - .096), (hi, 1.33, z + .096), "wood")
            for y in (.48, 1.12):
                strap_lo, strap_hi = sorted((sign * .452, sign * .5))
                model.box((strap_lo, y, -.32), (strap_hi, y + .09, .32), "strap")
        else:
            for z in (-.23, .23):
                model.box((lo, .43, z - .027), (hi, 1.29, z + .027), "iron")
    nozzle(model, 0, 0, .19, 0, .13, recessed=True)
    for x, z in ((.29, 0), (-.29, 0), (0, .29), (0, -.29)):
        nozzle(model, x, z, .105, .012, .15)
    return model


def window_circle(y, z, radius):
    return [(math.sin(i * math.pi / 4) * radius,
             y + math.cos(i * math.pi / 4) * radius, z) for i in range(8)]


def hatch_model(variant):
    model = Model(f"{variant}_hatch", HINGE)
    # A single articulated leaf, with its bottom edge on the hinge axis.
    model.box((-.333, .10, -.468), (.333, 1.51, -.426), "panel")
    model.box((-.285, .16, -.426), (.285, 1.45, -.404), "wood")
    for x in (-.309, .309):
        model.box((x - .020, .12, -.489), (x + .020, 1.48, -.465), "brass")
    for y in (.135, 1.455):
        model.box((-.30, y, -.489), (.30, y + .045, -.465), "rim")
    # Brass porthole: a single octagonal bezel with inset glass.
    outer = window_circle(1.15, -.478, .235)
    bevel = window_circle(1.15, -.499, .212)
    inner = window_circle(1.15, -.499, .166)
    glass = window_circle(1.15, -.493, .166)
    for a, b, tile in ((outer, bevel, "rim"), (bevel, inner, "brass"), (inner, glass, "iron")):
        for i in range(8):
            j = (i + 1) % 8
            model.face([a[j], b[j], b[i], a[i]], tile)
    x0, y0, x1, y1 = TILES["glass"]
    centre = (0, 1.15, -.493)
    uv_c = ((x0 + x1) // 2, (y0 + y1) // 2)
    uv = [(round(uv_c[0] + 6 * math.sin(i * math.pi / 4)),
           round(uv_c[1] + 6 * math.cos(i * math.pi / 4))) for i in range(8)]
    for i in range(8):
        j = (i + 1) % 8
        model.face([centre, glass[i], glass[j]], "glass", [uv_c, uv[i], uv[j]])
    # Split hinge knuckles and a recessed pull.
    for x in (-.24, .24):
        model.box((x - .07, .075, -.49), (x + .07, .145, -.405), "iron")
    model.box((-.13, .78, -.493), (.13, .83, -.466), "brass")
    return model


def export_obj(obj, texture_name="drop_pod"):
    """Write mesh-local block coordinates, including per-face UVs and normals."""
    mesh = obj.data
    name = obj.name
    lines = [f"mtllib {name}.mtl", f"o {name}"]
    for v in mesh.vertices:
        lines.append("v %.6f %.6f %.6f" % to_game(v.co))
    for loop in mesh.uv_layers.active.data:
        lines.append("vt %.6f %.6f" % tuple(loop.uv))
    for polygon in mesh.polygons:
        lines.append("vn %.6f %.6f %.6f" % to_game(polygon.normal))
    lines.append(f"usemtl {texture_name}")
    for polygon in mesh.polygons:
        indices = [f"{mesh.loops[i].vertex_index + 1}/{i + 1}/{polygon.index + 1}"
                   for i in polygon.loop_indices]
        lines.append("f " + " ".join(indices))
    (OBJ_DIR / f"{name}.obj").write_text("\n".join(lines) + "\n")
    (OBJ_DIR / f"{name}.mtl").write_text(
        f"newmtl {texture_name}\nKa 1 1 1\nKd 1 1 1\nKs 0 0 0\nd 1\n"
        f"map_Kd folkways_vanilla:entity/{texture_name}\n"
    )


def make_material(path):
    material = bpy.data.materials.new("Drop pod pixel atlas")
    material.use_nodes = True
    nodes = material.node_tree.nodes
    texture = nodes.new("ShaderNodeTexImage")
    texture.image = bpy.data.images.load(str(path))
    texture.image.pack()
    texture.interpolation = "Closest"
    material.node_tree.links.new(texture.outputs["Color"], nodes.get("Principled BSDF").inputs["Base Color"])
    nodes.active = texture
    return material


def aim(camera, position, target):
    camera.location = to_blender(position)
    direction = Vector(to_blender(target)) - camera.location
    camera.rotation_euler = direction.to_track_quat("-Z", "Y").to_euler()


def preview_camera():
    scene = bpy.context.scene
    scene.render.engine = "BLENDER_WORKBENCH"
    scene.display.shading.light = "STUDIO"
    scene.display.shading.studiolight_rotate_z = .35
    scene.display.shading.color_type = "TEXTURE"
    scene.display.shading.show_shadows = True
    scene.display.shading.show_cavity = True
    scene.display.shading.cavity_type = "BOTH"
    scene.display.shading.background_type = "WORLD"
    scene.world = bpy.data.worlds.new("Preview world")
    scene.world.color = (.16, .18, .20)
    scene.render.resolution_x = 1000
    scene.render.resolution_y = 850
    scene.render.resolution_percentage = 100
    scene.render.image_settings.file_format = "PNG"
    camera_data = bpy.data.cameras.new("Preview camera")
    camera = bpy.data.objects.new("Preview camera", camera_data)
    scene.collection.objects.link(camera)
    scene.camera = camera
    camera_data.type = "ORTHO"
    camera_data.ortho_scale = 4.6
    return camera


def main():
    bpy.ops.wm.read_factory_settings(use_empty=True)
    OBJ_DIR.mkdir(parents=True, exist_ok=True)
    TEXTURE_DIR.mkdir(parents=True, exist_ok=True)
    PREVIEWS.mkdir(parents=True, exist_ok=True)

    for index, variant in enumerate(VARIANTS):
        texture = TEXTURE_DIR / f"{variant}.png"
        write_atlas(texture, variant)
        material = make_material(texture)
        body = body_model(variant).create(material)
        export_obj(body, variant)
        body.location.x = (index - 1.5) * 1.43
        if variant in HATCH_VARIANTS:
            hatch = hatch_model(variant).create(material)
            export_obj(hatch, variant)
            hatch.location.x = body.location.x

    for name in ("drop_pod_body", "drop_pod_hatch"):
        for suffix in (".obj", ".mtl"):
            (OBJ_DIR / (name + suffix)).unlink(missing_ok=True)
    (TEXTURE_DIR / "drop_pod.png").unlink(missing_ok=True)
    bpy.context.preferences.filepaths.save_version = 0
    bpy.ops.wm.save_as_mainfile(filepath=str(HERE / "drop_pod.blend"))

    bpy.data.objects["crew_pod_hatch"].rotation_euler.x = math.radians(-90)
    camera = preview_camera()
    scene = bpy.context.scene
    scene.render.resolution_x = 1440
    scene.render.resolution_y = 790
    camera.data.ortho_scale = 6.35
    aim(camera, (3.0, 3.6, -9), (0, .90, -.20))
    scene.render.filepath = str(PREVIEWS / "v3_pods.png")
    bpy.ops.render.render(write_still=True)


if __name__ == "__main__":
    main()
