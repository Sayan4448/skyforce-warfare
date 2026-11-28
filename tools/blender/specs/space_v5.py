"""V5 space weapons (docs/V5-CONTRACT.md, role modeler-3d): six original cubic models.

  mothership       alien mothership: stepped octagonal saucer + forward wedge, glowing belly core, open iris
                   petals, focusing prongs, charge rings, rim light strip, engines, swept blades (172 x 182 px)
  meteor_rock      craggy moon fragment: procedural voxel mass (greedy-merged boxes, hidden faces dropped),
                   two fracture planes, carved craters, tilted shards, magma veins on the leading side
  cruise_missile   big piloted cruise missile: nose camera window, belly intake, pop-out wings, X tail, booster
  mirv_missile     3-stage ICBM: roll-pattern checker, fins, 4 nozzles, split fairing halves over the bus
  mirv_warhead     re-entry vehicle: charred blunt cone, hot nose tip
  jupiter_station  ring-station plasma cannon: hub, long barrel with 5 accelerator coils, plasma muzzle,
                   habitat ring, solar wings, radiators, capacitor banks

All in IA pixels (16 px = 1 block, +X = left, +Y = up, +Z = nose / front), centred on the origin, scale 1:
renderers scale them up (recommended factors in RENDER_SCALE, see docs/CREDITS-MODELS.md). Every model keeps
its opaque body in one root group and the parts meant to be drawn full-bright in a root group `glow`
(V4 convention). Movable parts have their own groups with hinge pivots (listed per model below).
No third-party asset is used: every shape is built here from boxes and frustums.
"""
import math

import space_v5_paint  # noqa: F401  (registers the V5 painters and ramps)
from materials import fbm, rnd
from sfspec import Model
from specs.bombs_v4 import round_body, fins
from specs.parts import glow_quad

# Recommended render scale (model px -> world): see docs/CREDITS-MODELS.md
RENDER_SCALE = {
    "mothership": 7.0,        # 172 px wide x 182 px long x 64 px tall -> ~75 x 80 x 28 blocks (contract 60-100)
    "meteor_rock": 5.0,       # 48 x 40 x 60 px -> ~15 x 12 x 19 blocks (x8 -> ~30 blocks for a bigger impact)
    "cruise_missile": 1.0,    # 72 px (4.5 blocks) long with its booster, wings 2.6 blocks
    "mirv_missile": 1.0,      # 105 px (6.6 blocks) long, body 1.25 blocks, fins 2.1 (entity 1.4 x 6)
    "mirv_warhead": 1.0,      # 25 px (1.6 blocks) long
    "jupiter_station": 1.0,   # cinematic prop: scale freely
}

# Regular octagon about Y (apothem = r): two axis-aligned rects (r x r*tan 22.5) plus the same rect turned
# +-45 degrees about Y. Their union is exactly the octagon; rect 0 is the "full" one for end caps.
T22 = math.tan(math.pi / 8)
OCT = ((1.0, T22, 0.0), (T22, 1.0, 0.0), (1.0, T22, 45.0), (1.0, T22, -45.0))


def round_y(g, name, stations, mat, params=None, ends=(True, True), stagger=0.25, profile=OCT):
    """Body of revolution about Y through stations [(y, r)] (ascending y) with an octagonal section built from
    the overlapping rects of `profile` [(kx, kz, yaw)] (axis-aligned frustums, turned about the Y axis by yaw).
    Joint caps between stations are dropped (ends[i] False drops that end cap too); at an exposed end the rect
    t stops t * stagger px short, so no two caps are ever coplanar. Turned rects carry params yaw for the
    painters that work in model space (space_v5_paint.world_xz)."""
    n = len(stations) - 1
    out = []
    for k in range(n):
        (y0, r0), (y1, r1) = stations[k], stations[k + 1]
        for t, (kx, kz, yaw) in enumerate(profile):
            a = y0 + (t * stagger if k == 0 and ends[0] else 0.0)
            b = y1 - (t * stagger if k == n - 1 and ends[1] else 0.0)
            faces = {}
            if k > 0 or not ends[0]:
                faces["down"] = None
            if k < n - 1 or not ends[1]:
                faces["up"] = None
            nm = f"{name}_{k}{'abcd'[t]}" if n > 1 else f"{name}_{'abcd'[t]}"
            kw = dict(params=dict(params or {}, yaw=yaw), faces=faces)
            if yaw:
                kw.update(rot=(0.0, yaw, 0.0), origin=(0.0, (y0 + y1) / 2, 0.0))
            if abs(r0 - r1) < 1e-6:
                e = g.box(nm, (-kx * r0, a, -kz * r0), (kx * r0, b, kz * r0), mat, **kw)
            else:
                e = g.taper_y(nm, (-kx * r0, kx * r0, -kz * r0, kz * r0, a), (-kx * r1, kx * r1, -kz * r1, kz * r1, b),
                              mat, **kw)
            out.append(e)
    return out


