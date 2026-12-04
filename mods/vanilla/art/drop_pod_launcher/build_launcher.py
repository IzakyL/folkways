"""Build the Folkways bottom gate and its articulated game meshes."""
import math
import sys
import struct
import zlib
from pathlib import Path

import bpy
from mathutils import Quaternion

HERE = Path(__file__).resolve().parent
sys.dont_write_bytecode = True
sys.path.insert(0, str(HERE.parent / "drop_pod"))
from build_drop_pod import (OBJ_DIR, PREVIEWS, TEXTURE_DIR, PALETTES, TILES, Model, aim,
                            body_model, export_obj, hatch_model, make_material,
                            preview_camera, to_blender)

TEXTURE_NAME = "drop_pod_launcher"
TEXTURE = TEXTURE_DIR / f"{TEXTURE_NAME}.png"
LEAF = (-.48, .91, 0)
CLAMP = (.445, 1.00, -.445)
LEAF_OPEN = -90
CLAMP_OPEN = 90


# Launcher-only tiles use the same copper/brass shades as the crew pod.
GATE_TILES = {
    "plate": ((1, 1, 15, 31), "copper", (4, 1, 3)),
    "guide": ((17, 1, 31, 15), "brass", (4, 1, 3)),
    "post": ((33, 1, 47, 31), "copper", (4, 0, 2)),
    "edge": ((49, 1, 63, 15), "rim", (4, 1, 3)),
    "dial": ((17, 17, 31, 31), "brass", (4, 1, 3)),
    "pipe": ((49, 17, 63, 31), "copper", (4, 1, 3)),
    "leaf": ((1, 33, 15, 63), "panel", (4, 1, 3)),
    "flange": ((17, 33, 31, 47), "brass", (4, 0, 3)),
}
TILES.update({name: style[0] for name, style in GATE_TILES.items()})


def write_launcher_atlas():
    pixels = [[bytes.fromhex("633e33")] * 64 for _ in range(64)]
    for name, ((x0, y0, x1, y1), palette, shades) in GATE_TILES.items():
        w, h = x1 - x0, y1 - y0
        shadow, base, highlight = shades
        for y in range(y0 - 1, y1 + 1):
            for x in range(x0 - 1, x1 + 1):
                u = max(0, min(x - x0, w - 1))
                v = max(0, min(y - y0, h - 1))
                shade = base
                if u == 0 or v == 0:
                    shade = shadow
                elif u == w - 1 or v == h - 1:
                    shade = highlight
                elif name in ("plate", "leaf", "post"):
                    # Paired rivet pixels and edge highlights, without noise.
                    if u in (2, w - 3) and v in (3, h - 4):
                        shade = highlight
                    elif u in (2, w - 3) and v in (2, h - 5):
                        shade = shadow
                elif name == "pipe" and u in (2, 3):
                    shade = highlight
                color = PALETTES[palette][shade]
                if name == "dial":
                    dx, dy = u - 6.5, v - 6.5
                    radius = math.hypot(dx, dy)
                    color = "f2d28b"
                    if radius > 6:
                        color = "a77c42"
                    elif radius > 5.2 or (radius > 4 and (u in (3, 6, 7, 10) or v in (3, 10))):
                        color = "874c38"
                    elif abs(dx - dy * .55) < .65 and -.8 <= dy <= 3.6:
                        color = "633e33"
                    elif radius < 1.4:
                        color = "874c38"
                pixels[y][x] = bytes.fromhex(color)

    # Build PNG scanlines from bottom-left atlas coordinates.
    raw = b"".join(b"\0" + b"".join(row) for row in reversed(pixels))

    def chunk(kind, data):
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))

    TEXTURE.write_bytes(
        b"\x89PNG\r\n\x1a\n"
        + chunk(b"IHDR", struct.pack(">IIBBBBB", 64, 64, 8, 2, 0, 0, 0))
        + chunk(b"IDAT", zlib.compress(raw))
        + chunk(b"IEND", b"")
    )


