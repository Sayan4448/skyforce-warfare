"""Preview: aircraft with a stand-in seated player at each JSON seat (V3 "on est trop grand" check), plus
the first-person view from the pilot's eye. Run after paint.py:
blender -b --factory-startup --python tools/blender/preview_cockpit.py -- [id ...]
Writes docs/previews/<id>_pilot_{front34,side,close}.png and <id>_pov.png.

Stand-in player = vanilla PlayerModel boxes at scale 0.9375, riding pose (legs -81 deg pitch / +-18 deg yaw,
arms -36 deg), feet at seat.y - 0.35 (Player.getMyRidingOffset), so eyes are at seat.y + 1.27.
"""
import math
import json
import os
import sys

import bpy
from mathutils import Matrix, Vector

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import build_scene as bs  # noqa: E402
from scales import scale_of  # noqa: E402

REPO = os.path.dirname(os.path.dirname(HERE))
TEX = os.path.join(REPO, "src", "main", "resources", "assets", "skyforce", "textures", "entity")
PREV = os.path.join(REPO, "docs", "previews")

# JSON passenger positions in V1/V2 blocks (scaled by the model scale); the Frelon is designed at size 1
SEATS = {
    "faucon": [(0.0, 0.75, 1.3)],
    "gerfaut": [(0.0, 0.8, 1.8)],
    "marteau": [(0.0, 1.1, 2.0)],
    "corbeau": [(0.0, 0.55, 1.0)],
    "frelon": [(0.0, 1.3, 0.8), (0.0, 0.9, 2.2)],  # pilot (rear, high), gunner (front, low)
}
K = 0.9375 / 16.0  # player model px -> blocks
SKIN = {"skin": (0.78, 0.6, 0.43), "hair": (0.23, 0.16, 0.1), "shirt": (0.0, 0.62, 0.62),
        "pants": (0.24, 0.24, 0.6), "shoe": (0.3, 0.3, 0.3), "eye": (0.2, 0.3, 0.8)}


def rot_x(a):
    c, s = math.cos(a), math.sin(a)
    return Matrix(((1, 0, 0), (0, c, -s), (0, s, c)))


def rot_y(a):
    c, s = math.cos(a), math.sin(a)
    return Matrix(((c, 0, s), (0, 1, 0), (-s, 0, c)))


def flat_mat(name, rgb):
    m = bpy.data.materials.get(name) or bpy.data.materials.new(name)
    m.diffuse_color = (*rgb, 1)
    bsdf = next((n for n in m.node_tree.nodes if n.type == "BSDF_PRINCIPLED"), None) if m.node_tree else None
    if bsdf:
        bsdf.inputs["Base Color"].default_value = (*rgb, 1)
    return m


def part(name, pivot, lo, hi, rot, color):
    """Box lo..hi (player px, relative to pivot), rotated by rot (IA axes) about pivot (IA blocks)."""
    pts = []
    for x in (lo[0], hi[0]):
        for y in (lo[1], hi[1]):
            for z in (lo[2], hi[2]):
                p = rot @ Vector((x * K, y * K, z * K)) + Vector(pivot)
                pts.append(bs.ia2bl((p.x * 16, p.y * 16, p.z * 16)))
    faces = [(0, 1, 3, 2), (4, 6, 7, 5), (0, 4, 5, 1), (2, 3, 7, 6), (0, 2, 6, 4), (1, 5, 7, 3)]
    me = bpy.data.meshes.new(name)
    me.from_pydata([tuple(p) for p in pts], [], faces)
    me.materials.append(flat_mat("_pl_" + color, SKIN[color]))
    o = bpy.data.objects.new(name, me)
    o["sf_kind"] = "player"
    bpy.context.scene.collection.objects.link(o)
    return o


