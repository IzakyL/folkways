"""Generate the drop pod block models, pixel atlases and Blender previews."""
import json
import os
import struct
import tempfile
import zlib
from zipfile import ZipFile
from pathlib import Path

import bpy
from mathutils import Vector

HERE = Path(__file__).resolve().parent
ASSETS = HERE.parents[1] / "src/main/resources/assets/folkways_vanilla"
# Previews are not committed; set DROP_POD_PREVIEWS to choose where they go.
PREVIEWS = Path(os.environ.get("DROP_POD_PREVIEWS", tempfile.gettempdir()))
SIZE = 64
SIDES = ("north", "south", "west", "east", "up", "down")
PALETTES = {
    "copper": ("513b33", "a96143", "d88c5b"),
    "brass": ("59452d", "bb9149", "e5c16c"),
    "iron": ("292e32", "50585f", "727c82"),
    "andesite": ("404543", "828780", "a6aba1"),
    "olive": ("333a29", "68774b", "929e64"),
    "wood": ("493527", "946a40", "bb8956"),
    "glass": ("203438", "48767c", "8eb2ac"),
    "red": ("55282a", "a53d36", "d46148"),
}


def rgb(value):
    return tuple(bytes.fromhex(value))


class Atlas:
    def __init__(self, name):
        self.name = name
        self.pixels = [[rgb("302e2b")] * SIZE for _ in range(SIZE)]
        self.regions = {}
        self.x = self.y = self.row = 0

    def region(self, width, height, material, motif="panel"):
        key = (width, height, material, motif)
        if key in self.regions:
            return self.regions[key]
        if self.x + width > SIZE:
            self.x = 0
            self.y += self.row
            self.row = 0
        x, y = self.x, self.y
        if y + height > SIZE:
            raise ValueError(f"Atlas overflow: {self.name}, {key}")
        self.x += width
        self.row = max(self.row, height)
        dark, base, light = map(rgb, PALETTES[material])
        for v in range(height):
            for u in range(width):
                color = base
                if motif == "stone":
                    if (u // 4 + v // 5) % 3 == 0:
                        color = light
                    if (u + v * 3) % 19 == 0:
                        color = dark
                elif motif == "edge":
                    color = light if v == 0 else dark if v == height - 1 else base
                else:
                    if u == width - 1 or v == height - 1:
                        color = dark
                    elif u == 0 or v == 0:
                        color = light
                    if motif in ("red", "hazard", "strap") and height >= 10:
                        if height // 2 <= v < height // 2 + 3:
                            if motif == "red":
                                color = rgb("a53d36") if v > height // 2 else rgb("55282a")
                            elif motif == "hazard":
                                color = rgb("d8b549") if ((u + v) // 3) % 2 else rgb("30312e")
                            else:
                                color = rgb("493527")
                    if motif == "strap" and u in (2, width - 3):
                        color = rgb("493527")
                    if motif == "window" and 2 <= v <= 6 and 1 <= u < width - 1:
                        color = rgb("203438")
                        if 3 <= v <= 5 and 2 <= u < width - 2:
                            color = rgb("48767c") if v != 3 else rgb("8eb2ac")
                    if motif.endswith("door") and u == width - 2 and v == height // 2:
                        color = rgb("e5c16c")
                    if motif == "gauge" and 5 <= u <= 10 and 4 <= v <= 9:
                        color = rgb("59452d")
                        if 6 <= u <= 9 and 5 <= v <= 8:
                            color = rgb("ded2ae")
                            if u == 7 and v in (6, 7) or (u, v) == (8, 5):
                                color = rgb("55282a")
                    if motif == "casing" or motif == "gauge":
                        if u in (0, width - 1) or v in (0, height - 1):
                            color = rgb("59452d")
                        elif u in (1, width - 2) or v in (1, height - 2):
                            color = rgb("bb9149")
                self.pixels[y + v][x + u] = color
        rect = (x, y, x + width, y + height)
        self.regions[key] = rect
        return rect

    def write(self, path):
        def chunk(tag, data):
            return struct.pack(">I", len(data)) + tag + data + struct.pack(">I", zlib.crc32(tag + data))
        data = b"".join(b"\0" + b"".join(bytes(pixel) for pixel in row) for row in self.pixels)
        path.write_bytes(b"\x89PNG\r\n\x1a\n" +
                         chunk(b"IHDR", struct.pack(">IIBBBBB", SIZE, SIZE, 8, 2, 0, 0, 0)) +
                         chunk(b"IDAT", zlib.compress(data)) + chunk(b"IEND", b""))


def box(atlas, name, start, end, material, motifs=None):
    """The model-space cuboid and six atlas rectangles are the shared source."""
    dx, dy, dz = (b - a for a, b in zip(start, end))
    dimensions = ((dx, dy), (dx, dy), (dz, dy), (dz, dy), (dx, dz), (dx, dz))
    faces = {}
    for side, (width, height) in zip(SIDES, dimensions):
        face_material, motif = (motifs or {}).get(side, (material, "panel"))
        faces[side] = atlas.region(width, height, face_material, motif)
    return {"name": name, "from": start, "to": end, "faces": faces}


VARIANTS = {
    "crew_pod": ("copper", "brass", "panel", "window"),
    "bombard_shell": ("iron", "iron", "red", None),
    "emplacement_pod": ("andesite", "brass", "hazard", "andesite_door"),
    "armory_pod": ("olive", "wood", "strap", "wood_door"),
}
ATLASES = {name: Atlas(name) for name in (*VARIANTS, "drop_pod_launcher")}
MODELS = {}
HATCH_PIVOT = (8, 4, 3)
LEAF_PIVOT = (2, 16, 8)


def make_pod(name, material, ring, motif, hatch):
    atlas = ATLASES[name]
    sides = {side: (material, motif) for side in SIDES[:4]}
    parts = [box(atlas, "Lower band", (2, 0, 2), (14, 3, 14), ring)]
    if hatch:
        parts.append(box(atlas, "Cabin", (2, 3, 3), (14, 25, 14), material, sides))
        parts.extend([
            box(atlas, "Left jamb", (2, 3, 2), (4, 25, 3), material),
            box(atlas, "Right jamb", (12, 3, 2), (14, 25, 3), material),
            box(atlas, "Sill", (4, 3, 2), (12, 4, 3), ring),
            box(atlas, "Lintel", (4, 22, 2), (12, 25, 3), material),
        ])
        door_material = "wood" if name == "armory_pod" else material
        MODELS[name + "_hatch"] = (atlas, [
            box(atlas, "Hatch", (4, 4, 2), (12, 22, 3), door_material,
                {"north": (door_material, hatch), "south": (door_material, hatch)})
        ])
    else:
        parts.append(box(atlas, "Shell", (2, 3, 2), (14, 25, 14), material, sides))
    if hatch:
        parts.extend([
            box(atlas, "Shoulder", (3, 25, 3), (13, 29, 13), material),
            box(atlas, "Crown", (5, 29, 5), (11, 32, 11), ring),
        ])
    else:
        parts.extend([
            box(atlas, "Shoulder", (3, 25, 3), (13, 28, 13), material),
            box(atlas, "Crown", (5, 28, 5), (11, 30, 11), material),
            box(atlas, "Tip", (7, 30, 7), (9, 32, 9), ring),
        ])
    MODELS[name] = (atlas, parts)


for name, params in VARIANTS.items():
    make_pod(name, *params)

launcher = ATLASES["drop_pod_launcher"]
walls = []
for label, start, end, outer in [
    ("North", (0, 0, 0), (16, 16, 2), "north"),
    ("South", (0, 0, 14), (16, 16, 16), "south"),
    ("West", (0, 0, 2), (2, 16, 14), "west"),
    ("East", (14, 0, 2), (16, 16, 14), "east"),
]:
    walls.append(box(launcher, label, start, end, "andesite", {
        outer: ("andesite", "gauge" if outer == "north" else "casing"),
        "up": ("brass", "edge"), "down": ("brass", "edge"),
    }))
leaf = box(launcher, "Left leaf", (2, 14, 2), (8, 16, 14), "brass")
opposite = {**leaf, "name": "Right leaf", "from": (8, 14, 2), "to": (14, 16, 14),
            "faces": {side: leaf["faces"][other] for side, other in
                      zip(SIDES, ("south", "north", "east", "west", "up", "down"))}}
MODELS["drop_pod_launcher"] = (launcher, walls)
MODELS["drop_pod_launcher_leaf"] = (launcher, [leaf])
MODELS["drop_pod_launcher_closed"] = (launcher, walls + [leaf, opposite])


def write_json(path, data):
    path.write_text(json.dumps(data, indent=2) + "\n")


def write_assets():
    (ASSETS / "textures/block").mkdir(parents=True, exist_ok=True)
    for name, atlas in ATLASES.items():
        atlas.write(ASSETS / f"textures/block/{name}.png")
    for name, (atlas, parts) in MODELS.items():
        texture = f"folkways_vanilla:block/{atlas.name}"
        elements = [
            {"from": part["from"], "to": part["to"],
             "faces": {side: {"uv": [value * 16 / SIZE for value in rect], "texture": "#all"}
                       for side, rect in part["faces"].items()}}
            for part in parts
        ]
        write_json(ASSETS / f"models/block/{name}.json", {
            "texture_size": [SIZE, SIZE], "textures": {"all": texture, "particle": texture},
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
               {"parent": "folkways_vanilla:block/drop_pod_launcher_closed"})


# Blender uses X right, Y back, Z up; model coordinates use Y up, -Z forward.
def world(point):
    x, y, z = point
    return Vector(((x - 8) / 16, (z - 8) / 16, y / 16))


def material_for(atlas, alpha=1):
    name = f"{atlas.name}:{alpha}"
    if name in bpy.data.materials:
        return bpy.data.materials[name]
    material = bpy.data.materials.new(name)
    material.use_nodes = True
    nodes = material.node_tree.nodes
    nodes.clear()
    texture = nodes.new("ShaderNodeTexImage")
    texture.image = bpy.data.images.load(str(ASSETS / f"textures/block/{atlas.name}.png"), check_existing=True)
    texture.image.pack()
    texture.interpolation = "Closest"
    emission = nodes.new("ShaderNodeEmission")
    material.node_tree.links.new(texture.outputs["Color"], emission.inputs["Color"])
    output = nodes.new("ShaderNodeOutputMaterial")
    if alpha < 1:
        mix = nodes.new("ShaderNodeMixShader")
        mix.inputs[0].default_value = alpha
        material.node_tree.links.new(nodes.new("ShaderNodeBsdfTransparent").outputs[0], mix.inputs[1])
        material.node_tree.links.new(emission.outputs[0], mix.inputs[2])
        material.node_tree.links.new(mix.outputs[0], output.inputs[0])
        material.surface_render_method = "DITHERED"
    else:
        material.node_tree.links.new(emission.outputs[0], output.inputs[0])
    return material


def instantiate(scene, atlas, part, offset=(0, 0, 0), transform=lambda p: p, alpha=1):
    x, y, z = part["from"]
    X, Y, Z = part["to"]
    # Vertex order is bottom-left, bottom-right, top-right, top-left as seen from outside.
    quads = [
        [(X, y, z), (x, y, z), (x, Y, z), (X, Y, z)],
        [(x, y, Z), (X, y, Z), (X, Y, Z), (x, Y, Z)],
        [(x, y, z), (x, y, Z), (x, Y, Z), (x, Y, z)],
        [(X, y, Z), (X, y, z), (X, Y, z), (X, Y, Z)],
        [(x, Y, Z), (X, Y, Z), (X, Y, z), (x, Y, z)],
        [(x, y, z), (X, y, z), (X, y, Z), (x, y, Z)],
    ]
    vertices = [world(transform(point)) + Vector(offset) for quad in quads for point in quad]
    mesh = bpy.data.meshes.new(part["name"])
    mesh.from_pydata(vertices, [], [tuple(range(i, i + 4)) for i in range(0, 24, 4)])
    mesh.update()
    uv = mesh.uv_layers.new()
    for polygon, side in zip(mesh.polygons, SIDES):
        u, v, U, V = part["faces"][side]
        coords = [(u / SIZE, 1 - V / SIZE), (U / SIZE, 1 - V / SIZE),
                  (U / SIZE, 1 - v / SIZE), (u / SIZE, 1 - v / SIZE)]
        for index, coord in zip(polygon.loop_indices, coords):
            uv.data[index].uv = coord
    obj = bpy.data.objects.new(atlas.name + " " + part["name"], mesh)
    scene.collection.objects.link(obj)
    mesh.materials.append(material_for(atlas, alpha))


def add_model(scene, name, offset=(0, 0, 0), transform=lambda p: p, alpha=1):
    atlas, parts = MODELS[name]
    for part in parts:
        instantiate(scene, atlas, part, offset, transform, alpha)


def hatch_open(point):
    x, y, z = point
    _, py, pz = HATCH_PIVOT
    return x, py + z - pz, pz - (y - py)


def leaf_open(point):
    x, y, z = point
    px, py, _ = LEAF_PIVOT
    return px + y - py, py - (x - px), z


def opposite_yaw(point):
    x, y, z = point
    return 16 - x, y, 16 - z


def add_pod(scene, name, offset, open_hatch=False):
    add_model(scene, name, offset)
    if name + "_hatch" in MODELS:
        add_model(scene, name + "_hatch", offset, hatch_open if open_hatch else lambda p: p)


def add_gate(scene, opened):
    add_model(scene, "drop_pod_launcher")
    add_model(scene, "drop_pod_launcher_leaf", transform=leaf_open if opened else lambda p: p)
    add_model(scene, "drop_pod_launcher_leaf",
              transform=(lambda p: opposite_yaw(leaf_open(p))) if opened else opposite_yaw)


def scene_for(name, target, direction, scale, resolution):
    scene = bpy.data.scenes.new(name)
    scene.render.engine = "CYCLES"
    scene.cycles.samples = 12
    scene.world = bpy.data.worlds.new(name)
    scene.world.use_nodes = True
    scene.world.node_tree.nodes["Background"].inputs[0].default_value = (0.055, 0.064, 0.075, 1)
    scene.world.node_tree.nodes["Background"].inputs[1].default_value = 1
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


def build_previews(render=True):
    bpy.ops.wm.read_factory_settings(use_empty=True)
    pods = scene_for("v5_pods", (0, 0, 1), (3, -9, 3), 7.2, (1400, 660))
    for i, name in enumerate(VARIANTS):
        add_pod(pods, name, ((i - 2) * 1.35, 0, 0), name == "crew_pod")
    # Use the original vanilla stone texture from the local Minecraft client.
    stone = Atlas("preview_stone")
    part = box(stone, "Stone", (0, 0, 0), (16, 16, 16), "andesite",
               {side: ("andesite", "stone") for side in SIDES})
    client = Path.home() / ".gradle/caches/neoformruntime/artifacts/minecraft_1.21.1_client.jar"
    with tempfile.TemporaryDirectory() as directory, ZipFile(client) as jar:
        path = Path(directory) / "stone.png"
        path.write_bytes(jar.read("assets/minecraft/textures/block/stone.png"))
        image = bpy.data.images.load(str(path))
        image.pack()
    part["faces"] = {side: (0, 0, SIZE, SIZE) for side in SIDES}
    mat = bpy.data.materials.new(f"{stone.name}:1")
    mat.use_nodes = True
    nodes = mat.node_tree.nodes
    nodes.clear()
    tex = nodes.new("ShaderNodeTexImage")
    tex.image = image
    tex.interpolation = "Closest"
    emission = nodes.new("ShaderNodeEmission")
    output = nodes.new("ShaderNodeOutputMaterial")
    mat.node_tree.links.new(tex.outputs["Color"], emission.inputs[0])
    mat.node_tree.links.new(emission.outputs[0], output.inputs[0])
    for height in (0, 1):
        instantiate(pods, stone, part, (2.7, 0, height))

    closed = scene_for("v5_launcher", (0, 0, 1.5), (4, -6, 3), 3.8, (850, 1000))
    add_gate(closed, False)
    add_pod(closed, "crew_pod", (0, 0, 1))
    for height in (1, 2):
        add_model(closed, "drop_pod_launcher", (0, 0, height), alpha=0.2)

    opened = scene_for("v5_launcher_open", (0, 0, 0.5), (4, -6, -3), 3.6, (850, 900))
    add_gate(opened, True)
    add_pod(opened, "crew_pod", (0, 0, -0.65))

    top = scene_for("v5_launcher_top", (0, 0, 0), (0, 0, 1), 1.35, (800, 800))
    add_gate(top, True)

    bpy.context.window.scene = pods
    bpy.context.preferences.filepaths.save_version = 0
    bpy.ops.wm.save_as_mainfile(filepath=str(HERE / "drop_pods.blend"))
    if render:
        for scene in (pods, closed, opened, top):
            scene.render.filepath = str(PREVIEWS / (scene.name + ".png"))
            bpy.ops.render.render(write_still=True, scene=scene.name)


if __name__ == "__main__":
    write_assets()
    build_previews()