def disc_stack(g, name, layers, mat, params=None, profile=OCT):
    """Ziggurat of round_y layers [(y0, y1, r_bottom, r_top, params_override)] (ascending y). A cap is dropped
    where it rests on (or under) a neighbour at least as wide, so only the visible rings get texels."""
    out = []
    for i, (y0, y1, rb, rt, extra) in enumerate(layers):
        prev = layers[i - 1] if i > 0 else None
        nxt = layers[i + 1] if i + 1 < len(layers) else None
        drop_bottom = prev is not None and abs(prev[1] - y0) < 1e-6 and prev[3] >= rb
        drop_top = nxt is not None and abs(nxt[0] - y1) < 1e-6 and nxt[2] >= rt
        out += round_y(g, f"{name}{i}", [(y0, rb), (y1, rt)], mat, dict(params or {}, **(extra or {})),
                       ends=(not drop_bottom, not drop_top), profile=profile)
    return out


def bar(g, name, p_low, p_high, half, mat, **kw):
    """Slanted bar from p_low to p_high (p_high higher in y) with a horizontal square section of half-size
    `half` (sheared prism, keeps the from/to corner order on every axis)."""
    def fn(ix, iy, iz):
        c = p_high if iy else p_low
        return (c[0] + (half if ix else -half), c[1], c[2] + (half if iz else -half))
    return g.hexa(name, fn, mat, **kw)


def swept_fin(g, name, x0, x1, y0, y1, root, tip, mat, **kw):
    """Vertical swept fin between x0..x1 (thickness), from root chord root=(z0, z1) at y0 to tip=(z0, z1) at y1."""
    def fn(ix, iy, iz):
        return (x1 if ix else x0, y1 if iy else y0, (tip if iy else root)[iz])
    return g.hexa(name, fn, mat, **kw)


def octagon_ring(g, name, y0, y1, apothem, width, mat, params=None, faces=None):
    """Flat octagonal ring about the Y axis: 4 axis-aligned bars plus the same 4 turned 45 degrees about Y."""
    side = 2 * apothem * math.tan(math.pi / 8) + 0.2
    c = (0.0, (y0 + y1) / 2, 0.0)
    for k, rot in enumerate((0.0, 45.0)):
        tag = "ad"[k]
        kw = dict(params=dict(params or {}), rot=(0.0, rot, 0.0), origin=c, faces=dict(faces or {}))
        g.box(f"{name}_{tag}n", (-side / 2, y0, -apothem - width / 2), (side / 2, y1, -apothem + width / 2), mat, **kw)
        g.box(f"{name}_{tag}s", (-side / 2, y0, apothem - width / 2), (side / 2, y1, apothem + width / 2), mat, **kw)
        g.box(f"{name}_{tag}e", (apothem - width / 2, y0, -side / 2), (apothem + width / 2, y1, side / 2), mat, **kw)
        g.box(f"{name}_{tag}w", (-apothem - width / 2, y0, -side / 2), (-apothem + width / 2, y1, side / 2), mat, **kw)