def dial(model):
    cx, cy = .18, .43

    def circle(z, radius):
        return [(cx + radius * math.cos(i * math.tau / 12),
                 cy + radius * math.sin(i * math.tau / 12), z)
                for i in range(12)]

    back = circle(-.465, .119)
    bezel = circle(-.5, .119)
    inner = circle(-.5, .096)
    face = circle(-.496, .096)
    for a, b, tile in ((back, bezel, "post"), (bezel, inner, "guide"), (inner, face, "edge")):
        for i in range(12):
            j = (i + 1) % 12
            model.face([a[j], b[j], b[i], a[i]], tile)
    for i in range(12):
        j = (i + 1) % 12
        points = [(cx, cy, -.496), face[j], face[i]]
        uv = [(24 + (x - cx) * 7 / .096, 24 + (y - cy) * 7 / .096)
              for x, y, _ in points]
        model.face(points, "dial", uv)


def frame_model():
    model = Model("drop_pod_launcher_frame")
    # A 12 x 12 pixel guide aperture, with open sides below it.
    for sign in (-1, 1):
        lo, hi = sorted((sign * .375, sign * .5))
        model.box((lo, .91, -.5), (hi, 1, .5), "guide")
        model.box((-.375, .91, lo), (.375, 1, hi), "guide")
        for z in (-1, 1):
            x0, x1 = sorted((sign * .395, sign * .5))
            z0, z1 = sorted((z * .395, z * .5))
            model.box((x0, .10, z0), (x1, .76, z1), "post")
            model.box((x0, 0, z0), (x1, .10, z1), "edge")
            model.box((x0, .76, z0), (x1, .91, z1), "edge")
        lo, hi = sorted((sign * .46, sign * .49))
        model.box((-.395, .16, lo), (.395, .56, hi), "plate")
        model.box((-.395, .10, lo), (.395, .16, hi), "edge")
        model.box((-.395, .56, lo), (.395, .62, hi), "edge")
    # Offset L-shaped service pipe with brass flange collars.
    model.box((-.30, .23, -.5), (.30, .285, -.488), "pipe")
    model.box((-.30, .285, -.5), (-.245, .51, -.488), "pipe")
    for x in (-.22, .02, .28):
        model.box((x - .022, .215, -.5), (x + .022, .30, -.48), "flange")
    model.box((-.315, .45, -.5), (-.23, .49, -.48), "flange")
    dial(model)
    return model


def leaf_model():
    model = Model("drop_pod_launcher_leaf", LEAF)
    # Both leaves close together at x=0; open geometry stays outside
    # the guide aperture, even with the underside braces.
    model.box((-.48, .91, -.375), (0, .995, .375), "leaf")
    for z in (-.29, 0, .29):
        model.box((-.455, .865, z - .028), (-.025, .91, z + .028), "post")
    for z in (-.27, .27):
        model.box((-.495, .86, z - .054), (-.44, .99, z + .054), "guide")
    return model


def clamp_model():
    model = Model("drop_pod_launcher_clamp", CLAMP)
    # Corner jaws remain outside the centre when seated or rotated open.
    model.box((.414, 1, -.476), (.477, 1.085, -.413), "post")
    model.box((.397, 1.07, -.47), (.47, 1.18, -.41), "guide")
    model.box((.389, 1.10, -.44), (.44, 1.23, -.39), "edge")
    return model


def copy_rotated(obj, angle):
    copy = obj.copy()
    bpy.context.collection.objects.link(copy)
    copy.rotation_euler.z = math.radians(angle)
    # Blender's Z corresponds to game +Y.
    copy.location = obj.location.copy()
    copy.location.rotate(copy.rotation_euler)
    return copy


def translucent_walls():
    material = bpy.data.materials.new("Illustrative translucent tube walls")
    material.use_nodes = True
    nodes = material.node_tree.nodes
    nodes.clear()
    output = nodes.new("ShaderNodeOutputMaterial")
    transparent = nodes.new("ShaderNodeBsdfTransparent")
    diffuse = nodes.new("ShaderNodeBsdfDiffuse")
    diffuse.inputs["Color"].default_value = (.23, .51, .61, 1)
    mix = nodes.new("ShaderNodeMixShader")
    mix.inputs[0].default_value = .09
    links = material.node_tree.links
    links.new(transparent.outputs[0], mix.inputs[1])
    links.new(diffuse.outputs[0], mix.inputs[2])
    links.new(mix.outputs[0], output.inputs[0])
    for x in (-1, 1):
        wall = Model(f"Tube wall X{x}")
        wall.face([(x * .5, 1, -.5), (x * .5, 3, -.5),
                   (x * .5, 3, .5), (x * .5, 1, .5)], "stone")
        wall.create(material)
    for z in (-1, 1):
        wall = Model(f"Tube wall Z{z}")
        wall.face([(-.5, 1, z * .5), (-.5, 3, z * .5),
                   (.5, 3, z * .5), (.5, 1, z * .5)], "stone")
        wall.create(material)