def player(seat, tag):
    """Seated stand-in. IA axes: +Z forward, +X = left. Returns the objects."""
    fx, fy, fz = seat[0], seat[1] - 0.35, seat[2]  # feet reference
    I = Matrix.Identity(3)
    objs = []
    # head 8x8x8 over the 12 px body over 12 px legs (y up from the feet, in player px)
    head = (fx, fy + 24 * K, fz)
    objs.append(part(tag + "head", head, (-4, 0, -4), (4, 8, 4), I, "skin"))
    objs.append(part(tag + "hair", head, (-4.2, 6, -4.2), (4.2, 8.3, 4.2), I, "hair"))
    objs.append(part(tag + "eyes", head, (-3, 3, 4), (3, 4, 4.15), I, "eye"))
    objs.append(part(tag + "body", (fx, fy + 12 * K, fz), (-4, 0, -2), (4, 12, 2), I, "shirt"))
    for side in (1, -1):  # +1 = left (+X)
        arm = rot_x(math.radians(-36))  # forward: the hanging arm swings toward +Z
        sh = (fx + side * 5 * K, fy + 22 * K, fz)
        objs.append(part(f"{tag}arm{side}", sh, (side * 1 - 2, -10, -2), (side * 1 + 2, 2, 2), arm, "shirt"))
        objs.append(part(f"{tag}hand{side}", sh, (side * 1 - 2.05, -10.05, -2.05), (side * 1 + 2.05, -6, 2.05), arm,
                         "skin"))
        leg = rot_y(math.radians(side * 18)) @ rot_x(math.radians(-81))
        hip = (fx + side * 1.9 * K, fy + 12 * K, fz)
        objs.append(part(f"{tag}leg{side}", hip, (-2, -12, -2), (2, 0, 2), leg, "pants"))
        objs.append(part(f"{tag}shoe{side}", hip, (-2.05, -12.05, -2.05), (2.05, -9, 2.05), leg, "shoe"))
    return objs


def camera(name, loc, target, lens=None, fov_v=None, res=(800, 600)):
    cd = bpy.data.cameras.new(name)
    cam = bpy.data.objects.new(name, cd)
    bpy.context.scene.collection.objects.link(cam)
    cam.location = loc
    d = (Vector(target) - Vector(loc)).normalized()
    cam.rotation_euler = d.to_track_quat("-Z", "Y").to_euler()
    if fov_v:
        cd.sensor_fit = "VERTICAL"
        cd.angle_y = math.radians(fov_v)
    else:
        cd.lens = lens or 50
    cd.clip_start = 0.02
    cd.clip_end = 1000
    return cam


def shoot(cam, path, res):
    sc = bpy.context.scene
    sc.camera = cam
    sc.render.filepath = path
    bs.setup_render(res)
    bpy.ops.render.render(write_still=True)


def main(ids):
    for mid in ids:
        with open(os.path.join(HERE, "..", "build", mid + ".json")) as f:
            layout = json.load(f)
        objs = bs.build(layout, os.path.join(TEX, mid + ".png"))
        s = scale_of(mid)
        seats = [tuple(c * s for c in p) for p in SEATS[mid]]
        people = []
        for k, seat in enumerate(seats):
            people += player(seat, f"_p{k}_")
        # whole aircraft with its crew (3/4 front, side), framed like the other previews
        bs.render_views(f"{mid}_pilot", objs + people, PREV, "vehicle", only=("front34", "side"))
        lo, hi = bs.bounds(objs)
        bs.add_ground(lo, hi)
        # close-up on the (first) pilot's cockpit from the front-left, slightly above
        sx, sy, sz = seats[0]
        head = bs.ia2bl((sx * 16, (sy + 1.0) * 16, sz * 16))
        cam = camera("cam_close", head + Vector((2.6, -2.9, 1.25)), head, lens=50)
        shoot(cam, os.path.join(PREV, f"{mid}_pilot_close.png"), (800, 600))
        bpy.data.objects.remove(cam)
        # first-person view of each seat: eye at seat.y + 1.27, vanilla FOV 70 (vertical), own body hidden
        for k, (sx, sy, sz) in enumerate(seats):
            for o in people:
                o.hide_render = o.name.startswith(f"_p{k}_")
            eye = bs.ia2bl((sx * 16, (sy + 1.27) * 16, sz * 16))
            ahead = bs.ia2bl((sx * 16, (sy + 1.27) * 16, (sz + 10) * 16))
            cam = camera("cam_pov", eye, ahead, fov_v=70)
            suffix = "" if k == 0 else f"_{k + 1}"
            shoot(cam, os.path.join(PREV, f"{mid}_pov{suffix}.png"), (854, 480))
            bpy.data.objects.remove(cam)
            for o in people:
                o.hide_render = False
        print(f"SKYFORCE_OK {mid}_pilot")


if __name__ == "__main__":
    argv = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
    main(argv or list(SEATS))