# ---------------------------------------------------------------------------------------------------------
# a. alien mothership
# ---------------------------------------------------------------------------------------------------------
def mothership():
    """Root groups: `hull` (opaque body), `doors` (4 iris petals, OPEN by default; each petal group pivots on
    its hinge: door_px/door_nx about Z, door_pz/door_nz about X), `rings` (2 octagonal charge rings, pivot on
    the beam axis, spin about Y), `glow` (core, rim strip, prong tips, engine and wing lights: full-bright).
    Beam axis: x = z = 0, focus point (0, -31, 0) px under the core."""
    hull_p = {"ring": 10.0, "plates": 0.28}
    m = Model("mothership", seed=91, kind="projectile", mat_params={"alien_hull": hull_p})
    hull = m.group("hull", (0, 0, 0))

    disc_stack(hull, "belly", [
        (-15.0, -12.5, 22, 22, {"lights": [(19.0, 8, "alien_green")], "ring": 6.0}),   # core housing
        (-12.5, -10.0, 30, 36, {"lights": [(33.0, 12, "alien_green")]}),
        (-10.0, -7.0, 42, 42, {"lights": [(39.0, 16, "alien_green")]}),
        (-7.0, -2.5, 50, 62, {"lights": [(56.0, 24, "alien_green")]}),
        (-2.5, 2.5, 64, 64, {"band": 3}),                                                # rim band
        (2.5, 5.5, 60, 52, None),
        (5.5, 8.5, 46, 46, {"windows": (6.0, 7.0, 4, "alien_green")}),
        (8.5, 12.0, 42, 32, None),
        (12.0, 14.0, 26, 26, None),
    ], "alien_hull")
    round_y(hull, "dome", [(14.0, 20.0), (17.0, 18.0), (19.5, 14.0), (21.0, 8.0)], "alien_glass", ends=(False, True))
    hull.box("spire", (-1.0, 21.0, -1.0), (1.0, 30.0, 1.0), "steel", faces={"down": None})

    # forward wedge (prow) + raised ridge + keels under the wedge edges
    hull.taper_z("prow", (-26, 26, -4.0, 2.0, 40), (-4, 4, -1.5, 1.0, 94), "alien_hull",
                 faces={"north": None}, params={"plates": 0.4})
    hull.taper_z("prow_ridge", (-12, 12, 2.0, 8.0, 30), (-2, 2, 1.0, 2.5, 88), "alien_hull",
                 faces={"north": None}, params={"plates": 0.55})
    hull.taper_z("prow_keel", (14, 18, -7.0, -3.5, 46), (4.5, 6.5, -2.5, -1.2, 88), "alien_hull",
                 faces={"north": None}, mirror=True)

    # rear: engine pods with swept fins, central block
    hull.box("engine_pod", (22, -5, -78), (42, 5, -46), "alien_hull", faces={"south": None}, mirror=True,
             params={"band": 3})
    hull.taper_z("engine_bell", (23.5, 40.5, -3.5, 3.5, -84), (22, 42, -5, 5, -78), "gunmetal",
                 faces={"south": None}, mirror=True)
    swept_fin(hull, "engine_fin", 30.5, 33.5, 5.0, 19.0, (-76, -54), (-86, -74), "alien_hull", mirror=True,
              faces={"down": None})
    hull.box("aft_block", (-20, -4, -70), (20, 6, -42), "alien_hull", faces={"south": None},
             params={"windows": (2.0, 3.0, 5, "alien_violet")})
    hull.taper_z("aft_nozzle", (-12, 12, -2.5, 4.5, -76), (-14, 14, -3.5, 5.5, -70), "gunmetal", faces={"south": None})

    # swept blades on the flanks
    hull.taper_x("blade", (44, -2.0, 2.0, -46, 12), (84, -0.8, 0.8, -68, -44), "alien_hull", faces={"west": None},
                 mirror=True, params={"plates": 0.5})

    # radial spines on the upper hull (sides + rear) and the bridge tower
    hull.taper_x("spine", (34, 8.0, 11.0, -2.0, 2.0), (60, 2.5, 4.5, -1.5, 1.5), "alien_hull", mirror=True,
                 faces={"west": None}, params={"plates": 1.0})
    hull.taper_z("spine_aft", (-1.5, 1.5, 2.5, 4.5, -60), (-2.0, 2.0, 8.0, 11.0, -34), "alien_hull",
                 faces={"south": None}, params={"plates": 1.0})
    hull.box("tower", (-6, 11, -40), (6, 17, -22), "alien_hull", faces={"down": None},
             params={"windows": (14.0, 15.0, 3, "alien_green"), "band": 2})
    hull.box("tower_mast", (-0.75, 17, -34), (0.75, 26, -32.5), "steel", faces={"down": None})

    # four turret blisters on the diagonals (turned 45 degrees about Y), barrels outward
    for k, (sx, sz) in enumerate(((1, 1), (-1, 1), (1, -1), (-1, -1))):
        cx, cz = 27.0 * sx, 27.0 * sz
        ang = math.degrees(math.atan2(sx, sz))  # yaw so the barrel (+Z) points away from the axis
        kw = dict(rot=(0.0, ang, 0.0), origin=(cx, 11.0, cz))
        hull.box(f"turret{k}", (cx - 3, 9.0, cz - 3), (cx + 3, 12.5, cz + 3), "alien_hull", faces={"down": None},
                 params={"plates": 1.0}, **kw)
        hull.box(f"turret_gun{k}", (cx - 0.6, 10.2, cz + 3), (cx + 0.6, 11.4, cz + 9), "gunmetal",
                 faces={"north": None}, **kw)

    # belly: four focusing prongs converging under the core
    glow = m.group("glow", (0, 0, 0))
    for k, (sx, sz) in enumerate(((1, 1), (-1, 1), (1, -1), (-1, -1))):
        top = (14.0 * sx, -14.5, 14.0 * sz)
        tip = (5.0 * sx, -29.0, 5.0 * sz)
        bar(hull, f"prong{k}", tip, top, 1.1, "gunmetal", faces={"up": None})
        glow.box(f"prong_tip{k}", (tip[0] - 1.4, -30.5, tip[2] - 1.4), (tip[0] + 1.4, -28.6, tip[2] + 1.4),
                 "alien_glow", params={"base": 4})

    # glowing core (bulges under the housing) and the rim light strip
    round_y(glow, "core", [(-22.0, 5.0), (-20.0, 9.0), (-17.5, 13.0), (-15.0, 16.0)], "alien_core",
            {"radius": 16.0}, ends=(True, False))
    round_y(glow, "rim_strip", [(-0.7, 64.6), (0.7, 64.6)], "alien_glow", {"every": 6}, ends=(False, False))
    # light rings flush under the belly (outline of the saucer and of the inner step)
    under = {f: None for f in ("north", "east", "south", "west", "up")}
    octagon_ring(glow, "belly_ring", -10.3, -10.0, 39.0, 3.0, "alien_glow", {"every": 3}, faces=under)
    octagon_ring(glow, "rim_ring", -2.8, -2.5, 63.0, 1.6, "alien_glow", {"every": 4}, faces=under)
    quad = {f: None for f in ("east", "south", "west", "up", "down")}  # only the rear (north) face
    glow.box("engine_glow", (23.5, -3.5, -84.4), (40.5, 3.5, -84.1), "alien_glow", faces=quad, mirror=True)
    glow.box("aft_glow", (-12, -2.5, -76.4), (12, 4.5, -76.1), "alien_glow", faces=quad)
    glow.box("prow_lamp", (-2.2, -1.4, 93.5), (2.2, 1.2, 96.0), "alien_glow", params={"ramp": "alien_violet"},
             faces={"north": None})
    glow.box("blade_lamp", (83.5, -1.2, -70.0), (86.0, 1.2, -64.0), "alien_glow", params={"ramp": "alien_violet"},
             faces={"west": None}, mirror=True)
    glow.box("spire_lamp", (-1.6, 30.0, -1.6), (1.6, 33.0, 1.6), "alien_glow", faces={"down": None})
    # all violet parts above share the engine light colour
    for e in glow.children:
        if e.name.startswith(("engine_glow", "aft_glow")):
            e.params["ramp"] = "alien_violet"

    # iris petals, OPEN: hinged on the housing rim (radius 22, y -15), hanging down-outward; the inner faces glow
    doors = m.group("doors", (0, 0, 0))
    inner = {"every": 4}
    d = doors.group("door_px", (22, -15, 0))
    d.taper_x("door_px_plate", (22, -16.5, -15.0, -7, 7), (30, -28.5, -27.0, -5.5, 5.5), "alien_hull",
              faces={"down": "alien_circuit"}, params=dict(inner, plates=0.0))
    d = doors.group("door_nx", (-22, -15, 0))
    d.taper_x("door_nx_plate", (-30, -28.5, -27.0, -5.5, 5.5), (-22, -16.5, -15.0, -7, 7), "alien_hull",
              faces={"down": "alien_circuit"}, params=dict(inner, plates=0.0))
    d = doors.group("door_pz", (0, -15, 22))
    d.taper_z("door_pz_plate", (-7, 7, -16.5, -15.0, 22), (-5.5, 5.5, -28.5, -27.0, 30), "alien_hull",
              faces={"down": "alien_circuit"}, params=dict(inner, plates=0.0))
    d = doors.group("door_nz", (0, -15, -22))
    d.taper_z("door_nz_plate", (-5.5, 5.5, -28.5, -27.0, -30), (-7, 7, -16.5, -15.0, -22), "alien_hull",
              faces={"down": "alien_circuit"}, params=dict(inner, plates=0.0))

    # charge rings around the beam path (spin about Y)
    rings = m.group("rings", (0, -22, 0))
    octagon_ring(rings, "ring_a", -20.2, -19.0, 18.0, 1.6, "alien_glow", {"every": 4})
    octagon_ring(rings, "ring_b", -25.2, -24.0, 13.8, 1.4, "alien_glow", {"every": 4})
    return m


