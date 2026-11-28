"""SkyForce model spec DSL. Pure Python: imported by the PIL painter (CPython) and by Blender.

Units are Blockbench pixels in Immersive Aircraft axes: +X = pilot's left, +Y = up, +Z = nose.
16 px = 1 block. The model origin is the entity position (ground, centre).

An element is a hexahedron with 8 corners in IA BBCube order. Axis-aligned ones export as
bbmodel cubes; deformed ones (tapers, wedges) export as meshes.
"""
import math

from scales import scale_of

# Corner index -> (ix, iy, iz); 0 = "from" side, 1 = "to" side (same order as IA BBCube.getPositions).
CORNER_BITS = [(1, 1, 1), (1, 1, 0), (1, 0, 1), (1, 0, 0), (0, 1, 0), (0, 1, 1), (0, 0, 0), (0, 0, 1)]
# Face -> corners [bottom-left, bottom-right, top-right, top-left] of the texture rect, seen from outside.
# Derived from BBCube: vertex j = positions[VERTEX_ORDER[i][3 - j]], uv(v0)=(u1,v2) ... uv(v3)=(u1,v1).
FACE_CORNERS = {
    "north": [3, 6, 4, 1],
    "east": [2, 3, 1, 0],
    "south": [7, 2, 0, 5],
    "west": [6, 7, 5, 4],
    "up": [5, 0, 1, 4],
    "down": [6, 3, 2, 7],
}
FACE_NORMALS = {"north": (0, 0, -1), "east": (1, 0, 0), "south": (0, 0, 1),
                "west": (-1, 0, 0), "up": (0, 1, 0), "down": (0, -1, 0)}
FACES = list(FACE_CORNERS)


def corner_index(ix, iy, iz):
    return CORNER_BITS.index((ix, iy, iz))


class Elem:
    """One cube or hexahedron mesh. `faces` maps face name -> material override, or None to drop it."""

    def __init__(self, name, corners, mat, kind="mesh", faces=None, rot=(0, 0, 0), origin=None,
                 share=None, params=None):
        assert len(corners) == 8
        self.name = name
        self.corners = [tuple(float(c) for c in p) for p in corners]
        self.mat = mat
        self.kind = kind
        self.faces = dict(faces or {})
        self.rot = tuple(float(r) for r in rot)
        self.origin = origin
        self.share = share
        self.params = dict(params or {})
        self.parent = None

    def bounds(self):
        xs, ys, zs = zip(*self.corners)
        return (min(xs), min(ys), min(zs)), (max(xs), max(ys), max(zs))

    def center(self):
        lo, hi = self.bounds()
        return tuple((a + b) / 2 for a, b in zip(lo, hi))

    def face_mat(self, face):
        return self.faces.get(face, self.mat)


def _box_corners(frm, to):
    out = []
    for ix, iy, iz in CORNER_BITS:
        out.append((to[0] if ix else frm[0], to[1] if iy else frm[1], to[2] if iz else frm[2]))
    return out


def _mirror_corners(corners):
    """Mirror across x=0 while keeping the from/to corner roles (x 'from' side stays the smaller x)."""
    out = [None] * 8
    for k, (ix, iy, iz) in enumerate(CORNER_BITS):
        src = corners[corner_index(1 - ix, iy, iz)]
        out[k] = (-src[0], src[1], src[2])
    return out


def _mirror_faces(faces):
    swap = {"east": "west", "west": "east"}
    return {swap.get(k, k): v for k, v in faces.items()}


class Group:
    def __init__(self, name, pivot=(0, 0, 0)):
        self.name = name
        self.pivot = tuple(float(p) for p in pivot)
        self.children = []
        self.parent = None

    # -- tree -------------------------------------------------------------
    def group(self, name, pivot=(0, 0, 0)):
        g = Group(name, pivot)
        g.parent = self
        self.children.append(g)
        return g

    def _add(self, e, mirror):
        e.parent = self
        if e.origin is None:
            e.origin = self.pivot
        self.children.append(e)
        if not mirror:
            return e
        m = Elem(e.name, _mirror_corners(e.corners), e.mat, e.kind, _mirror_faces(e.faces),
                 (e.rot[0], -e.rot[1], -e.rot[2]), (-e.origin[0], e.origin[1], e.origin[2]),
                 e.share, dict(e.params, mirrored=True))
        e.name += "_l"
        m.name += "_r"
        m.parent = self
        self.children.append(m)
        return e

    def mirror_of(self, e, name):
        """Adds a copy of element e mirrored across x = 0 (for parts that live in another group)."""
        return self._add(Elem(name, _mirror_corners(e.corners), e.mat, e.kind, _mirror_faces(e.faces), e.rot,
                              None, e.share, dict(e.params, mirrored=True)), False)

    # -- primitives -------------------------------------------------------
    def box(self, name, frm, to, mat, mirror=False, **kw):
        frm, to = [min(a, b) for a, b in zip(frm, to)], [max(a, b) for a, b in zip(frm, to)]
        return self._add(Elem(name, _box_corners(frm, to), mat, kind="cube", **kw), mirror)

    def hexa(self, name, fn, mat, mirror=False, **kw):
        """fn(ix, iy, iz) -> corner point; ix/iy/iz are 0 for the 'from' side and 1 for the 'to' side."""
        return self._add(Elem(name, [fn(*b) for b in CORNER_BITS], mat, kind="mesh", **kw), mirror)

    def taper_z(self, name, rear, front, mat, **kw):
        """Frustum along Z between rect rear=(x0, x1, y0, y1, z) and rect front=(x0, x1, y0, y1, z)."""
        rects = (rear, front)
        return self.hexa(name, lambda ix, iy, iz: (rects[iz][ix], rects[iz][2 + iy], rects[iz][4]), mat, **kw)

    def taper_x(self, name, a, b, mat, **kw):
        """Frustum along X between rect a=(x, y0, y1, z0, z1) at the smaller x and b at the larger x."""
        rects = (a, b)
        return self.hexa(name, lambda ix, iy, iz: (rects[ix][0], rects[ix][1 + iy], rects[ix][3 + iz]), mat, **kw)

    def taper_y(self, name, low, high, mat, **kw):
        """Frustum along Y between rect low=(x0, x1, z0, z1, y) and high=(x0, x1, z0, z1, y)."""
        rects = (low, high)
        return self.hexa(name, lambda ix, iy, iz: (rects[iy][ix], rects[iy][4], rects[iy][2 + iz]), mat, **kw)

    # -- iteration --------------------------------------------------------
    def walk_elems(self):
        for c in self.children:
            if isinstance(c, Group):
                yield from c.walk_elems()
            else:
                yield c

    def walk_groups(self):
        for c in self.children:
            if isinstance(c, Group):
                yield c
                yield from c.walk_groups()


