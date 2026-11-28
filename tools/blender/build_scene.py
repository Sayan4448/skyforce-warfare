"""Builds a SkyForce model in Blender from its resolved layout, renders previews, saves the .blend
and exports the .bbmodel through export_bbmodel.py.

blender -b --factory-startup --python build_scene.py -- <layout.json> <texture.png> <preview_dir> <out.blend> <out.bbmodel>
"""
import json
import math
import os
import sys

import bpy
from mathutils import Matrix, Vector

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import export_bbmodel  # noqa: E402

PX = 16.0
FACE_NAMES = ["north", "east", "south", "west", "up", "down"]
FACE_CORNERS = {"north": [3, 6, 4, 1], "east": [2, 3, 1, 0], "south": [7, 2, 0, 5],
                "west": [6, 7, 5, 4], "up": [5, 0, 1, 4], "down": [6, 3, 2, 7]}
C = Matrix(((1, 0, 0), (0, 0, -1), (0, 1, 0)))


def ia2bl(p):
    return Vector((p[0] / PX, -p[2] / PX, p[1] / PX))


def ia_euler_to_bl(rot_deg):
    rx, ry, rz = (math.radians(a) for a in rot_deg)
    r_ia = Matrix.Rotation(rz, 3, "Z") @ Matrix.Rotation(ry, 3, "Y") @ Matrix.Rotation(rx, 3, "X")
    return C @ r_ia @ C.inverted()


def make_material(mid, png):
    img = bpy.data.images.load(png)
    img.alpha_mode = "NONE"  # IA renders cutout: any texel with alpha > 0.1 is opaque
    mat = bpy.data.materials.new(mid)
    if bpy.app.version < (5, 0, 0):
        mat.use_nodes = True  # always on (and deprecated) from Blender 5.0
    nt = mat.node_tree
    bsdf = next(n for n in nt.nodes if n.type == "BSDF_PRINCIPLED")
    tex = nt.nodes.new("ShaderNodeTexImage")
    tex.image = img
    tex.interpolation = "Closest"
    nt.links.new(tex.outputs["Color"], bsdf.inputs["Base Color"])
    for key, val in (("Roughness", 0.85), ("Specular IOR Level", 0.1)):
        if key in bsdf.inputs:
            bsdf.inputs[key].default_value = val
    nt.nodes.active = tex
    return mat


def make_glass_material(mid, png):
    """V3: glass_* elements are drawn translucent in game (entityTranslucent): same texture, alpha blended."""
    img = bpy.data.images.load(png, check_existing=False)
    img.alpha_mode = "STRAIGHT"
    mat = bpy.data.materials.new(mid + "_glass")
    if bpy.app.version < (5, 0, 0):
        mat.use_nodes = True
    nt = mat.node_tree
    bsdf = next(n for n in nt.nodes if n.type == "BSDF_PRINCIPLED")
    tex = nt.nodes.new("ShaderNodeTexImage")
    tex.image = img
    tex.interpolation = "Closest"
    nt.links.new(tex.outputs["Color"], bsdf.inputs["Base Color"])
    nt.links.new(tex.outputs["Alpha"], bsdf.inputs["Alpha"])
    for prop, val in (("surface_render_method", "BLENDED"), ("blend_method", "BLEND")):
        try:
            setattr(mat, prop, val)
        except (AttributeError, TypeError):
            pass
    # Workbench (preview renders) blends with the material's viewport alpha, not the texel alpha: use the
    # average glass texel alpha (~0.3) so previews match the in-game translucency
    mat.diffuse_color = (1.0, 1.0, 1.0, 0.32)
    nt.nodes.active = tex
    return mat