# ---------------------------------------------------------------------------------------------------------
# b. meteor rock (moon fragment)
# ---------------------------------------------------------------------------------------------------------
def _rock_voxels(seed=7, V=4, half=8):
    """Occupancy {(i, j, k)} of a craggy rock on a (2*half)^3 grid of V px cells (cell centre (i+0.5)*V)."""
    radii = (25.0, 21.0, 28.0)
    craters = []
    for c in range(6):
        th = rnd(c, 1, seed) * 2 * math.pi
        ph = math.acos(2 * rnd(c, 2, seed) - 1)
        d = (math.sin(ph) * math.cos(th), math.cos(ph), math.sin(ph) * math.sin(th))
        r = 7.0 + 5.0 * rnd(c, 3, seed)
        craters.append((tuple(d[a] * radii[a] * 1.08 for a in range(3)), r))
    cells = set()
    for i in range(-half, half):
        for j in range(-half, half):
            for k in range(-half, half):
                c = ((i + 0.5) * V, (j + 0.5) * V, (k + 0.5) * V)
                q = math.sqrt(sum((c[a] / radii[a]) ** 2 for a in range(3)))
                disp = (fbm(c, 26.0, seed, 2) - 0.5) * 0.55 + (fbm(c, 9.0, seed + 9, 2) - 0.5) * 0.16
                if q > 1.0 + disp:
                    continue
                # one fracture plane (it broke off a moon): a flat sheared face on the upper rear flank
                if 0.5 * c[0] + 0.75 * c[1] - 0.43 * c[2] > 16.0:
                    continue
                if any(math.dist(c, cc) < cr for cc, cr in craters):
                    continue
                cells.add((i, j, k))
    # keep the largest 6-connected piece
    best, seen = set(), set()
    for s in cells:
        if s in seen:
            continue
        comp, stack = set(), [s]
        seen.add(s)
        while stack:
            a = stack.pop()
            comp.add(a)
            for dx, dy, dz in ((1, 0, 0), (-1, 0, 0), (0, 1, 0), (0, -1, 0), (0, 0, 1), (0, 0, -1)):
                b = (a[0] + dx, a[1] + dy, a[2] + dz)
                if b in cells and b not in seen:
                    seen.add(b)
                    stack.append(b)
        if len(comp) > len(best):
            best = comp
    return best, craters