# Material/element params that are lengths in world px: they follow the model scale (see Model.apply_scale).
_LENGTH_PARAMS = {"camo_scale", "radius", "dirt_y", "win_z1", "win_depth", "seam_x", "ring", "hole", "tip"}
_TUPLE_PARAMS = {"center", "y", "zb", "zt", "rotor_hub"}


def scale_param(key, val, s):
    """One painter parameter scaled by s (lengths only; ramps, flags and ratios are kept)."""
    if key == "panels":  # [(axis, spacing, offset)]: seams stay on whole pixels
        return [(ax, max(2, round(sp * s)), off * s) for ax, sp, off in val]
    if key == "bands":  # [(z0, z1, ramp)]
        return [(z0 * s, z1 * s, r) for z0, z1, r in val]
    if key == "wheels":  # [(z, y, r)]
        return [tuple(c * s for c in w) for w in val]
    if key in ("win_x", "hazard", "holes"):  # [(a, b)] spans (V4 casing: hazard stripes, vent holes)
        return [(a * s, b * s) for a, b in val]
    if key == "seams":  # [z]
        return [z * s for z in val]
    if key in _TUPLE_PARAMS:
        return tuple(c * s for c in val)
    if key in _LENGTH_PARAMS:
        return val * s
    return val


class Model:
    """A model: root children (groups or loose elements), decals and preview hints.

    `scale` (V3, default from tools/blender/scales.py) is a global factor applied to the whole spec before
    painting (Model.apply_scale): geometry, pivots, decal positions and length-like painter params grow,
    while texels stay 1 world px (16 per block),
    so a scaled model keeps the same pixel density as the player and the world. Specs are written in their
    V1/V2 (unscaled) units; parts sized for the player (cockpits) convert world sizes with `1 / scale`.
    """

    def __init__(self, mid, seed=1, mat_params=None, decals=None, preview_hide=(), kind="vehicle", scale=None):
        self.id = mid
        self.root = Group("__root__")
        self.seed = seed
        self.mat_params = dict(mat_params or {})
        self.decals = list(decals or [])
        self.preview_hide = set(preview_hide)  # group names hidden in preview renders (e.g. track frames 1..3)
        self.kind = kind
        self.scale = float(scale_of(mid) if scale is None else scale)
        self.scaled = False

    def group(self, name, pivot=(0, 0, 0)):
        return self.root.group(name, pivot)

    def apply_scale(self):
        """Bakes self.scale into the spec once (idempotent). Called by the painter before packing the atlas."""
        s = self.scale
        if self.scaled or abs(s - 1.0) < 1e-9:
            self.scaled = True
            return self
        import decals as _decals  # tools/textures (on sys.path for the painter)
        for g in self.groups():
            g.pivot = tuple(c * s for c in g.pivot)
        for e in self.elems():
            e.corners = [tuple(c * s for c in p) for p in e.corners]
            e.origin = tuple(c * s for c in e.origin)
            e.params = {k: scale_param(k, v, s) for k, v in e.params.items()}
        self.mat_params = {m: {k: scale_param(k, v, s) for k, v in p.items()} for m, p in self.mat_params.items()}
        self.decals = [_decals.scaled(d, s) for d in self.decals]
        self.scaled = True
        return self

    def elems(self):
        return list(self.root.walk_elems())

    def groups(self):
        return list(self.root.walk_groups())

    def validate(self):
        names = [g.name for g in self.groups()]
        assert len(names) == len(set(names)), f"{self.id}: duplicate group names"
        enames = [e.name for e in self.elems()]
        assert len(enames) == len(set(enames)), f"{self.id}: duplicate element names {sorted(enames)}"
        for e in self.elems():
            assert all(math.isfinite(c) for p in e.corners for c in p), e.name
            # every 'to' corner must not lie before its 'from' twin along that axis (catches flipped tapers)
            for k, bits in enumerate(CORNER_BITS):
                for ax in range(3):
                    if bits[ax] == 1:
                        twin = list(bits)
                        twin[ax] = 0
                        assert e.corners[k][ax] >= e.corners[corner_index(*twin)][ax] - 1e-6, \
                            f"{self.id}/{e.name}: inverted along axis {ax}"
