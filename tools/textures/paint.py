"""Spec -> UV atlas + painted pixel-art texture + resolved layout JSON (consumed by Blender).

Usage: python tools/textures/paint.py [model_id ...]   (default: every model in tools/blender/specs)
Writes src/main/resources/assets/skyforce/textures/entity/<id>.png and tools/build/<id>.json.
"""
import importlib
import json
import math
import os
import sys

import numpy as np
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
TOOLS = os.path.dirname(HERE)
REPO = os.path.dirname(TOOLS)
sys.path[:0] = [HERE, os.path.join(TOOLS, "blender")]

import sfspec  # noqa: E402
import materials  # noqa: E402
import decals  # noqa: E402

TEX_DIR = os.path.join(REPO, "src", "main", "resources", "assets", "skyforce", "textures", "entity")
BUILD = os.path.join(TOOLS, "build")
SPEC_MODULES = ["faucon", "rhino", "mule", "weapons", "projectiles", "satellite",
                "gerfaut", "marteau", "corbeau", "hydre", "taureau", "weapons_v2", "projectiles_v2",
                "frelon", "bombs_v4"]
GUTTER = 1


def sub(a, b):
    return (a[0] - b[0], a[1] - b[1], a[2] - b[2])


def dist(a, b):
    return math.sqrt(sum((x - y) ** 2 for x, y in zip(a, b)))


def cross(a, b):
    return (a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])


def norm(v):
    l = math.sqrt(sum(c * c for c in v))
    return tuple(c / l for c in v) if l > 1e-9 else (0.0, 0.0, 0.0)


def dot(a, b):
    return sum(x * y for x, y in zip(a, b))


# Conventional texture axes per face (u = image right, v = image down), from IA's BBCube.
FACE_AXES = {
    "north": ((-1, 0, 0), (0, -1, 0)), "east": ((0, 0, -1), (0, -1, 0)),
    "south": ((1, 0, 0), (0, -1, 0)), "west": ((0, 0, 1), (0, -1, 0)),
    "up": ((1, 0, 0), (0, 0, 1)), "down": ((1, 0, 0), (0, 0, -1)),
}


class FaceGeom:
    """Planar projection of a face: texel (a, b) <-> world point O + a*u + b*v, 1 texel = 1 world px."""
    __slots__ = ("n", "u", "v", "O", "wext", "hext", "corner_ab", "poly")


def face_geom(elem, face):
    corners = [elem.corners[k] for k in sfspec.FACE_CORNERS[face]]  # BL, BR, TR, TL
    uniq = []
    for p in corners:
        if all(dist(p, q) > 1e-4 for q in uniq):
            uniq.append(p)
    if len(uniq) < 3:
        return None
    n = norm(cross(sub(uniq[1], uniq[0]), sub(uniq[2], uniq[0])))
    if n == (0.0, 0.0, 0.0) or dot(n, sfspec.FACE_NORMALS[face]) < 0.2:
        return None
    ua = FACE_AXES[face][0]
    u = norm(sub(ua, tuple(c * dot(ua, n) for c in n)))
    v = cross(u, n)  # image down; u x v = -n (texture seen from outside, unmirrored)
    ab = [(dot(c, u), dot(c, v)) for c in corners]
    amin, bmin = min(a for a, _ in ab), min(b for _, b in ab)
    g = FaceGeom()
    g.n, g.u, g.v = n, u, v
    c0, (a0, b0) = corners[0], ab[0]
    g.O = tuple(c0[k] + (amin - a0) * u[k] + (bmin - b0) * v[k] for k in range(3))
    g.corner_ab = [(a - amin, b - bmin) for a, b in ab]
    g.wext = max(a for a, _ in g.corner_ab)
    g.hext = max(b for _, b in g.corner_ab)
    poly = []
    for p in g.corner_ab:
        if not poly or abs(p[0] - poly[-1][0]) + abs(p[1] - poly[-1][1]) > 1e-4:
            poly.append(p)
    if len(poly) > 1 and abs(poly[0][0] - poly[-1][0]) + abs(poly[0][1] - poly[-1][1]) < 1e-4:
        poly.pop()
    g.poly = poly
    return g