def _greedy_boxes(cells):
    """Greedy merge of unit cells into boxes [(i0, j0, k0, i1, j1, k1)] (inclusive ranges)."""
    left = set(cells)
    out = []
    for s in sorted(cells, key=lambda c: (c[1], c[2], c[0])):
        if s not in left:
            continue
        i0, j0, k0 = s
        i1 = i0
        while (i1 + 1, j0, k0) in left:
            i1 += 1
        k1 = k0
        while all((i, j0, k1 + 1) in left for i in range(i0, i1 + 1)):
            k1 += 1
        j1 = j0
        while all((i, j1 + 1, k) in left for i in range(i0, i1 + 1) for k in range(k0, k1 + 1)):
            j1 += 1
        for i in range(i0, i1 + 1):
            for j in range(j0, j1 + 1):
                for k in range(k0, k1 + 1):
                    left.discard((i, j, k))
        out.append((i0, j0, k0, i1, j1, k1))
    return out


def meteor_rock():
    """Root group `rock` (voxel mass + tilted shards; the magma veins are painted, render it full-bright while it
    burns). The leading side (+Z, the flight direction) carries the most veins and a charred cap. Centre ~ origin."""
    V = 4
    cells, craters = _rock_voxels()
    m = Model("meteor_rock", seed=92, kind="projectile",
              mat_params={"rock": {"craters": [(c, r * 1.05) for c, r in craters], "veins": 1.0, "lead": 0.0,
                                   "size": 28.0}})
    g = m.group("rock", (0, 0, 0))
    for n, (i0, j0, k0, i1, j1, k1) in enumerate(_greedy_boxes(cells)):
        faces = {}
        for face, cells_beyond in (
                ("west", [(i0 - 1, j, k) for j in range(j0, j1 + 1) for k in range(k0, k1 + 1)]),
                ("east", [(i1 + 1, j, k) for j in range(j0, j1 + 1) for k in range(k0, k1 + 1)]),
                ("down", [(i, j0 - 1, k) for i in range(i0, i1 + 1) for k in range(k0, k1 + 1)]),
                ("up", [(i, j1 + 1, k) for i in range(i0, i1 + 1) for k in range(k0, k1 + 1)]),
                ("north", [(i, j, k0 - 1) for i in range(i0, i1 + 1) for j in range(j0, j1 + 1)]),
                ("south", [(i, j, k1 + 1) for i in range(i0, i1 + 1) for j in range(j0, j1 + 1)])):
            if all(c in cells for c in cells_beyond):
                faces[face] = None
        if len(faces) == 6:
            continue
        g.box(f"chunk{n}", (i0 * V, j0 * V, k0 * V), ((i1 + 1) * V, (j1 + 1) * V, (k1 + 1) * V), "rock", faces=faces)
    # tilted shards half-buried in the surface: break the voxel grid silhouette
    shards = [((17, 6, 15), (6, 4, 7), (14, 20, -10)), ((-19, -6, 9), (6, 5, 6), (-16, 10, 22)),
              ((4, -16, -15), (7, 4, 6), (20, -12, 14)), ((-9, 10, -19), (5, 5, 7), (-18, 24, 8)),
              ((3, 2, 25), (6, 5, 4), (12, 10, -18))]
    for n, (c, h, rot) in enumerate(shards):
        g.box(f"shard{n}", (c[0] - h[0], c[1] - h[1], c[2] - h[2]), (c[0] + h[0], c[1] + h[1], c[2] + h[2]), "rock",
              rot=rot, origin=c)
    return m


