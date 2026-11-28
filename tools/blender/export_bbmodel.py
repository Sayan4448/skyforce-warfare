"""Blender -> Immersive Aircraft .bbmodel exporter (Blockbench "free" format).

Reads the SkyForce scene convention written by build_scene.py:
  * empties with custom prop sf_group = group (pivot = empty location),
  * meshes with sf_kind = "cube" | "mesh" (UV layer + int face attribute sf_face 0..5),
  * sf_index orders siblings, sf_name holds the exact part name.
Blender axes (nose -Y, up +Z, metres = blocks) map to IA pixels as bb = (x, z, -y) * 16.

Standalone: blender -b model.blend --python export_bbmodel.py -- out.bbmodel texture.png
"""
import base64
import json
import os
import struct
import sys
import uuid

import bpy
from mathutils import Matrix

PX = 16.0
FACE_NAMES = ["north", "east", "south", "west", "up", "down"]
# Texture axes per face in IA space: (u axis = image right, v axis = image down). See BBCube.
FACE_AXES = {
    "north": ((-1, 0, 0), (0, -1, 0)), "east": ((0, 0, -1), (0, -1, 0)),
    "south": ((1, 0, 0), (0, -1, 0)), "west": ((0, 0, 1), (0, -1, 0)),
    "up": ((1, 0, 0), (0, 0, 1)), "down": ((1, 0, 0), (0, 0, -1)),
}
C = Matrix(((1, 0, 0), (0, 0, -1), (0, 1, 0)))  # IA -> Blender basis


def bl2ia(v):
    return (v[0] * PX, v[2] * PX, -v[1] * PX)


def r4(v):
    return round(float(v), 4) + 0.0


def uid(model_id, kind, name):
    return str(uuid.uuid5(uuid.NAMESPACE_URL, f"skyforce/{model_id}/{kind}/{name}"))


def sf_children(parent):
    objs = [o for o in bpy.data.objects if o.parent == parent and ("sf_group" in o or "sf_kind" in o)]
    return sorted(objs, key=lambda o: o.get("sf_index", 0))


def ia_rotation_deg(obj):
    r_bl = obj.matrix_world.to_3x3().normalized()
    r_ia = C.inverted() @ r_bl @ C
    e = r_ia.to_euler("XYZ")  # R = Rz * Ry * Rx, same order as IA's Quaternionf.rotationZYX
    return [r4(e.x * 57.29577951308232), r4(e.y * 57.29577951308232), r4(e.z * 57.29577951308232)]


def export_cube(obj, model_id, W, H):
    me = obj.data
    origin = bl2ia(obj.matrix_world.translation)
    loc_ia = [bl2ia(v.co) for v in me.vertices]  # unrotated, relative to origin
    frm = [r4(min(p[k] for p in loc_ia) + origin[k]) for k in range(3)]
    to = [r4(max(p[k] for p in loc_ia) + origin[k]) for k in range(3)]
    uvl = me.uv_layers.active.data
    fattr = me.attributes["sf_face"].data
    faces = {f: {"uv": [0, 0, 0, 0], "texture": None} for f in FACE_NAMES}
    for poly in me.polygons:
        fname = FACE_NAMES[fattr[poly.index].value]
        ua, va = FACE_AXES[fname]
        pts = []
        for li in poly.loop_indices:
            p = loc_ia[me.loops[li].vertex_index]
            uv = uvl[li].uv
            pts.append((sum(a * b for a, b in zip(p, ua)), sum(a * b for a, b in zip(p, va)), uv[0] * W, (1 - uv[1]) * H))
        amin, amax = min(p[0] for p in pts), max(p[0] for p in pts)
        bmin, bmax = min(p[1] for p in pts), max(p[1] for p in pts)

        def avg(sel, idx):
            vals = [p[idx] for p in pts if sel(p)]
            return sum(vals) / len(vals)

        u1 = avg(lambda p: abs(p[0] - amin) < 1e-3, 2)
        u2 = avg(lambda p: abs(p[0] - amax) < 1e-3, 2)
        v1 = avg(lambda p: abs(p[1] - bmin) < 1e-3, 3)
        v2 = avg(lambda p: abs(p[1] - bmax) < 1e-3, 3)
        faces[fname] = {"uv": [r4(u1), r4(v1), r4(u2), r4(v2)], "texture": 0}
    el = {
        "name": obj["sf_name"], "type": "cube", "uuid": uid(model_id, "cube", obj["sf_name"]),
        "box_uv": False, "rescale": False, "locked": False, "render_order": "default",
        "from": frm, "to": to, "autouv": 0, "color": 0, "origin": [r4(c) for c in origin],
        "faces": faces,
    }
    rot = ia_rotation_deg(obj)
    if any(abs(a) > 1e-4 for a in rot):
        el["rotation"] = rot
    return el


