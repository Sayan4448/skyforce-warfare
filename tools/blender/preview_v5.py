"""V5 previews (run by build_v5.py after build_scene.py), written to docs/previews/:

  mothership_belly.png    seen from the ground below the bow (what players see when it hovers over them)
  mothership_bottom.png   straight up at the belly (ortho)
  mothership_top.png      from above (ortho)
  mothership_side.png     side (ortho)
  meteor_rock_below.png   from below and ahead, as players see it coming down (leading +Z face)
  v5_lineup_scale.png     the giants at their recommended render scale (specs/space_v5.RENDER_SCALE) next to a
                          Faucon jet (V1-V4 model, from tools/blender/blend/faucon.blend) and a 1.8-block player
  v5_lineup_small.png     cruise missile, MIRV missile, warhead and Jupiter station next to the player (1:1)

blender -b --factory-startup --python tools/blender/preview_v5.py
"""
import json
import math
import os
import sys

import bpy
from mathutils import Matrix, Vector

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import build_scene as bs  # noqa: E402

REPO = os.path.dirname(os.path.dirname(HERE))
TEX = os.path.join(REPO, "src", "main", "resources", "assets", "skyforce", "textures", "entity")
OUT = os.path.join(REPO, "docs", "previews")
BUILD = os.path.join(REPO, "tools", "build")
# keep in sync with specs/space_v5.RENDER_SCALE (this script runs inside Blender, without the painter)
RENDER_SCALE = {"mothership": 7.0, "meteor_rock": 5.0}


def layout(mid):
    with open(os.path.join(BUILD, mid + ".json")) as f:
        return json.load(f)


def place(mid, loc=(0, 0, 0), scale=1.0, yaw_deg=0.0, reset=False, pitch_deg=0.0):
    """Builds model `mid` and moves/scales/turns it as a whole (Blender units = blocks, nose -Y)."""
    before = set(bpy.data.objects)
    objs = bs.build(layout(mid), os.path.join(TEX, mid + ".png"), reset=reset)
    new_roots = [o for o in bpy.data.objects if o not in before and o.parent is None]
    holder = bpy.data.objects.new(mid + "_holder", None)
    bpy.context.scene.collection.objects.link(holder)
    holder.matrix_world = (Matrix.Translation(Vector(loc)) @ Matrix.Rotation(math.radians(yaw_deg), 4, "Z")
                           @ Matrix.Rotation(math.radians(pitch_deg), 4, "X") @ Matrix.Scale(scale, 4))
    for o in new_roots:
        w = o.matrix_world.copy()
        o.parent = holder
        o.matrix_parent_inverse = Matrix.Identity(4)
        o.matrix_basis = w
    bpy.context.view_layer.update()
    return objs


def append_blend(path, loc, yaw_deg=0.0):
    """Appends every object of a V1-V4 .blend (e.g. the Faucon jet) under one holder."""
    with bpy.data.libraries.load(path, link=False) as (src, dst):
        dst.objects = list(src.objects)
    holder = bpy.data.objects.new(os.path.basename(path) + "_holder", None)
    bpy.context.scene.collection.objects.link(holder)
    holder.matrix_world = Matrix.Translation(Vector(loc)) @ Matrix.Rotation(math.radians(yaw_deg), 4, "Z")
    objs = []
    for o in dst.objects:
        if o is None:
            continue
        bpy.context.scene.collection.objects.link(o)
        if o.parent is None:
            w = o.matrix_world.copy()
            o.parent = holder
            o.matrix_parent_inverse = Matrix.Identity(4)
            o.matrix_basis = w
        if o.type == "MESH" and not o.hide_render:
            objs.append(o)
    bpy.context.view_layer.update()
    return objs


def player(loc):
    """1.8 x 0.6 x 0.6 block stand-in (skin-tone head, blue shirt, dark trousers)."""
    out = []
    for name, z0, z1, col in (("legs", 0.0, 0.75, (0.12, 0.12, 0.25, 1)), ("torso", 0.75, 1.4, (0.1, 0.55, 0.65, 1)),
                              ("head", 1.4, 1.8, (0.75, 0.55, 0.42, 1))):
        me = bpy.data.meshes.new("player_" + name)
        w = 0.25 if name != "torso" else 0.3
        x, y, z = loc
        v = [(x - w, y - w, z + z0), (x + w, y - w, z + z0), (x + w, y + w, z + z0), (x - w, y + w, z + z0),
             (x - w, y - w, z + z1), (x + w, y - w, z + z1), (x + w, y + w, z + z1), (x - w, y + w, z + z1)]
        me.from_pydata(v, [], [(0, 3, 2, 1), (4, 5, 6, 7), (0, 1, 5, 4), (1, 2, 6, 5), (2, 3, 7, 6), (3, 0, 4, 7)])
        mat = bpy.data.materials.new("player_" + name)
        mat.diffuse_color = col
        me.materials.append(mat)
        o = bpy.data.objects.new("player_" + name, me)
        bpy.context.scene.collection.objects.link(o)
        out.append(o)
    return out


def camera(res):
    cam_data = bpy.data.cameras.new("cam")
    cam = bpy.data.objects.new("cam", cam_data)
    bpy.context.scene.collection.objects.link(cam)
    bpy.context.scene.camera = cam
    cam_data.clip_end = 5000
    cam_data.clip_start = 0.05
    bs.setup_render(res)
    return cam