# ---------------------------------------------------------------------------------------------------------
# e. piloted cruise missile
# ---------------------------------------------------------------------------------------------------------
def cruise_missile():
    """Root groups: `missile` (body, nose, camera, intake, tail), `wings` (pop-out wings, DEPLOYED; pivot
    (0, 0.5, 2): fold them by rotating wing_l / wing_r groups about Y), `booster` (solid booster + its fins and
    nozzle glow, pivot (0, 0, -26): hide it after burnout), `glow` (cruise exhaust). Nose tip z = +29 px; nose
    camera window centre (0, -2.9, 23.5) px; the body axis is y = 0."""
    m = Model("cruise_missile", seed=93, kind="projectile")
    g = m.group("missile", (0, 0, 0))
    body = {"ramp": "white", "base": 3, "grain": 0.18, "band_base": 3,
            "bands": [(11.0, 13.5, "yellow"), (-17.0, -16.0, "red")], "seams": [6.0, -6.0, -15.0]}
    round_body(g, "body", [(-24.0, 3.4), (20.0, 3.4)], "casing", body, ends=(True, False))
    round_body(g, "nose", [(20.0, 3.4), (24.0, 3.1), (27.0, 2.3), (29.0, 1.2)], "casing",
               {"ramp": "steel", "base": 2, "grain": 0.2, "bands": [(26.5, 30.0, "frame")]}, ends=(False, True))
    g.box("camera", (-1.4, -3.6, 21.5), (1.4, -2.2, 25.5), "frame", faces={"south": "lens", "up": None})
    g.box("intake", (-2.0, -4.9, -10.0), (2.0, -2.6, -1.0), "casing", faces={"south": "intake", "up": None},
          params={"ramp": "steel", "base": 2})
    g.taper_z("intake_fairing", (-2.0, 2.0, -4.9, -2.6, -14.0), (-2.0, 2.0, -2.9, -2.6, -10.0), "casing",
              faces={"up": None, "south": None}, params={"ramp": "steel", "base": 2})
    # X tail (four fins at 45 degrees): a cruciform turned 45 degrees about the body axis
    for k, (nm, frm, to) in enumerate((("tail_h", (-8.5, -0.3, -24), (8.5, 0.3, -18.5)),
                                        ("tail_v", (-0.3, -8.5, -24), (0.3, 8.5, -18.5)))):
        g.box(nm, frm, to, "casing", params={"ramp": "steel", "base": 3}, rot=(0.0, 0.0, 45.0), origin=(0, 0, -21))
    g.box("nozzle", (-1.8, -1.8, -26.5), (1.8, 1.8, -24.0), "gunmetal", faces={"north": "bore", "south": None})

    w = m.group("wings", (0, 0.5, 2))
    wl = w.group("wing_l", (2.5, 0.5, 2))
    wing = wl.taper_x("wing_l_panel", (2.5, 0.1, 0.9, -3.0, 8.0), (21.0, 0.25, 0.75, -6.5, -1.0), "casing",
                      faces={"west": None}, params={"ramp": "white", "base": 2, "bands": [(-7, -5.5, "red")]})
    wr = w.group("wing_r", (-2.5, 0.5, 2))
    wr.mirror_of(wing, "wing_r_panel")

    b = m.group("booster", (0, 0, -26))
    round_body(b, "booster", [(-40.0, 3.7), (-29.0, 3.7), (-26.0, 3.3)], "casing",
               {"ramp": "frame", "base": 3, "grain": 0.25, "hazard": [(-31.0, -29.0)], "seams": [-36.0]})
    fins(b, "booster_fin", -40.0, -35.0, 7.0, "casing", t=0.35)
    for e in b.children[-3:]:
        e.params.update({"ramp": "steel", "base": 2})
    b.box("booster_nozzle", (-2.6, -2.6, -42.5), (2.6, 2.6, -40.0), "gunmetal", faces={"north": "bore", "south": None})
    glow_quad(b, "booster_glow", (-2.0, -2.0, -42.9), (2.0, 2.0, -42.6), "north")

    gl = m.group("glow", (0, 0, 0))
    glow_quad(gl, "exhaust", (-1.4, -1.4, -26.9), (1.4, 1.4, -26.6), "north")
    return m


# ---------------------------------------------------------------------------------------------------------
# f. MIRV: ICBM + warhead
# ---------------------------------------------------------------------------------------------------------
def _half_body(g, name, stations, mat, params, side, ends=(True, True), inset=0.5, faces_inner="frame"):
    """One half (side +1: x >= 0, -1: x <= 0) of a bombs_v4.round_body: the split plane x = 0 keeps a dark
    inner face (visible once the other half is gone)."""
    from specs.bombs_v4 import ROUND
    full = max(range(len(ROUND)), key=lambda t: min(ROUND[t]))
    n = len(stations) - 1
    for k in range(n):
        (z0, r0), (z1, r1) = stations[k], stations[k + 1]
        for t, (kx, ky) in enumerate(ROUND):
            a = z0 + (inset if k == 0 and ends[0] and t != full else 0.0)
            b = z1 - (inset if k == n - 1 and ends[1] and t != full else 0.0)
            faces = {}
            if k > 0 or not ends[0]:
                faces["north"] = None
            if k < n - 1 or not ends[1]:
                faces["south"] = None
            inner_face = "west" if side > 0 else "east"
            faces[inner_face] = faces_inner
            if side > 0:
                rect0, rect1 = (0.0, kx * r0, -ky * r0, ky * r0, a), (0.0, kx * r1, -ky * r1, ky * r1, b)
            else:
                rect0, rect1 = (-kx * r0, 0.0, -ky * r0, ky * r0, a), (-kx * r1, 0.0, -ky * r1, ky * r1, b)
            g.taper_z(f"{name}_{k}{'abc'[t]}", rect0, rect1, mat, params=dict(params), faces=faces)