def light(name, position, power, size):
    data = bpy.data.lights.new(name, "AREA")
    data.energy = power
    data.shape = "DISK"
    data.size = size
    obj = bpy.data.objects.new(name, data)
    bpy.context.collection.objects.link(obj)
    aim(obj, position, (0, 1, 0))


def main():
    bpy.ops.wm.read_factory_settings(use_empty=True)
    OBJ_DIR.mkdir(parents=True, exist_ok=True)
    TEXTURE_DIR.mkdir(parents=True, exist_ok=True)
    PREVIEWS.mkdir(parents=True, exist_ok=True)
    write_launcher_atlas()
    material = make_material(TEXTURE)
    frame = frame_model().create(material)
    leaf = leaf_model().create(material)
    clamp = clamp_model().create(material)
    for obj in (frame, leaf, clamp):
        export_obj(obj, TEXTURE_NAME)
    for suffix in (".obj", ".mtl"):
        (OBJ_DIR / ("drop_pod_launcher_lid" + suffix)).unlink(missing_ok=True)

    opposite = copy_rotated(leaf, 180)
    clamps = [clamp] + [copy_rotated(clamp, angle) for angle in (90, 180, 270)]
    bpy.context.preferences.filepaths.save_version = 0
    bpy.ops.wm.save_as_mainfile(filepath=str(HERE / "drop_pod_launcher.blend"))

    crew_texture = TEXTURE_DIR / "crew_pod.png"
    crew_material = make_material(crew_texture)
    pod = body_model("crew_pod").create(crew_material)
    hatch = hatch_model("crew_pod").create(crew_material)
    translucent_walls()
    walls = [obj for obj in bpy.context.collection.objects if obj.name.startswith("Tube wall")]

    camera = preview_camera()
    scene = bpy.context.scene
    scene.render.engine = "CYCLES"
    scene.cycles.samples = 24
    scene.cycles.use_denoising = True
    scene.world.use_nodes = True
    background = scene.world.node_tree.nodes.get("Background")
    background.inputs["Color"].default_value = (.28, .32, .38, 1)
    background.inputs["Strength"].default_value = .5
    light("Key", (3, 5, -4), 450, 4)
    light("Fill", (-3, 2, -2), 250, 3)
    light("Underfill", (2, -3, 2), 300, 3)

    for name, position, target, scale, opened, top in (
        ("v4_launcher", (4, 4, -6), (0, 1.5, 0), 3.8, False, False),
        ("v4_launcher_firing", (3, .72 - math.hypot(3, 6) / math.sqrt(3), -6),
         (0, .72, 0), 2.8, True, False),
        ("v4_launcher_top", (0, 5, 0), (0, 0, 0), 1.35, False, True),
    ):
        # Game +Z is Blender -Y; use local rotation before the mirrored yaw.
        tilt = Quaternion((0, -1, 0), math.radians(LEAF_OPEN if opened else 0))
        for part, yaw in ((leaf, 0), (opposite, 180)):
            part.rotation_mode = "QUATERNION"
            part.rotation_quaternion = Quaternion((0, 0, 1), math.radians(yaw)) @ tilt
        for index, part in enumerate(clamps):
            part.rotation_euler.z = math.radians(index * 90 + (CLAMP_OPEN if opened else 0))
        for obj in (pod, hatch, *walls):
            obj.hide_render = top
        lift = 0 if opened else 1
        pod.location = to_blender((0, lift, 0))
        hatch.location = to_blender((0, .10 + lift, -.445))
        camera.data.ortho_scale = scale
        aim(camera, position, target)
        scene.render.filepath = str(PREVIEWS / f"{name}.png")
        bpy.ops.render.render(write_still=True)


if __name__ == "__main__":
    main()
