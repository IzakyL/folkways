"""Generate the drop pod models, 16-pixel textures and Blender previews."""
import json
import os
import shutil
import struct
import tempfile
import zlib
from pathlib import Path
from zipfile import ZipFile

import bpy
from mathutils import Vector

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]
ASSETS = HERE.parents[1] / "src/main/resources/assets/folkways_vanilla"
AIRLINE = ROOT / "mods/airline/src/main/resources/assets/folkways_airline"
CREATE_JAR = ROOT / (".blockwright-store/cache/"
                     "sha512-11cc8fc049d2f67f6548c7abfada6b82a3adb5c7ca410a742de04bbca76e03862c518721b88d806f6e6d768a4d68531fdb903a85859b25d1484d550cc7bafd4b/"
                     "create-1.21.1-6.0.10.jar")
CLIENT_JAR = Path.home() / ".gradle/caches/neoformruntime/artifacts/minecraft_1.21.1_client.jar"
PREVIEWS = Path(os.environ.get("DROP_POD_PREVIEWS", tempfile.gettempdir()))
SIDES = ("north", "south", "west", "east", "up", "down")
BRASS = "create:block/brass_casing"
ANDESITE = "create:block/andesite_casing"
BRASS_METAL = "folkways_vanilla:block/drop_pod_brass_metal"
ANDESITE_METAL = "folkways_vanilla:block/drop_pod_andesite_metal"
RED = "folkways_vanilla:block/drop_pod_red_band"
HAZARD = "folkways_vanilla:block/drop_pod_hazard_band"
VARIANTS = {
    "crew_pod": "create:block/copper_casing",
    "bombard_shell": "create:block/railway_casing",
    "emplacement_pod": ANDESITE,
    "armory_pod": "minecraft:block/spruce_planks",
}
LEAF_PIVOT = (2, 2, 8)
FRAMES = {}
MODELS = {}


def box(start, end, texture, overrides=None):
    dx, dy, dz = (b - a for a, b in zip(start, end))
    dimensions = ((dx, dy), (dx, dy), (dz, dy), (dz, dy), (dx, dz), (dx, dz))
    faces = {}
    for side, (width, height) in zip(SIDES, dimensions):
        ref = (overrides or {}).get(side, texture)
        faces[side] = {"uv": [0, 0, width, height], "texture": ref}
    return {"from": start, "to": end, "faces": faces}


def framed_box(start, end, name, source):
    part = box(start, end, source)
    for side, face in part["faces"].items():
        _, _, width, height = face["uv"]
        u = (16 - width) // 2
        v = (16 - height) // 2 if side in ("up", "down") else 0
        ref = f"folkways_vanilla:block/{name}_{width}x{height}_{v}"
        FRAMES[ref] = (source, u, v, width, height)
        face.update(texture=ref, uv=[u, v, u + width, v + height])
    return part


def collar(y):
    return framed_box((2, y, 2), (14, y + 1, 14), "drop_pod_brass", BRASS)


def make_pod(name, texture):
    parts = [collar(0)]
    if name == "crew_pod":
        for bottom, top in ((1, 14), (14, 27)):
            parts.extend([
                framed_box((2, bottom, 2), (3, top, 13), name, texture),
                framed_box((13, bottom, 2), (14, top, 13), name, texture),
                framed_box((2, bottom, 13), (14, top, 14), name, texture),
            ])
        parts.append(framed_box((2, 27, 2), (14, 29, 14), name, texture))
    else:
        band = {"bombard_shell": RED, "emplacement_pod": HAZARD}.get(name)
        if band:
            parts.extend([
                framed_box((2, 1, 2), (14, 14, 14), name, texture),
                box((2, 14, 2), (14, 17, 14), band),
                framed_box((2, 17, 2), (14, 29, 14), name, texture),
            ])
        else:
            for bottom, top in ((1, 15), (15, 29)):
                parts.append(framed_box((2, bottom, 2), (14, top, 14), name, texture))
    parts.append(collar(29))
    MODELS[name] = (texture, parts)


for name, texture in VARIANTS.items():
    make_pod(name, texture)


walls = []
for bottom, top in ((0, 16), (16, 32)):
    ref = f"folkways_vanilla:block/drop_pod_launcher_{'lower' if bottom == 0 else 'upper'}"
    for start, end in (
        ((0, bottom, 0), (16, top, 2)),
        ((0, bottom, 14), (16, top, 16)),
        ((0, bottom, 2), (2, top, 14)),
        ((14, bottom, 2), (16, top, 14)),
    ):
        part = box(start, end, ref, {"up": BRASS, "down": BRASS})
        for side, face in part["faces"].items():
            if side in ("up", "down"):
                continue
            _, _, width, height = face["uv"]
            u = 2 if width == 12 else 0
            if width == 2 and ((side == "east" and start[2] == 14)
                               or (side == "west" and start[2] == 0)):
                u = 14
            face["uv"] = [u, 0, u + width, height]
        walls.append(part)