def frame_persp(cam, objs, d, res, lens=50, margin=1.04, target=None):
    d = Vector(d).normalized()
    lo, hi = bs.bounds(objs)
    center = target if target is not None else (lo + hi) / 2
    cam.data.type = "PERSP"
    cam.data.lens = lens
    th = 36 / 2 / lens
    tv = th / (res[0] / res[1])
    right = d.cross(Vector((0, 0, 1))).normalized()
    up = right.cross(d).normalized()
    dist = 0.0
    for x in (lo.x, hi.x):
        for y in (lo.y, hi.y):
            for z in (lo.z, hi.z):
                rel = Vector((x, y, z)) - center
                depth = rel.dot(d)
                dist = max(dist, depth + abs(rel.dot(right)) / th, depth + abs(rel.dot(up)) / tv)
    cam.location = center + d * dist * margin
    cam.rotation_euler = (-d).to_track_quat("-Z", "Y").to_euler()


def frame_ortho(cam, objs, view, res):
    lo, hi = bs.bounds(objs)
    c, size = (lo + hi) / 2, hi - lo
    cam.data.type = "ORTHO"
    aspect = res[0] / res[1]
    if view == "bottom":
        cam.rotation_euler = (math.pi, 0, 0)  # looking up (+Z), image up = -Y (nose)
        w, h = size.x, size.y
        cam.location = c + Vector((0, 0, -(size.z + 50)))
    elif view == "top":
        cam.rotation_euler = (0, 0, math.pi)
        w, h = size.x, size.y
        cam.location = c + Vector((0, 0, size.z + 50))
    else:  # side: camera on +X, nose (-Y) to the right
        cam.rotation_euler = (math.pi / 2, 0, math.pi / 2)
        w, h = size.y, size.z
        cam.location = c + Vector((size.x + 50, 0, 0))
    cam.data.ortho_scale = max(w, h * aspect) * 1.12


def render(name, world=(0.42, 0.47, 0.53)):
    sc = bpy.context.scene
    sc.world.color = world
    sc.render.filepath = os.path.join(OUT, name + ".png")
    bpy.ops.render.render(write_still=True)
    print("rendered", name)


def ground(size=4000.0, z=0.0, col=(0.36, 0.5, 0.3, 1)):
    me = bpy.data.meshes.new("_ground")
    me.from_pydata([(-size, -size, z), (size, -size, z), (size, size, z), (-size, size, z)], [], [(0, 1, 2, 3)])
    gm = bpy.data.materials.new("_ground")
    gm.diffuse_color = col
    me.materials.append(gm)
    g = bpy.data.objects.new("_ground", me)
    bpy.context.scene.collection.objects.link(g)
    return g


def sky():
    return (0.47, 0.62, 0.82)


def main():
    res = (900, 600)
    # --- mothership alone --------------------------------------------------------------------------------
    objs = place("mothership", reset=True)
    cam = camera(res)
    frame_persp(cam, objs, (0.6, -1.0, -0.5), res, lens=35, margin=0.97)
    render("mothership_belly", sky())
    frame_persp(cam, objs, (-0.9, 0.7, 0.55), res, lens=42)
    render("mothership_top34")
    for v in ("bottom", "top", "side"):
        frame_ortho(cam, objs, v, res)
        render("mothership_" + v)

    # --- meteor rock alone ---------------------------------------------------------------------------------
    objs = place("meteor_rock", reset=True)
    cam = camera((640, 480))
    frame_persp(cam, objs, (0.55, -0.65, -0.55), (640, 480))  # from the ground as it comes down nose first
    render("meteor_rock_below", (0.05, 0.06, 0.09))
    frame_persp(cam, objs, (0.3, -1.0, 0.25), (640, 480))  # head-on: the leading face with most magma
    render("meteor_rock_lead", (0.05, 0.06, 0.09))

    # --- giants at render scale next to a jet and a player ------------------------------------------------
    bpy.ops.wm.read_factory_settings(use_empty=True)
    big = place("mothership", loc=(0, 0, 45), scale=RENDER_SCALE["mothership"], yaw_deg=-25)
    rock = place("meteor_rock", loc=(-62, 10, 11), scale=RENDER_SCALE["meteor_rock"], yaw_deg=35)
    jet = append_blend(os.path.join(HERE, "blend", "faucon.blend"), (-4, -36, 24), yaw_deg=-25)
    man = player((6, -52, 0))
    ground()
    cam = camera(res)
    frame_persp(cam, big + rock + jet + man, (0.42, -1.0, 0.1), res, lens=28, margin=0.92)
    render("v5_lineup_scale", sky())
    # ground point of view: a player under the mothership, looking up at its belly
    cam.data.type = "PERSP"
    cam.data.lens = 20
    cam.location = Vector((14, -66, 1.7))
    look = Vector((0, 0, 40)) - cam.location
    cam.rotation_euler = look.to_track_quat("-Z", "Y").to_euler()
    render("v5_ground_pov", sky())

    # --- small models 1:1 next to the player -------------------------------------------------------------
    bpy.ops.wm.read_factory_settings(use_empty=True)
    small = []
    small += place("cruise_missile", loc=(0, 0, 0.6), reset=False)
    small += place("mirv_missile", loc=(-5, 0, 3.5), pitch_deg=-90)  # standing on its tail, nose up
    small += place("mirv_warhead", loc=(4, -2, 0.4))
    small += place("jupiter_station", loc=(10, 3, 3.6), yaw_deg=180)
    small += player((-2.2, -2.5, 0))
    g = ground(col=(0.55, 0.58, 0.55, 1))
    cam = camera(res)
    frame_persp(cam, small, (0.6, -1.0, 0.4), res, lens=40, margin=1.0)
    render("v5_lineup_small")
    print("SKYFORCE_OK preview_v5")


if __name__ == "__main__":
    main()