def export_mesh(obj, model_id, W, H):
    me = obj.data
    origin = bl2ia(obj.matrix_world.translation)
    rot = obj.matrix_world.to_3x3().normalized()
    verts = {}
    for v in me.vertices:
        p = bl2ia(rot @ v.co)  # meshes keep rotation baked; their origin is only a pivot
        verts[f"v{v.index}"] = [r4(c) for c in p]
    uvl = me.uv_layers.active.data
    faces = {}
    for poly in me.polygons:
        keys = [f"v{me.loops[li].vertex_index}" for li in poly.loop_indices]
        uv = {f"v{me.loops[li].vertex_index}": [r4(uvl[li].uv[0] * W), r4((1 - uvl[li].uv[1]) * H)]
              for li in poly.loop_indices}
        if len(keys) == 3:
            keys.append(keys[2])  # IA accepts triangles as degenerate quads [a, b, c, c]
        elif len(keys) != 4:
            raise ValueError(f"{obj.name}: n-gon with {len(keys)} vertices")
        faces[f"f{poly.index}"] = {"vertices": keys, "uv": uv, "texture": 0}
    return {
        "name": obj["sf_name"], "type": "mesh", "uuid": uid(model_id, "mesh", obj["sf_name"]),
        "color": 0, "origin": [r4(c) for c in origin], "rotation": [0, 0, 0], "export": True,
        "visibility": True, "locked": False, "render_order": "default", "vertices": verts, "faces": faces,
    }


def export(path, model_id, tex_name, png_path):
    with open(png_path, "rb") as f:
        png = f.read()
    W, H = struct.unpack(">II", png[16:24])  # PNG IHDR width/height

    elements = []

    def node(obj):
        if "sf_kind" in obj:
            el = export_cube(obj, model_id, W, H) if obj["sf_kind"] == "cube" else export_mesh(obj, model_id, W, H)
            elements.append(el)
            return el["uuid"]
        return {
            "name": obj["sf_name"], "origin": [r4(c) for c in bl2ia(obj.matrix_world.translation)],
            "rotation": [0, 0, 0], "color": 0, "uuid": uid(model_id, "group", obj["sf_name"]),
            "export": True, "mirror_uv": False, "isOpen": False, "locked": False, "visibility": True,
            "autouv": 0, "children": [node(c) for c in sf_children(obj)],
        }

    outliner = [node(o) for o in sf_children(None)]
    data = {
        "meta": {"format_version": "4.9", "model_format": "free", "box_uv": False},
        "name": model_id, "model_identifier": "", "visible_box": [1, 1, 0],
        "variable_placeholders": "", "variable_placeholder_buttons": [], "timeline_setups": [],
        "unhandled_root_fields": {},
        "resolution": {"width": W, "height": H},
        "elements": elements, "outliner": outliner,
        "textures": [{
            "path": "", "name": tex_name, "folder": "", "namespace": "", "id": "0",
            "width": W, "height": H, "uv_width": W, "uv_height": H, "particle": False,
            "use_as_default": False, "layers_enabled": False, "sync_to_project": "",
            "render_mode": "default", "render_sides": "auto", "frame_time": 1, "frame_order_type": "loop",
            "frame_order": "", "frame_interpolate": False, "visible": True, "internal": True, "saved": False,
            "uuid": uid(model_id, "texture", tex_name), "relative_path": "../textures/entity/" + tex_name,
            "source": "data:image/png;base64," + base64.b64encode(png).decode("ascii"),
        }],
    }
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", newline="\n") as f:
        json.dump(data, f, indent=1)
    return len(elements)


if __name__ == "__main__" and "--" in sys.argv:
    out, png = sys.argv[sys.argv.index("--") + 1:][:2]
    mid = os.path.splitext(os.path.basename(out))[0]
    print("exported", export(out, mid, mid + ".png", png), "elements to", out)