def build_element(el, W, H, mat, index):
    origin = ia2bl(el["origin"])
    corners = [ia2bl(p) - origin for p in el["corners"]]
    verts, remap = [], {}
    for k, p in enumerate(corners):
        for vi, q in enumerate(verts):
            if (p - q).length < 1e-6:
                remap[k] = vi
                break
        else:
            remap[k] = len(verts)
            verts.append(p)
    faces, uvs, fids = [], [], []
    for fname, role_uv in el["faces"].items():  # per-corner texel coords: BL, BR, TR, TL
        idx, fuv = [], []
        for role, ck in enumerate(FACE_CORNERS[fname]):
            vi = remap[ck]
            if idx and idx[-1] == vi:
                continue
            idx.append(vi)
            fuv.append(role_uv[role])
        if len(idx) > 1 and idx[0] == idx[-1]:
            idx.pop()
            fuv.pop()
        if len(set(idx)) < 3:
            continue
        faces.append(idx)
        uvs.append(fuv)
        fids.append(FACE_NAMES.index(fname))
    me = bpy.data.meshes.new(el["name"])
    me.from_pydata([tuple(v) for v in verts], [], faces)
    uvl = me.uv_layers.new(name="UVMap")
    attr = me.attributes.new("sf_face", "INT", "FACE")
    for pi, poly in enumerate(me.polygons):
        attr.data[pi].value = fids[pi]
        for k, li in enumerate(poly.loop_indices):
            u, v = uvs[pi][k]
            uvl.data[li].uv = (u / W, 1.0 - v / H)
    me.materials.append(mat)
    me.validate()
    obj = bpy.data.objects.new(el["name"], me)
    obj["sf_kind"] = el["kind"]
    obj["sf_name"] = el["name"]
    obj["sf_index"] = index
    obj["sf_mat"] = el["mat"]
    bpy.context.scene.collection.objects.link(obj)
    return obj, Matrix.Translation(origin) @ ia_euler_to_bl(el["rot"]).to_4x4()


def build(layout, png, offset=None, reset=True):
    """offset (IA px) places the whole model elsewhere: used by preview_loadout.py."""
    if reset:
        bpy.ops.wm.read_factory_settings(use_empty=True)
    base = Matrix.Translation(ia2bl(offset)) if offset else Matrix.Identity(4)
    W, H = layout["texture"]["width"], layout["texture"]["height"]
    mat = make_material(layout["id"], png)
    els = {e["name"]: e for e in layout["elements"]}
    hidden = set(layout.get("preview_hide", []))
    objs = []

    def place(node, parent, parent_world, index, hide):
        if "elem" in node:
            obj, world = build_element(els[node["elem"]], W, H, mat, index)
        else:
            obj = bpy.data.objects.new(node["name"], None)
            obj.empty_display_type = "PLAIN_AXES"
            obj.empty_display_size = 0.15
            obj["sf_group"] = True
            obj["sf_name"] = node["name"]
            obj["sf_index"] = index
            world = Matrix.Translation(ia2bl(node["pivot"]))
            bpy.context.scene.collection.objects.link(obj)
            hide = hide or node["name"] in hidden
        world = base @ world
        # explicit matrices: Blender's matrix_world is stale until the depsgraph updates
        obj.parent = parent
        obj.matrix_parent_inverse = Matrix.Identity(4)
        obj.matrix_basis = parent_world.inverted() @ world
        obj.hide_render = hide
        if "sf_kind" in obj and not hide:
            objs.append(obj)
        for i, c in enumerate(node.get("children", [])):
            place(c, obj, world, i, hide)

    for i, n in enumerate(layout["tree"]):
        place(n, None, Matrix.Identity(4), i, False)
    glass = [o for o in objs if str(o.get("sf_name", "")).startswith("glass")]
    if glass:
        gmat = make_glass_material(layout["id"], png)
        for o in glass:
            o.data.materials[0] = gmat
    bpy.context.view_layer.update()
    return objs


def bounds(objs):
    lo = Vector((1e9, 1e9, 1e9))
    hi = -lo
    for o in objs:
        for c in o.bound_box:
            w = o.matrix_world @ Vector(c)
            lo = Vector(map(min, lo, w))
            hi = Vector(map(max, hi, w))
    return lo, hi


def setup_render(res):
    sc = bpy.context.scene
    sc.render.engine = "BLENDER_WORKBENCH"
    sc.render.resolution_x, sc.render.resolution_y = res
    sc.render.film_transparent = False
    sc.render.image_settings.file_format = "PNG"
    sh = sc.display.shading
    sh.light = "STUDIO"
    sh.color_type = "TEXTURE"
    sh.show_shadows = True
    sh.shadow_intensity = 0.35
    sh.show_cavity = True
    sh.cavity_type = "WORLD"
    sh.cavity_ridge_factor = 0.6
    sh.cavity_valley_factor = 0.6
    sc.display.light_direction = (-0.45, 0.35, 0.82)
    if sc.world is None:
        sc.world = bpy.data.worlds.new("World")
    sc.world.color = (0.42, 0.47, 0.53)
    sc.display_settings.display_device = "sRGB"
    sc.view_settings.view_transform = "Standard"