def mirv_missile():
    """Root groups: `stage1` (first stage, fins, 4 nozzles; pivot (0, 0, -8) = stage joint), `stage2`
    (interstage + second stage + bus adapter), `bus` (post-boost hub under the fairing), `fairing_l` /
    `fairing_r` (nose fairing halves, pivot on their base hinge (+-8.6, 0, 25): swing them out about Z to open),
    `glow` (4 engine glows). Nose +Z at z = +48.5 px, tail z = -55 px."""
    m = Model("mirv_missile", seed=94, kind="projectile")
    s1 = m.group("stage1", (0, 0, -8))
    round_body(s1, "stage1", [(-48.0, 10.0), (-8.0, 10.0)], "rocket",
               {"ramp": "white", "base": 3, "grain": 0.15, "checker": [(-18.0, -9.0)],
                "bands": [(-46.0, -44.0, "frame")], "seams": [-36.0, -26.0]})
    round_body(s1, "skirt", [(-52.0, 10.8), (-48.0, 10.2)], "casing", {"ramp": "gunmetal", "base": 3, "grain": 0.2,
                                                                        "seams": [-50.0]}, ends=(True, False))
    fins(s1, "fin", -52.0, -40.0, 17.0, "casing", t=0.6)
    for e in s1.children[-3:]:
        e.params.update({"ramp": "frame", "base": 2, "hazard": [(-52.0, -49.0)], "hazard_w": 2.0})
    for k, (sx, sy) in enumerate(((1, 1), (-1, 1), (1, -1), (-1, -1))):
        cx, cy = 4.6 * sx, 4.6 * sy
        s1.taper_z(f"nozzle{k}", (cx - 3.0, cx + 3.0, cy - 3.0, cy + 3.0, -56.0), (cx - 2.0, cx + 2.0, cy - 2.0, cy + 2.0, -52.0),
                   "gunmetal", faces={"north": "bore", "south": None})

    s2 = m.group("stage2", (0, 0, -3))
    round_body(s2, "interstage", [(-8.0, 9.2), (-3.0, 9.2)], "casing",
               {"ramp": "gunmetal", "base": 2, "grain": 0.2, "holes": [(-7.0, -4.0)]}, ends=(False, True))
    round_body(s2, "stage2", [(-3.0, 8.5), (22.0, 8.5)], "rocket",
               {"ramp": "white", "base": 3, "grain": 0.15, "bands": [(14.0, 16.0, "red")], "seams": [5.0],
                "checker": [(-2.5, 3.5)]}, ends=(False, True))
    round_body(s2, "adapter", [(22.0, 8.0), (25.0, 8.0)], "casing", {"ramp": "steel", "base": 2, "grain": 0.2},
               ends=(False, False))

    bus = m.group("bus", (0, 0, 25))
    round_body(bus, "bus", [(25.0, 4.2), (32.0, 4.2), (34.0, 2.5)], "casing",
               {"ramp": "gold", "base": 3, "grain": 0.3}, ends=(False, True))

    fair = [(25.0, 8.6), (33.0, 8.2), (39.0, 6.4), (44.0, 3.8), (47.0, 1.6)]
    fp = {"ramp": "white", "base": 4, "grain": 0.15, "bands": [(45.5, 48.0, "frame")], "seams": [33.0]}
    fl = m.group("fairing_l", (8.6, 0, 25))
    _half_body(fl, "fairing_l", fair, "casing", fp, +1)
    fl.box("fairing_tip_l", (0.0, -0.8, 47.0), (0.8, 0.8, 48.5), "black", faces={"north": None})
    fr = m.group("fairing_r", (-8.6, 0, 25))
    _half_body(fr, "fairing_r", fair, "casing", fp, -1)
    fr.box("fairing_tip_r", (-0.8, -0.8, 47.0), (0.0, 0.8, 48.5), "black", faces={"north": None})

    gl = m.group("glow", (0, 0, 0))
    for k, (sx, sy) in enumerate(((1, 1), (-1, 1), (1, -1), (-1, -1))):
        cx, cy = 4.6 * sx, 4.6 * sy
        glow_quad(gl, f"engine_glow{k}", (cx - 2.4, cy - 2.4, -56.4), (cx + 2.4, cy + 2.4, -56.1), "north")
    return m


def mirv_warhead():
    """Root groups `warhead` (charred re-entry cone + base) and `glow` (hot nose tip). Nose +Z at z = +12 px."""
    m = Model("mirv_warhead", seed=95, kind="projectile")
    g = m.group("warhead", (0, 0, 0))
    round_body(g, "shell", [(-12.0, 5.0), (-11.0, 5.2), (-2.0, 3.6), (5.0, 2.3), (9.5, 1.3)], "heatshield",
               {"hot": 2.0})
    g.box("base", (-3.8, -3.8, -13.2), (3.8, 3.8, -12.0), "gunmetal", faces={"north": "bore", "south": None})
    for k, rot in enumerate((0.0, 90.0)):
        g.box(f"strake{k}", (-5.6, -0.25, -11.5), (5.6, 0.25, -7.5), "steel", rot=(0.0, 0.0, 45.0 + rot),
              origin=(0, 0, -9.5))
    gl = m.group("glow", (0, 0, 0))
    gl.taper_z("nose_tip", (-1.5, 1.5, -1.5, 1.5, 9.0), (-0.6, 0.6, -0.6, 0.6, 11.8), "glow", faces={"north": None})
    return m