leaf = box((2, 0, 2), (8, 2, 14), ANDESITE_METAL)
opposite = box((8, 0, 2), (14, 2, 14), ANDESITE_METAL)
MODELS["drop_pod_launcher"] = (ANDESITE, walls)
MODELS["drop_pod_launcher_upper"] = (ANDESITE, [])
MODELS["drop_pod_launcher_leaf"] = (ANDESITE, [leaf])
MODELS["drop_pod_launcher_closed"] = (ANDESITE, walls + [leaf, opposite])


def texture_pixels(ref, extracted):
    namespace, path = ref.split(":")
    image = bpy.data.images.load(str(extracted / "assets" / namespace / f"textures/{path}.png"),
                                 check_existing=True)
    pixels = list(image.pixels)
    return lambda x, y: bytes(round(255 * channel) for channel in
                              pixels[4 * ((15 - y) * 16 + x):4 * ((15 - y) * 16 + x) + 3])


def frame_coordinate(position, size):
    # Keep the two outer edges instead of cropping the casing.
    if size == 1:
        return 0
    if position == 0 or position == size - 1:
        return 0 if position == 0 else 15
    return 1 + round((position - 1) * 13 / max(1, size - 3))


def write_frames(textures, extracted):
    sources = {}
    for ref, (source, u, v, width, height) in FRAMES.items():
        if source not in sources:
            sources[source] = texture_pixels(source, extracted)
        sample = sources[source]
        def pixel(x, y):
            return sample(frame_coordinate(max(0, min(width - 1, x - u)), width),
                          frame_coordinate(max(0, min(height - 1, y - v)), height))
        write_texture(textures / f"{ref.rsplit('/', 1)[-1]}.png", pixel)

    andesite = texture_pixels(ANDESITE, extracted)
    brass = texture_pixels(BRASS, extracted)
    for half in ("lower", "upper"):
        def pixel(x, y):
            if (half == "lower" and y >= 14) or (half == "upper" and y < 2):
                return brass(x, y)
            return andesite(x, y)
        write_texture(textures / f"drop_pod_launcher_{half}.png", pixel)


def write_band(path, hazard=False):
    """A 16-pixel metal strip with a highlighted top and shaded bottom edge."""
    def pixel(x, y):
        if hazard:
            colors = ("d8bb65", "c49c46", "8e7136") if (x + y) // 4 % 2 == 0 else (
                "595956", "424342", "303130")
        else:
            colors = ("cb7760", "a74c40", "753a33")
        return bytes.fromhex(colors[y % 3])

    write_texture(path, pixel)


def write_texture(path, pixel):
    def chunk(tag, data):
        return struct.pack(">I", len(data)) + tag + data + struct.pack(">I", zlib.crc32(tag + data))

    data = b"".join(b"\0" + b"".join(pixel(x, y) for x in range(16)) for y in range(16))
    path.write_bytes(b"\x89PNG\r\n\x1a\n" +
                     chunk(b"IHDR", struct.pack(">IIBBBBB", 16, 16, 8, 2, 0, 0, 0)) +
                     chunk(b"IDAT", zlib.compress(data)) + chunk(b"IEND", b""))


def write_json(path, data):
    path.write_text(json.dumps(data, indent=2) + "\n")


def write_assets(extracted):
    textures = ASSETS / "textures/block"
    for name in (*VARIANTS, "drop_pod_launcher"):
        (textures / f"{name}.png").unlink(missing_ok=True)
    for name in VARIANTS:
        (ASSETS / f"models/block/{name}_hatch.json").unlink(missing_ok=True)
    for metal in ("brass_metal", "andesite_metal"):
        shutil.copyfile(AIRLINE / f"textures/block/tower_{metal}.png",
                        textures / f"drop_pod_{metal}.png")
    write_frames(textures, extracted)
    write_band(textures / "drop_pod_red_band.png")
    write_band(textures / "drop_pod_hazard_band.png", hazard=True)
    for name, (particle, parts) in MODELS.items():
        refs = dict.fromkeys(face["texture"] for part in parts for face in part["faces"].values())
        aliases = {ref: ref.rsplit("/", 1)[-1] for ref in refs}
        elements = [
            {"from": part["from"], "to": part["to"],
             "faces": {side: {**face, "texture": "#" + aliases[face["texture"]]}
                       for side, face in part["faces"].items()}}
            for part in parts
        ]
        write_json(ASSETS / f"models/block/{name}.json", {
            "parent": "minecraft:block/block",
            "textures": {"particle": particle, **{alias: ref for ref, alias in aliases.items()}},
            "elements": elements,
        })
    for name in VARIANTS:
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