def add_ground(lo, hi):
    me = bpy.data.meshes.new("_ground")
    s = 2000.0
    me.from_pydata([(-s, -s, 0), (s, -s, 0), (s, s, 0), (-s, s, 0)], [], [(0, 1, 2, 3)])
    gm = bpy.data.materials.new("_ground")
    gm.diffuse_color = (0.58, 0.62, 0.58, 1)
    me.materials.append(gm)
    g = bpy.data.objects.new("_preview_ground", me)
    g.location.z = min(lo.z, 0.0) - 0.002
    bpy.context.scene.collection.objects.link(g)
    return g


def render_views(mid, objs, out_dir, kind, only=None):
    # thin whips (antennas, pitot) would only shrink the framing
    framed = [o for o in objs if not any(k in o.name for k in ("antenna", "pitot"))] or objs
    lo, hi = bounds(framed)
    center = (lo + hi) / 2
    alo, ahi = bounds(objs)
    acenter, size = (alo + ahi) / 2, ahi - alo  # ortho views show everything
    radius = size.length / 2
    ground = add_ground(alo, ahi) if kind == "vehicle" else None
    cam_data = bpy.data.cameras.new("cam")
    cam = bpy.data.objects.new("cam", cam_data)
    bpy.context.scene.collection.objects.link(cam)
    bpy.context.scene.camera = cam
    res = (800, 600) if kind == "vehicle" else (480, 360)
    aspect = res[0] / res[1]
    views = {
        "front34": Vector((1.25, -0.95, 0.68)),
        "rear34": Vector((-1.0, 1.3, 0.62)),
        "side": Vector((-1.0, 0.0, 0.0)),
        "top": Vector((0.0, 0.0, 1.0)),
    }
    if kind != "vehicle":  # small parts: two 3/4 views are enough
        only = only or ("front34", "rear34")
    if only:
        views = {k: views[k] for k in only}
    out = []
    for name, d in views.items():
        d = d.normalized()
        if name in ("side", "top"):
            cam_data.type = "ORTHO"
            if name == "side":
                w, h = size.y, size.z
                cam.rotation_euler = (math.pi / 2, 0, -math.pi / 2)
            else:
                w, h = size.x, size.y
                cam.rotation_euler = (0, 0, math.pi)
            cam_data.ortho_scale = max(w, h * aspect) * 1.18
            cam.location = acenter + d * (radius * 4 + 2)
            if ground:
                ground.hide_render = name == "side"
        else:
            cam_data.type = "PERSP"
            cam_data.lens = 50
            th = 36 / 2 / 50          # tan(horizontal fov / 2)
            tv = th / aspect          # tan(vertical fov / 2)
            right = d.cross(Vector((0, 0, 1))).normalized()
            up = right.cross(d).normalized()
            dist = 0.0
            for x in (lo.x, hi.x):
                for y in (lo.y, hi.y):
                    for z in (lo.z, hi.z):
                        rel = Vector((x, y, z)) - center
                        depth = rel.dot(d)
                        dist = max(dist, depth + abs(rel.dot(right)) / th, depth + abs(rel.dot(up)) / tv)
            cam.location = center + d * dist * 1.02
            cam.rotation_euler = (-d).to_track_quat("-Z", "Y").to_euler()
            if ground:
                ground.hide_render = False
        cam_data.clip_end = 1000
        path = os.path.join(out_dir, f"{mid}_{name}.png")
        bpy.context.scene.render.filepath = path
        setup_render(res)
        bpy.ops.render.render(write_still=True)
        out.append(path)
    # keep the .blend clean for editing: drop preview-only objects
    for o in (ground, cam):
        if o:
            bpy.data.objects.remove(o)
    return out


def main():
    argv = sys.argv[sys.argv.index("--") + 1:]
    layout_path, png, preview_dir, blend_out, bbmodel_out = [a if a == "-" else os.path.abspath(a) for a in argv[:5]]
    with open(layout_path) as f:
        layout = json.load(f)
    objs = build(layout, png)
    os.makedirs(preview_dir, exist_ok=True)
    if preview_dir != "-":
        render_views(layout["id"], objs, preview_dir, layout.get("kind", "vehicle"))
    n = export_bbmodel.export(bbmodel_out, layout["id"], layout["texture"]["name"], png)
    if blend_out != "-":
        os.makedirs(os.path.dirname(blend_out), exist_ok=True)
        bpy.context.preferences.filepaths.save_version = 0  # no .blend1 backups
        bpy.ops.wm.save_as_mainfile(filepath=blend_out, compress=True, relative_remap=True)
    print(f"SKYFORCE_OK {layout['id']} elements={n}")


if __name__ == "__main__":
    main()
