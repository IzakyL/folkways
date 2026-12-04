"""Build the open Folkways drop pod launcher and its three moving-part exports."""
import math
import sys
from pathlib import Path

import bpy

HERE = Path(__file__).resolve().parent
# Reuse the pod's pixel atlas, coordinate conversion and mesh/export helpers.
sys.dont_write_bytecode = True
sys.path.insert(0, str(HERE.parent / "drop_pod"))
from build_drop_pod import (ASSETS, OBJ_DIR, PREVIEWS, Model, aim, body_model,
                            export_obj, hatch_model, make_material, preview_camera,
                            to_blender, write_atlas)

TEXTURE_NAME = "drop_pod_launcher"
TEXTURE = ASSETS / f"textures/entity/{TEXTURE_NAME}.png"
CLAMP = (.59, 1.28, 0)
LID = (0, 2.91, .61)
CLAMP_OPEN = 90
LID_OPEN = 105


def frame_model():
    model = Model("drop_pod_launcher_frame")
    # Four slender corner posts; no beam or sill spans the entrance.
    for x in (-.56, .56):
        for z in (-.54, .54):
            model.box((x - .055, 0, z - .055), (x + .055, 2.80, z + .055), "brass")
            for y in (0, .31, 1.93, 2.52):
                model.box((x - .085, y, z - .085),
                          (x + .085, y + .10, z + .085), "rim")
            model.box((x - .025, .42, z - .068),
                      (x + .025, 1.90, z - .056), "iron")

    # Side guide rails and a rear brace leave the entire central bore clear.
    for x in (-.61, .61):
        model.box((x - .025, .10, -.49), (x + .025, .17, .49), "iron")
        model.box((x - .025, 1.98, -.49), (x + .025, 2.06, .49), "rim")
        model.box((x - .035, 2.09, -.62), (x + .035, 2.91, .62), "brass")
        model.box((x - .065, 2.32, -.24), (x + .065, 2.70, .24), "panel")
        model.box((x - .075, 2.42, -.13), (x + .075, 2.60, .13), "iron")
        # Narrow vertical pipe and collar on the outside of each rail.
        model.box((x - .032, .72, .24), (x + .032, 2.48, .30), "copper")
        for y in (.78, 1.84, 2.37):
            model.box((x - .045, y, .225),
                      (x + .045, y + .075, .315), "rim")
        model.box((x - .065, 1.20, -.10), (x + .065, 1.36, .10), "iron")

    model.box((-.52, .20, .52), (.52, .28, .61), "brass")
    model.box((-.52, 1.72, .52), (.52, 1.80, .61), "rim")
    # Ring-shaped head, with its front beam entirely above the walking bay.
    for z in (-.61, .61):
        model.box((-.61, 2.18, z - .055), (.61, 2.29, z + .055), "brass")
        model.box((-.61, 2.80, z - .055), (.61, 2.91, z + .055), "rim")
    model.box((-.36, 2.38, .56), (.36, 2.72, .68), "iron")
    for x in (-.33, .33):
        model.box((x - .065, 2.37, .55), (x + .065, 2.74, .68), "brass")
        model.box((x - .10, 2.88, .57), (x + .10, 2.95, .65), "iron")
    return model


def clamp_model():
    model = Model("drop_pod_launcher_clamp", CLAMP)
    # A short articulated brass jaw, facing inward in the closed pose.
    model.box((.49, 1.23, -.06), (.635, 1.33, .06), "brass")
    model.box((.445, 1.17, -.12), (.505, 1.39, .12), "rim")
    model.box((.425, 1.21, -.095), (.45, 1.35, .095), "dark")
    model.box((.56, 1.16, -.08), (.62, 1.40, .08), "iron")
    return model


def lid_model():
    model = Model("drop_pod_launcher_lid", LID)
    model.box((-.55, 2.91, -.58), (.55, 2.96, .60), "panel")
    for x in (-.51, 0, .51):
        model.box((x - .035, 2.96, -.56), (x + .035, 3.00, .60), "brass")
    for z in (-.56, .56):
        model.box((-.55, 2.96, z - .025), (.55, 3.00, z + .025), "rim")
    for x in (-.33, .33):
        model.box((x - .075, 2.88, .56), (x + .075, 2.96, .66), "iron")
    return model


def main():
    bpy.ops.wm.read_factory_settings(use_empty=True)
    OBJ_DIR.mkdir(parents=True, exist_ok=True)
    TEXTURE.parent.mkdir(parents=True, exist_ok=True)
    PREVIEWS.mkdir(parents=True, exist_ok=True)
    write_atlas(TEXTURE)
    material = make_material(TEXTURE)
    frame = frame_model().create(material)
    clamp = clamp_model().create(material)
    lid = lid_model().create(material)
    for obj in (frame, clamp, lid):
        export_obj(obj, TEXTURE_NAME)

    bpy.context.preferences.filepaths.save_version = 0
    bpy.ops.wm.save_as_mainfile(filepath=str(HERE / "drop_pod_launcher.blend"))

    # Preview-only objects: opposite jaw, a separately rendered pod and scale figure.
    opposite = clamp.copy()
    opposite.name = "Opposite clamp"
    bpy.context.collection.objects.link(opposite)
    opposite.location = to_blender((-CLAMP[0], CLAMP[1], 0))
    pod = body_model().create(material)
    hatch = hatch_model().create(material)
    reference = Model("1.8-block resident reference")
    reference.box((1.12, 0, -.15), (1.50, 1.18, .15), "stone")
    reference.box((1.05, 1.18, -.15), (1.57, 1.48, .15), "stone")
    reference.box((1.16, 1.48, -.14), (1.46, 1.80, .14), "stone")
    reference.create(material)

    camera = preview_camera()
    scene = bpy.context.scene
    for name, position, target, scale, opened in (
        ("loaded", (6, 4.1, -8), (.45, 1.47, 0), 4.3, False),
        ("open", (6, 5.0, -8), (.40, 2.05, 0), 5.4, True),
        ("side", (8, 3.0, -.10), (.15, 1.48, 0), 4.1, False),
    ):
        angle = CLAMP_OPEN if opened else 0
        clamp.rotation_euler.z = math.radians(angle)
        opposite.rotation_euler.z = math.radians(180 + angle)
        lid.rotation_euler.x = math.radians(LID_OPEN if opened else 0)
        lift = 1.05 if opened else 0
        pod.location.z = lift
        hatch.location.z = .10 + lift
        camera.data.ortho_scale = scale
        aim(camera, position, target)
        scene.render.filepath = str(PREVIEWS / f"launcher_{name}.png")
        bpy.ops.render.render(write_still=True)


if __name__ == "__main__":
    main()