# Blender uses X right, Y back, Z up; model coordinates use Y up, -Z forward.
def world(point):
    x, y, z = point
    return Vector(((x - 8) / 16, (z - 8) / 16, y / 16))


def material_for(ref, shade, extracted):
    name = f"{ref}:{shade}"
    if name in bpy.data.materials:
        return bpy.data.materials[name]
    namespace, path = ref.split(":")
    roots = {"folkways_vanilla": ASSETS, "folkways_airline": AIRLINE}
    root = roots.get(namespace, extracted / "assets" / namespace)
    material = bpy.data.materials.new(name)
    material.use_nodes = True
    nodes = material.node_tree.nodes
    nodes.clear()
    texture = nodes.new("ShaderNodeTexImage")
    texture.image = bpy.data.images.load(str(root / f"textures/{path}.png"), check_existing=True)
    texture.image.pack()
    texture.interpolation = "Closest"
    emission = nodes.new("ShaderNodeEmission")
    # Minecraft multiplies the displayed (sRGB) texture color by the face shade.
    emission.inputs["Strength"].default_value = shade ** 2.2
    links = material.node_tree.links
    links.new(texture.outputs["Color"], emission.inputs["Color"])
    output = nodes.new("ShaderNodeOutputMaterial")
    links.new(emission.outputs[0], output.inputs[0])
    return material


def instantiate(scene, name, part, extracted, offset=(0, 0, 0), transform=lambda p: p):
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
        shade = 1.0 if nz > 0.5 else 0.5 if nz < -0.5 else 0.8 if abs(ny) > 0.5 else 0.6
        mesh.materials.append(material_for(face["texture"], shade, extracted))
        polygon.material_index = len(mesh.materials) - 1
    obj = bpy.data.objects.new(name, mesh)
    scene.collection.objects.link(obj)


def add_model(scene, name, extracted, offset=(0, 0, 0), transform=lambda p: p):
    _, parts = MODELS[name]
    for part in parts:
        instantiate(scene, name, part, extracted, offset, transform)


def leaf_open(point):
    x, y, z = point
    px, py, _ = LEAF_PIVOT
    return px + y - py, py - (x - px), z


def opposite_yaw(point):
    x, y, z = point
    return 16 - x, y, 16 - z


def add_gate(scene, extracted, opened):
    add_model(scene, "drop_pod_launcher", extracted)
    add_model(scene, "drop_pod_launcher_leaf", extracted, transform=leaf_open if opened else lambda p: p)
    add_model(scene, "drop_pod_launcher_leaf", extracted,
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


def add_tower(scene, extracted, offset):
    model = json.loads((AIRLINE / "models/block/airport_tower.json").read_text())
    for part in model["elements"]:
        faces = {side: {**face, "texture": model["textures"][face["texture"][1:]]}
                 for side, face in part["faces"].items()}
        instantiate(scene, "Airline tower", {**part, "faces": faces}, extracted, offset)


def build_previews(extracted):
    bpy.ops.wm.read_factory_settings(use_empty=True)
    pods = scene_for("v7_pods", (0, 0, 0.95), (3, -9, 3), 5.4, (1500, 750))
    for i, name in enumerate(VARIANTS):
        add_model(pods, name, extracted, ((i - 1.5) * 1.25, 0, 0))

    empty = scene_for("v7_launcher", (0, 0, 1), (1, -2, 9), 2.65, (900, 1000))
    add_gate(empty, extracted, True)

    loaded = scene_for("v7_launcher_loaded", (0.7, 0, 1), (4, -6, 7), 3.5, (1100, 1000))
    add_gate(loaded, extracted, False)
    add_model(loaded, "crew_pod", extracted, (0, 0, 2 / 16))
    add_tower(loaded, extracted, (1.5, 0, 0))

    bottom = scene_for("v7_launcher_bottom", (0, 0, 0.55), (4, -7, -4), 3.5, (900, 1000))
    add_gate(bottom, extracted, True)
    add_model(bottom, "crew_pod", extracted, (0, 0, -15 / 16))

    bpy.context.window.scene = pods
    bpy.context.preferences.filepaths.save_version = 0
    bpy.ops.wm.save_as_mainfile(filepath=str(HERE / "drop_pods.blend"))
    for scene in (pods, empty, loaded, bottom):
        scene.render.filepath = str(PREVIEWS / (scene.name + ".png"))
        bpy.ops.render.render(write_still=True, scene=scene.name)


if __name__ == "__main__":
    with tempfile.TemporaryDirectory() as directory, ZipFile(CREATE_JAR) as create, ZipFile(CLIENT_JAR) as client:
        extracted = Path(directory)
        for jar, prefix in ((create, "assets/create/textures/block/"),
                            (client, "assets/minecraft/textures/block/spruce_planks.png")):
            jar.extractall(extracted, [name for name in jar.namelist() if name.startswith(prefix)])
        write_assets(extracted)
        build_previews(extracted)