# ---------------------------------------------------------------------------------------------------------
# a'. Jupiter ring station (plasma cannon) for the cannon cinematic
# ---------------------------------------------------------------------------------------------------------
def jupiter_station():
    """Root groups `station` (hub, barrel, ring, solar wings, radiators) and `glow` (5 accelerator coils,
    plasma muzzle, beacon: pulse them while charging). Muzzle +Z at z = +83 px (barrel axis x = y = 0)."""
    m = Model("jupiter_station", seed=96, kind="projectile")
    g = m.group("station", (0, 0, 0))
    white = {"ramp": "white", "base": 3, "panels": [("z", 8, 0.0), ("x", 12, 0.0), ("y", 12, 0.0)]}
    round_body(g, "hub", [(-30.0, 12.0), (6.0, 12.0), (12.0, 8.0)], "panelled", white)
    round_body(g, "spine", [(-46.0, 7.0), (-30.0, 7.0)], "panelled",
               {"ramp": "steel", "base": 2, "panels": [("z", 4, 0.0)]}, ends=(True, False))
    for k, (sx, sy) in enumerate(((1, 1), (-1, 1), (1, -1), (-1, -1))):
        cx, cy = 3.4 * sx, 3.4 * sy
        g.taper_z(f"thruster{k}", (cx - 2.6, cx + 2.6, cy - 2.6, cy + 2.6, -52.0),
                  (cx - 1.6, cx + 1.6, cy - 1.6, cy + 1.6, -46.0), "gunmetal", faces={"north": "bore", "south": None})
    round_body(g, "barrel", [(12.0, 4.5), (76.0, 4.5)], "panelled",
               {"ramp": "gunmetal", "base": 3, "panels": [("z", 6, 0.0)]}, ends=(False, False))
    g.box("rail", (4.0, -1.5, 13.0), (6.0, 1.5, 77.0), "steel", mirror=True, faces={"north": None})
    g.box("rail_top", (-1.5, 4.0, 13.0), (1.5, 6.0, 77.0), "steel", faces={"north": None})
    round_body(g, "muzzle", [(76.0, 6.8), (82.0, 6.8)], "panelled", {"ramp": "gunmetal", "base": 2},
               ends=(False, True))
    # capacitor banks around the hub
    g.box("capacitor", (12.0, -5.0, -24.0), (17.0, 5.0, -2.0), "gold", mirror=True, faces={"west": None})
    g.box("capacitor_top", (-5.0, 12.0, -24.0), (5.0, 17.0, -2.0), "gold", faces={"down": None})
    g.box("capacitor_bottom", (-5.0, -17.0, -24.0), (5.0, -12.0, -2.0), "gold", faces={"up": None})
    # habitat ring (octagon about the Z axis) + spokes
    ap, wd, z0, z1 = 36.0, 6.0, -15.0, -8.0
    side = 2 * ap * math.tan(math.pi / 8) + 0.4
    ring = {"ramp": "white", "base": 3, "panels": [("z", 4, 0.0)]}
    for k, rot in enumerate((0.0, 45.0)):
        tag = "ad"[k]
        kw = dict(params=dict(ring), rot=(0.0, 0.0, rot), origin=(0.0, 0.0, (z0 + z1) / 2))
        g.box(f"ring_{tag}u", (-side / 2, ap - wd / 2, z0), (side / 2, ap + wd / 2, z1), "panelled", **kw)
        g.box(f"ring_{tag}d", (-side / 2, -ap - wd / 2, z0), (side / 2, -ap + wd / 2, z1), "panelled", **kw)
        g.box(f"ring_{tag}l", (ap - wd / 2, -side / 2, z0), (ap + wd / 2, side / 2, z1), "panelled", **kw)
        g.box(f"ring_{tag}r", (-ap - wd / 2, -side / 2, z0), (-ap + wd / 2, side / 2, z1), "panelled", **kw)
    g.box("spoke_x", (12.0, -1.0, -13.0), (33.0, 1.0, -10.0), "steel", mirror=True)
    g.box("spoke_up", (-1.0, 12.0, -13.0), (1.0, 33.0, -10.0), "steel")
    g.box("spoke_dn", (-1.0, -33.0, -13.0), (1.0, -12.0, -10.0), "steel")
    # solar wings on trusses along +-X
    g.box("truss", (39.0, -1.0, -26.0), (98.0, 1.0, -22.0), "frame", mirror=True, faces={"west": None})
    g.box("solar_in", (44.0, -0.5, -42.0), (69.0, 0.5, -6.0), "solar", mirror=True)
    g.box("solar_out", (72.0, -0.5, -42.0), (97.0, 0.5, -6.0), "solar", mirror=True)
    # radiators above and below the spine
    g.box("radiator_up", (-0.6, 7.0, -46.0), (0.6, 30.0, -32.0), "radiator", faces={"down": None})
    g.box("radiator_dn", (-0.6, -30.0, -46.0), (0.6, -7.0, -32.0), "radiator", faces={"up": None})
    # comm mast + dish on the ring
    g.box("mast", (-0.8, 39.0, -12.5), (0.8, 46.0, -10.5), "steel", faces={"down": None})
    g.box("dish", (-6.0, 44.0, -10.5), (6.0, 54.0, -9.5), "dish", params={"front": "south"})

    gl = m.group("glow", (0, 0, 0))
    for k, zc in enumerate((19.0, 30.0, 41.0, 52.0, 63.0)):
        round_body(gl, f"coil{k}", [(zc - 2.2, 7.6), (zc + 2.2, 7.6)], "coil", {"ramp": "electric", "base": 3})
    glow_quad(gl, "muzzle_plasma", (-5.2, -5.2, 82.0), (5.2, 5.2, 82.6), "south", "plasma_lens")
    gl.box("beacon", (-1.2, 54.0, -11.2), (1.2, 56.0, -8.8), "beacon_light")
    return m


def models():
    return [mothership(), meteor_rock(), cruise_missile(), mirv_missile(), mirv_warhead(), jupiter_station()]


# V6 detail pass (child cubes only, see specs/detail_v6.py)
from specs import detail_v6 as _v6  # noqa: E402
models = _v6.wrap(models)