def edge_info(poly, x, y):
    """Distance (px) from (x, y) to the nearest polygon edge, and +1/-1 if that edge faces
    top-left / bottom-right (pixel-art bevel)."""
    cx = sum(p[0] for p in poly) / len(poly)
    cy = sum(p[1] for p in poly) / len(poly)
    best, sign = 1e9, 0
    for k in range(len(poly)):
        (x1, y1), (x2, y2) = poly[k], poly[(k + 1) % len(poly)]
        ex, ey = x2 - x1, y2 - y1
        L = math.hypot(ex, ey)
        if L < 1e-6:
            continue
        nx, ny = ey / L, -ex / L
        if (cx - x1) * nx + (cy - y1) * ny > 0:  # make the normal point outwards
            nx, ny = -nx, -ny
        d = -((x - x1) * nx + (y - y1) * ny)  # >= 0 inside
        if d < best:
            best, sign = d, (1 if nx + ny < -0.2 else -1)
    return best, sign


class Ctx:
    __slots__ = ("P", "N", "face", "i", "j", "w", "h", "elem", "params", "seed", "fid",
                 "elem_bounds", "elem_center", "ed", "eb")


def pack(rects):
    """Shelf-pack (key, w, h) into the smallest power-of-two atlas. Returns ({key: (x, y)}, W, H)."""
    order = sorted(rects, key=lambda r: (-r[2], -r[1]))
    for W, H in [(32, 32), (64, 32), (64, 64), (128, 64), (128, 128), (256, 128), (256, 256), (512, 256), (512, 512),
                 (1024, 512), (1024, 1024)]:
        pos, x, y, shelf = {}, 0, 0, 0
        ok = True
        for key, w, h in order:
            w2, h2 = w + 2 * GUTTER, h + 2 * GUTTER
            if w2 > W:
                ok = False
                break
            if x + w2 > W:
                x, y, shelf = 0, y + shelf, 0
            if y + h2 > H:
                ok = False
                break
            pos[key] = (x + GUTTER, y + GUTTER)
            x += w2
            shelf = max(shelf, h2)
        if ok:
            return pos, W, H
    raise RuntimeError("atlas too large")


def build_model(model):
    model.apply_scale()  # V3: per-model global scale (sfspec.Model.scale), baked before packing
    model.validate()
    elems = model.elems()
    # 1. collect face rects (shared rects for elements with the same `share` key)
    faces = []  # (elem, face, geom, key)
    rects, seen = [], set()
    for ei, e in enumerate(elems):
        for face in sfspec.FACES:
            if e.face_mat(face) is None:
                continue
            g = face_geom(e, face)
            if g is None:
                continue
            w, h = max(1, math.ceil(g.wext - 0.02)), max(1, math.ceil(g.hext - 0.02))
            key = (e.share, face, w, h) if e.share else (ei, face)
            faces.append((e, face, g, key, w, h))
            if key not in seen:
                seen.add(key)
                rects.append((key, w, h))
    pos, W, H = pack(rects)

    # 2. paint
    img = np.zeros((H, W, 4), dtype=np.uint8)
    painted = set()
    ctx = Ctx()
    ctx.seed = model.seed
    for fid, (e, face, g, key, w, h) in enumerate(faces):
        if key in painted:
            continue
        painted.add(key)
        mat = e.face_mat(face)
        painter = materials.PAINTERS[mat]
        ctx.N, ctx.face, ctx.w, ctx.h, ctx.elem, ctx.fid = g.n, face, w, h, e, fid
        ctx.params = dict(model.mat_params.get(mat, {}), **e.params)
        ctx.elem_bounds = e.bounds()
        ctx.elem_center = e.center()
        x0, y0 = pos[key]
        decs = [d for d in model.decals if d["face"] == face and (d["only"] is None or d["only"] in e.name)]
        O, u, v = g.O, g.u, g.v
        for j in range(h):
            for i in range(w):
                a, bb = i + 0.5, j + 0.5
                P = (O[0] + a * u[0] + bb * v[0], O[1] + a * u[1] + bb * v[1], O[2] + a * u[2] + bb * v[2])
                ctx.P, ctx.i, ctx.j = P, i, j
                ctx.ed, ctx.eb = edge_info(g.poly, a, bb)
                col = painter(ctx)
                for d in decs:
                    dc = decal_color(d, P, g)
                    if dc is not None:
                        col = dc
                img[y0 + j, x0 + i] = col
        # gutter: extend edge texels outwards
        img[y0 - 1, x0:x0 + w] = img[y0, x0:x0 + w]
        img[y0 + h, x0:x0 + w] = img[y0 + h - 1, x0:x0 + w]
        img[y0 - 1:y0 + h + 1, x0 - 1] = img[y0 - 1:y0 + h + 1, x0]
        img[y0 - 1:y0 + h + 1, x0 + w] = img[y0 - 1:y0 + h + 1, x0 + w - 1]

    # 3. resolved layout for Blender
    out_elems = []
    for e in elems:
        fd = {}
        for (fe, face, g, key, w, h) in faces:
            if fe is e:
                x0, y0 = pos[key]
                fd[face] = [[rnd4(x0 + a), rnd4(y0 + b)] for a, b in g.corner_ab]  # BL, BR, TR, TL
        out_elems.append({
            "name": e.name, "kind": e.kind, "corners": [list(map(rnd4, p)) for p in e.corners],
            "origin": list(map(rnd4, e.origin)), "rot": list(e.rot), "faces": fd,
            "parent": e.parent.name if e.parent and e.parent.name != "__root__" else None,
            "mat": e.mat,
        })

    def gnode(g):
        return {"name": g.name, "pivot": list(map(rnd4, g.pivot)),
                "children": [gnode(c) if isinstance(c, sfspec.Group) else {"elem": c.name} for c in g.children]}

    layout = {
        "id": model.id, "kind": model.kind, "texture": {"name": model.id + ".png", "width": W, "height": H},
        "tree": [gnode(c) if isinstance(c, sfspec.Group) else {"elem": c.name} for c in model.root.children],
        "elements": out_elems, "preview_hide": sorted(model.preview_hide),
    }
    return Image.fromarray(img, "RGBA"), layout


def rnd4(v):
    return round(float(v), 4)


def decal_color(d, P, g):
    C = d["center"]
    rel = sub(P, C)
    if abs(dot(rel, g.n)) > d["tol"]:
        return None
    u, v = g.u, g.v
    rows = d["rows"]
    bh, bw = len(rows), len(rows[0])
    col = math.floor(dot(rel, u) + bw / 2)
    row = math.floor(dot(rel, v) + bh / 2)
    if 0 <= row < bh and 0 <= col < bw:
        ch = rows[row][col]
        if ch != ".":
            return decals.PAL[ch]
    return None


def load_models(only=None):
    models = []
    for mod in SPEC_MODULES:
        if not os.path.exists(os.path.join(TOOLS, "blender", "specs", mod + ".py")):
            continue
        m = importlib.import_module("specs." + mod)
        for model in m.models():
            if not only or model.id in only:
                models.append(model)
    return models


def main(argv):
    os.makedirs(TEX_DIR, exist_ok=True)
    os.makedirs(BUILD, exist_ok=True)
    for model in load_models(set(argv)):
        img, layout = build_model(model)
        img.save(os.path.join(TEX_DIR, model.id + ".png"))
        with open(os.path.join(BUILD, model.id + ".json"), "w") as f:
            json.dump(layout, f, indent=1)
        print(f"painted {model.id}: {layout['texture']['width']}x{layout['texture']['height']}, "
              f"{len(layout['elements'])} elements")


if __name__ == "__main__":
    main(sys.argv[1:])
