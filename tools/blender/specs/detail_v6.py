"""V6 detail pass: adds child cubes inside the existing groups of every model (no group, pivot or part renamed).

Each spec's models() ends with `return detail_v6.enrich(out)`; enrich() runs the per-model pass registered below
(targeted kits for the aircraft and vehicles, generic kits for weapons, projectiles and space parts).
All values are unscaled spec px (Model.apply_scale runs later). New element names start with "v6_" (or
"glass_v6_" for translucent parts, see JetRenderer.isGlass) so they never clash with V1-V5 names.
"""
from sfspec import Group

FACES6 = ("north", "east", "south", "west", "up", "down")
_PASSES = {}


def kit(*ids):
    def reg(fn):
        for i in ids:
            _PASSES[i] = fn
        return fn
    return reg


def wrap(models_fn):
    """`models = detail_v6.wrap(models)` at the end of a spec module."""
    return lambda *a, **k: enrich(models_fn(*a, **k))


def enrich(models):
    for m in models:
        fn = _PASSES.get(m.id)
        if fn:
            fn(m)
    return models


# -- lookup ----------------------------------------------------------------------------------------------------
def grp(m, name):
    for g in m.groups():
        if g.name == name:
            return g
    raise KeyError(f"{m.id}: no group {name}")


def has_grp(m, name):
    return any(g.name == name for g in m.groups())


def el(m, name):
    for e in m.elems():
        if e.name == name:
            return e
    raise KeyError(f"{m.id}: no element {name}")


def has_el(m, name):
    return any(e.name == name for e in m.elems())


def only(face):
    """faces dict keeping a single face (thin plates, glow quads)."""
    return {f: None for f in FACES6 if f != face}


# -- generic shapes -----------------------------------------------------------------------------------------------
def ring_z(g, name, cx, cy, hw, hh, t, z0, z1, mat, mirror=False):
    """Square ring around the Z axis: outer half sizes hw/hh, wall t, from z0 to z1 (4 boxes)."""
    g.box(name + "_t", (cx - hw, cy + hh - t, z0), (cx + hw, cy + hh, z1), mat, mirror=mirror)
    g.box(name + "_b", (cx - hw, cy - hh, z0), (cx + hw, cy - hh + t, z1), mat, mirror=mirror)
    g.box(name + "_e", (cx + hw - t, cy - hh + t, z0), (cx + hw, cy + hh - t, z1), mat, mirror=mirror)
    g.box(name + "_w", (cx - hw, cy - hh + t, z0), (cx - hw + t, cy + hh - t, z1), mat, mirror=mirror)


def steps_z(g, name, cx, cy, hw, hh, z0, step_len, n, shrink, mat, sign=1, mirror=False, last_mat=None):
    """n boxes along +Z (sign=1) or -Z, each `shrink` px smaller per side than the previous (stepped nose)."""
    z = z0
    for k in range(n):
        w, h = hw - k * shrink, hh - k * shrink
        if w <= 0.2 or h <= 0.2:
            break
        z2 = z + sign * step_len
        g.box(f"{name}{k}", (cx - w, cy - h, min(z, z2)), (cx + w, cy + h, max(z, z2)),
              last_mat if (last_mat and k == n - 1) else mat, mirror=mirror)
        z = z2
    return z


def bands_z(g, name, cx, cy, hw, hh, zs, mat, grow=0.25, width=0.8, mirror=False):
    """Thin collars (body bands) slightly proud of a body of half sizes hw/hh, at each z in zs."""
    for k, z in enumerate(zs):
        g.box(f"{name}{k}", (cx - hw - grow, cy - hh - grow, z - width / 2),
              (cx + hw + grow, cy + hh + grow, z + width / 2), mat, mirror=mirror)


def gear_kit(m, side_group, strut_name, wheel_names, door_mat, mirror_group=None, outboard=1):
    """Torque link, oleo collar, rounded tyre, hub caps and a gear door on one leg; copied mirrored into
    mirror_group (the right leg) when given. outboard: +1 = door on the +X side, 0 = doors on both sides."""
    g = grp(m, side_group)
    s = el(m, strut_name)
    (sx0, sy0, sz0), (sx1, sy1, sz1) = s.bounds()
    made = []
    for wn in wheel_names:
        w = el(m, wn)
        (wx0, wy0, wz0), (wx1, wy1, wz1) = w.bounds()
        r = (wy1 - wy0) / 2
        cy, cz = wy0 + r, (wz0 + wz1) / 2
        made.append(g.box(f"v6_{wn}_tyre", (wx0 + 0.2, cy - 0.6 * r, wz0 - 0.5), (wx1 - 0.2, cy + 0.6 * r, wz1 + 0.5),
                          "black"))
        made.append(g.box(f"v6_{wn}_hub_a", (wx1, cy - 0.35 * r, cz - 0.35 * r), (wx1 + 0.35, cy + 0.35 * r, cz + 0.35 * r),
                          "steel"))
        made.append(g.box(f"v6_{wn}_hub_b", (wx0 - 0.35, cy - 0.35 * r, cz - 0.35 * r), (wx0, cy + 0.35 * r, cz + 0.35 * r),
                          "steel"))
    w0 = el(m, wheel_names[0])
    top = w0.bounds()[1][1]
    made.append(g.box(f"v6_{strut_name}_link", (sx0 + 0.25, top + 0.3, sz1), (sx1 - 0.25, min(top + 2.6, sy1), sz1 + 0.7),
                      "metal"))
    collar_y = min(top + 3.0, sy1 - 0.7)
    made.append(g.box(f"v6_{strut_name}_oleo", (sx0 - 0.3, collar_y, sz0 - 0.3), (sx1 + 0.3, collar_y + 0.7, sz1 + 0.3),
                      "gunmetal"))
    dy0 = top + 1.0
    if outboard == 0:
        made.append(g.box(f"v6_{strut_name}_door", (sx1 + 0.8, dy0, sz0 - 2.2), (sx1 + 1.15, sy1, sz1 + 2.2), door_mat,
                          mirror=True))
    else:
        x0 = sx1 + 0.8 if outboard > 0 else sx0 - 1.15
        made.append(g.box(f"v6_{strut_name}_door", (x0, dy0, sz0 - 2.2), (x0 + 0.35, sy1, sz1 + 2.2), door_mat))
    if mirror_group:
        mg = grp(m, mirror_group)
        for e in made:
            if e.name.endswith(("_l", "_r")):
                continue
            mg.mirror_of(e, e.name.replace("left", "right") + "_m")


def wing_edges(g, name, root, tip, mat, le=1.6, flap=True):
    """Leading-edge cube (a slab along the swept edge, slightly proud of the skin) and a 0.5 px trailing flap.
    root/tip = (x, y0, y1, z_trailing, z_leading) at the wing root and tip (as in taper_x)."""
    (xa, ya0, ya1, ta, la), (xb, yb0, yb1, tb, lb) = root, tip
    pts = {0: (xa, ya0 - 0.15, ya1 + 0.15, la - le, la + 0.3), 1: (xb, yb0 - 0.15, yb1 + 0.15, lb - le, lb + 0.3)}
    g.hexa(name + "_le", lambda ix, iy, iz: (pts[ix][0], pts[ix][1 + iy], pts[ix][3 + iz]), mat, mirror=True)
    if flap:
        xs = (xa + 2, xb - 3)
        f = [(x - xa) / (xb - xa) for x in xs]
        ys = [(ya0 + ya1) / 2 + ((yb0 + yb1) / 2 - (ya0 + ya1) / 2) * k for k in f]
        ts = [ta + (tb - ta) * k for k in f]
        g.hexa(name + "_flap", lambda ix, iy, iz: (xs[ix], ys[ix] - 0.25 + iy * 0.5, ts[ix] - 2.2 + iz * 2.4),
               mat, mirror=True)


def nozzle_kit(m, body, glow_group, name, cx, cy, hw, hh, z_exit, core_z, mirror=False):
    """2-ring stepped nozzle (outer ring + petal ring behind the exit) and an inner emissive cube that sits in the
    throttle-driven glow group."""
    ring_z(body, f"v6_{name}_ring1", cx, cy, hw + 0.6, hh + 0.6, 0.8, z_exit + 1.5, z_exit + 4.0, "gunmetal", mirror)
    ring_z(body, f"v6_{name}_ring2", cx, cy, hw - 0.4, hh - 0.4, 0.7, z_exit - 1.2, z_exit, "nozzle", mirror)
    gg = grp(m, glow_group)
    gg.box(f"v6_{name}_core", (cx - hw * 0.35, cy - hh * 0.35, core_z - 1.4), (cx + hw * 0.35, cy + hh * 0.35, core_z),
           "glow", mirror=mirror)


def pylon(g, name, x, y_under, z0, z1, mat="metal", w=0.8, drop=1.6):
    """Store rail under a wing: pylon + sway braces + ejector shoe (mirrored)."""
    g.box(name, (x - w, y_under - drop, z0), (x + w, y_under, z1), mat, mirror=True)
    g.box(name + "_shoe", (x - w - 0.3, y_under - drop - 0.5, z0 + 1), (x + w + 0.3, y_under - drop, z1 - 1), "gunmetal",
          mirror=True)
    for k, z in enumerate((z0 + 1.5, z1 - 1.5)):
        g.box(f"{name}_brace{k}", (x - w - 1.0, y_under - drop - 0.4, z - 0.3), (x + w + 1.0, y_under - drop + 0.2, z + 0.3),
              "steel", mirror=True)


def greebles(g, name, x0, x1, z0, z1, y, mat, n=6, seed=1, size=(1.5, 3.5), h=(0.4, 1.0)):
    """Deterministic panel blocks on a horizontal surface y between x0..x1, z0..z1."""
    import random
    rng = random.Random(seed)
    for k in range(n):
        w, d = rng.uniform(*size), rng.uniform(*size)
        x = rng.uniform(x0, max(x0, x1 - w))
        z = rng.uniform(z0, max(z0, z1 - d))
        g.box(f"{name}{k}", (x, y, z), (x + w, y + rng.uniform(*h), z + d), mat)


def projectile_kit(m, body_mat="tube", band_mat="white", glow=True, canard=True, tail_mat="steel", nose_steps=2,
                   fins=True):
    """Generic munition pass on the first root group: nose steps, two body bands, 4 fins with a canard ring, and an
    emissive tail cube. Works from the bounds of all elements so it fits every V1-V4 munition."""
    g = m.root.children[0]
    if not isinstance(g, Group):
        return
    es = list(g.walk_elems())
    lo = [min(e.bounds()[0][i] for e in es) for i in range(3)]
    hi = [max(e.bounds()[1][i] for e in es) for i in range(3)]
    cx, cy = (lo[0] + hi[0]) / 2, (lo[1] + hi[1]) / 2
    L = hi[2] - lo[2]
    # body core = the elements whose z-span is large; use a quarter of the overall width as the reference radius
    core = [e for e in es if (e.bounds()[1][2] - e.bounds()[0][2]) > 0.35 * L] or es
    r = min(max(e.bounds()[1][0] - cx, e.bounds()[1][1] - cy) for e in core)
    r = max(0.6, r)
    zn = max(e.bounds()[1][2] for e in core)
    if nose_steps:
        steps_z(g, "v6_nose", cx, cy, r * 0.8, r * 0.8, zn - 0.2, max(0.6, r * 0.45), nose_steps, max(0.2, r * 0.25),
                "steel")
    zt = min(e.bounds()[0][2] for e in core)
    bands_z(g, "v6_band", cx, cy, r, r, (zt + 0.55 * (zn - zt), zt + 0.75 * (zn - zt)), band_mat, grow=0.2,
            width=max(0.5, r * 0.35))
    fl = max(1.2, 0.18 * (zn - zt))
    if fins:
        span = r * 1.9
        g.box("v6_fin_v", (cx - 0.15, cy - span, zt + 0.2), (cx + 0.15, cy + span, zt + fl), "steel")
        g.box("v6_fin_h", (cx - span, cy - 0.15, zt + 0.2), (cx + span, cy + 0.15, zt + fl), "steel")
    if canard:
        # 1 px ring tying the fin tips together (sized on the existing fins when the munition has some)
        fe = [e for e in es if "fin" in e.name and not e.name.startswith("v6_")]
        if fe:
            hw = max(max(abs(e.bounds()[1][0] - cx), abs(e.bounds()[0][0] - cx)) for e in fe)
            hh = max(max(abs(e.bounds()[1][1] - cy), abs(e.bounds()[0][1] - cy)) for e in fe)
            hw = hh = min(hw, hh) if min(hw, hh) > r * 1.2 else max(hw, hh)
            fz = min(e.bounds()[0][2] for e in fe)
        else:
            hw = hh = r * 1.9
            fz = zt + 0.2
        ring_z(g, "v6_canard", cx, cy, hw, hh, 0.3, fz, fz + 0.6, tail_mat)
    if glow:
        g.box("v6_motor", (cx - r * 0.5, cy - r * 0.5, zt - 0.6), (cx + r * 0.5, cy + r * 0.5, zt), "glow",
              faces={"north": "glow", "south": None})


# -- aircraft ------------------------------------------------------------------------------------------------------
def _jet_common_gear(m, door_mat, mains=("wheel_left",)):
    gear_kit(m, "gear_front", "strut_front", ["wheel_front"], door_mat, outboard=0)
    gear_kit(m, "gear_left", "strut_left", list(mains), door_mat, mirror_group="gear_right", outboard=1)


@kit("faucon")
def faucon(m):
    b = grp(m, "body")
    # stepped radome over the taper (z 50 -> 57.6), then the probe
    steps_z(b, "v6_radome", 0, 16.1, 3.4, 3.4, 50, 1.9, 4, 0.75, "gunmetal")
    b.box("v6_probe_base", (-0.8, 15.3, 57.4), (0.8, 16.9, 58.6), "steel")
    # 3-layer fuselage: belly keel, spine (existing) + dorsal hump and ridge (single-tail Faucon keeps a spine)
    b.box("v6_belly", (-5.6, 8.7, -38), (5.6, 9.6, 30), "jet")
    b.box("v6_hump", (-2.6, 27.6, -36), (2.6, 28.5, 10), "jet")
    b.box("v6_ridge", (-0.9, 28.5, -34), (0.9, 29.2, 4), "jet")
    # hollow intakes: lip ring, recessed dark bore, splitter plate
    ring_z(b, "v6_intake_lip", 9.9, 15.6, 3.0, 5.0, 0.7, 22, 23.6, "gunmetal", mirror=True)
    b.box("v6_intake_bore", (7.6, 11.3, 21.6), (12.2, 19.9, 22.6), "intake", mirror=True)
    b.box("v6_splitter", (6.6, 11.4, 17), (7.0, 20.2, 24.5), "metal", mirror=True)
    # wings: leading edge + trailing flap, store rails under the missile mounts
    wing_edges(b, "v6_wing", (7, 12.6, 14.6, -41.6, 9.6), (44, 13.1, 14.1, -41.6, -22), "jet")
    pylon(b, "v6_pylon", 30.4, 12.9, -16, -3)
    # 2-ring nozzle + emissive core, fin root fillet
    nozzle_kit(m, b, "nozzle_glow", "nozzle", 0, 16, 5, 5, -57.6, -51.6)
    b.box("v6_fin_fillet", (-1.4, 23.6, -46), (1.4, 25.2, -30), "jet")
    b.box("v6_beacon", (-0.6, 41.5, -46), (0.6, 42.2, -44.5), "red")
    _jet_common_gear(m, "jet")


@kit("gerfaut")
def gerfaut(m):
    b = grp(m, "body")
    steps_z(b, "v6_radome", 0, 16, 5.1, 4.1, 63.6, 1.4, 4, 0.9, "metal")
    b.box("v6_probe_base", (-0.9, 15.4, 68.5), (0.9, 17.2, 69.4), "steel")
    b.box("v6_belly", (-5.6, 8.7, -32), (5.6, 9.6, 36), "jet")
    b.box("v6_hump", (-3.0, 24.5, -40), (3.0, 25.4, 12), "jet")
    # wider LERX (swept slab from the wing root to the cockpit sides) - twin-tail Gerfaut, no dorsal ridge
    pts = {0: (17.8, 10.0), 1: (7.0, 36.0)}
    b.hexa("v6_lerx", lambda ix, iy, iz: (7.0 if ix == 0 else pts[iz][0], 21.9 + iy * 0.8, pts[iz][1] if iz else 10.0),
           "jet", mirror=True)
    ring_z(b, "v6_intake_lip", 12, 15.8, 5.2, 6.4, 0.7, 26, 27.6, "gunmetal", mirror=True)
    b.box("v6_intake_bore", (7.8, 10.2, 25.6), (16.2, 21.4, 26.6), "intake", mirror=True)
    b.box("v6_splitter", (6.6, 10.4, 20), (7.0, 21.6, 28.5), "metal", mirror=True)
    wing_edges(b, "v6_wing", (14, 12.6, 15.6, -46, 10), (48, 13.0, 14.6, -36.5, -23.5), "jet")
    pylon(b, "v6_pylon", 33, 12.8, -22, -8)
    # twin nozzles
    nozzle_kit(m, b, "nozzle_glow", "nozzle", 8, 16, 5, 5.5, -64, -57.6, mirror=True)
    # fin tips: antenna fairings + tail lights, twin fin fillets on the booms
    b.box("v6_fin_light", (13.6, 38.4, -59.2), (15.2, 39.2, -57.8), "white", mirror=True)
    b.box("v6_fin_fillet", (13.0, 21, -60), (15.8, 22.6, -36), "jet", mirror=True)
    _jet_common_gear(m, "jet")


@kit("marteau")
def marteau(m):
    b = grp(m, "body")
    # armored tub: bolted plates outside the cockpit walls and under the nose
    b.box("v6_tub", (7.5, 14, 21), (8.4, 27.2, 41), "metal", mirror=True)
    b.box("v6_tub_rim", (7.3, 27.2, 21), (8.6, 28.0, 41), "gunmetal", mirror=True)
    b.box("v6_chin_armor", (-6.4, 8.8, 22), (6.4, 9.6, 44), "metal")
    # gatling: barrel cluster ahead of the gun port with a muzzle ring and a clamp band
    for k, (x, y) in enumerate(((0, 13.4), (1.7, 12.4), (1.7, 10.4), (0, 9.4), (-1.7, 10.4), (-1.7, 12.4))):
        b.box(f"v6_barrel{k}", (x - 0.45, y - 0.45, 57), (x + 0.45, y + 0.45, 66), "gunmetal")
    ring_z(b, "v6_muzzle", 0, 11.4, 3.0, 3.0, 0.6, 64.5, 65.7, "steel")
    ring_z(b, "v6_clamp", 0, 11.4, 2.9, 2.9, 0.6, 59, 59.8, "steel")
    b.box("v6_spindle", (-0.6, 10.8, 57), (0.6, 12.0, 66.4), "steel")
    # deeper nacelles: lip ring, fan face disc + spinner, rear exhaust ring
    ring_z(b, "v6_lip", 14.4, 27.2, 6.0, 6.0, 1.0, -20.5, -19.2, "metal", mirror=True)
    b.box("v6_fan", (10.0, 22.8, -20.6), (18.8, 31.6, -20.3), "fan", mirror=True)
    b.box("v6_spinner", (13.4, 26.2, -20.3), (15.4, 28.2, -18.9), "steel", mirror=True)
    b.box("v6_spinner_tip", (13.9, 26.7, -18.9), (14.9, 27.7, -18.2), "steel", mirror=True)
    nozzle_kit(m, b, "nozzle_glow", "exhaust", 14.4, 27.2, 4.2, 4.2, -48, -48.6, mirror=True)
    # flat-bottom canopy sill rail + rocket pod nose rings
    b.box("v6_sill", (5.0, 27.9, 22), (7.6, 28.5, 42), "gunmetal", mirror=True)
    ring_z(b, "v6_pod_ring", 19.6, 8.2, 3.2, 2.0, 0.4, 16.2, 17.4, "steel", mirror=True)
    wing_edges(b, "v6_wing", (24, 9.6, 13.6, -10, 12), (56, 9.9, 13.3, -10, 12), "camo3")
    _jet_common_gear(m, "camo3")


@kit("corbeau")
def corbeau(m):
    b = grp(m, "body")
    # centre body hump: second layer + spine
    b.box("v6_hump2", (-9, 20.8, -32), (9, 21.8, 0), "stealth")
    b.box("v6_hump3", (-5, 21.8, -26), (5, 22.5, -6), "stealth")
    # recessed dorsal intakes (dark bore inset in a lip) ahead of the hump
    b.box("v6_intake_lip", (3.0, 20.8, 2.0), (10.5, 22.2, 4.5), "stealth", mirror=True)
    b.box("v6_intake_bore", (3.6, 20.4, 2.6), (9.9, 21.6, 4.6), "intake", mirror=True)
    b.box("v6_intake_ramp", (3.6, 20.8, -2.0), (9.9, 21.4, 2.0), "stealth_plain", mirror=True)
    # wing thickness taper: a thin upper skin layer on the inner three sections only (root thickest)
    for k, (x0, x1, y, z0, z1) in enumerate(((8, 16, 14.0, -36, 22), (16, 22, 13.5, -31, 18), (22, 33, 12.9, -33, 14))):
        b.box(f"v6_skin{k}", (x0, y, z0), (x1, y + 0.5, z1), "stealth", mirror=True)
    # sawtooth trailing edge: alternating teeth behind each section
    for k, (x0, x1, z) in enumerate(((0, 8, -45.1), (16, 22, -34.7), (33, 44, -45.1), (58, 72, -36))):
        b.taper_z(f"v6_tooth{k}", (x0 + 1, x1 - 1, 8.6, 9.4, z - 3.2), (x0, x1, 8.4, 9.8, z), "stealth",
                  faces={"south": None}, mirror=True)
    # flush bay doors on the belly
    b.box("v6_bay", (1.5, 7.7, -22), (7.0, 8.0, -2), "stealth_plain", mirror=True)
    # slit exhaust: soot trough behind the engines + emissive slit in the throttle-driven glow group
    b.box("v6_trough", (7.5, 12.4, -42.4), (18.1, 13.0, -38.7), "soot", mirror=True)
    grp(m, "nozzle_glow").box("v6_slit", (8.5, 13.0, -42.0), (17.1, 13.3, -39.0), "glow", faces=only("up"),
                              mirror=True)
    _jet_common_gear(m, "stealth_plain", mains=("wheel_lefta", "wheel_leftb"))


# -- helicopter --------------------------------------------------------------------------------------------------
@kit("frelon")
def frelon(m):
    b = grp(m, "body")
    # exhaust stacks (angled up and out) with soot caps
    b.box("v6_stack", (11.6, 40, -29), (15.4, 42.6, -25), "nozzle", mirror=True)
    b.box("v6_stack_cap", (12.0, 42.6, -28.6), (15.0, 43.0, -25.4), "soot", mirror=True)
    ring_z(b, "v6_intake_lip", 13.5, 36, 3.4, 4.9, 0.6, -1.5, -0.6, "gunmetal", mirror=True)
    # stub-wing pylons (rocket pods hang from the contract mounts below)
    pylon(b, "v6_pylon", 30, 19.2, -9, 9)
    b.box("v6_wing_le", (10, 19.0, 14), (42, 23.7, 15.2), "jet", mirror=True)
    # tail: fin leading edge, tail rotor guard (skid hoop under the tail rotor), boom strakes
    b.box("v6_fin_le", (-1.4, 34, -86.8), (1.4, 52, -85.6), "jet")
    b.box("v6_guard_bar", (6.6, 21.6, -113), (7.6, 22.6, -85), "steel")
    b.box("v6_guard_post_a", (6.6, 22.6, -113), (7.6, 30, -112), "steel")
    b.box("v6_guard_post_b", (6.6, 22.6, -86), (7.6, 30, -85), "steel")
    b.box("v6_strake", (6.8, 26, -80), (7.4, 27, -36), "gunmetal", mirror=True)
    b.box("v6_beacon", (-0.8, 45, -6), (0.8, 46, -4), "red")
    # rotor head: blade grips, pitch links and the rotating swashplate half
    r = grp(m, "rotor")
    for k, (a, c) in enumerate((((-2.8, 51.9, 6.2), (2.8, 53.7, 10)), ((-2.8, 51.9, -3.6), (2.8, 53.7, 0.2)),
                                ((3, 51.9, 0.4), (6.8, 53.7, 6)), ((-6.8, 51.9, 0.4), (-3, 53.7, 6)))):
        r.box(f"v6_grip{k}", a, c, "gunmetal")
    for k, (x, z) in enumerate(((2.2, 5.4), (-2.2, 1.0), (2.2, 1.0), (-2.2, 5.4))):
        r.box(f"v6_pitch_link{k}", (x - 0.3, 48.8, z - 0.3), (x + 0.3, 51.4, z + 0.3), "steel")
    r.box("v6_swash_top", (-3.4, 48.0, -0.2), (3.4, 48.8, 6.6), "steel")
    tr = grp(m, "tail_rotor")
    tr.box("v6_tr_cap", (6.8, 37.8, -99.8), (7.6, 39.0, -98.6), "steel")
    # chin turret: sensor collar, ammo box, cooling jacket
    cg = grp(m, "chin_gun")
    ring_z(cg, "v6_collar", 0, 11.1, 3.5, 2.8, 0.5, 57.6, 58.6, "steel")
    cg.box("v6_jacket", (-1.0, 10.2, 64.5), (1.0, 12.2, 67.5), "gunmetal")
    cg.box("v6_ammo_box", (-4.6, 9.2, 51.0), (-3.2, 12.8, 56.5), "olive_plain")
    sk = grp(m, "skids")
    sk.box("v6_step", (14.6, 4.0, 8), (16.6, 4.8, 14), "metal", mirror=True)


# -- ground vehicles ----------------------------------------------------------------------------------------------
def tracked_hull(m, hull, half_w, z_front, glacis_y, z_back, skirt_y=(10.0, 14.2), plate_w=None):
    h = grp(m, hull)
    pw = plate_w or half_w - 8
    # stepped glacis: two plates on the nose, each lower and narrower
    h.box("v6_glacis1", (-pw, glacis_y[0], z_front), (pw, glacis_y[1], z_front + 0.9), "army")
    h.box("v6_glacis2", (-pw + 1, glacis_y[0], z_front + 0.9), (pw - 1, (glacis_y[0] + glacis_y[1]) / 2, z_front + 1.6),
          "army")
    # side skirts over the top run, bolted
    h.box("v6_skirt", (half_w, skirt_y[0], z_back + 2), (half_w + 0.7, skirt_y[1], z_front - 2), "army", mirror=True)
    n = int((z_front - z_back - 6) // 8)
    for k in range(n + 1):
        z = z_back + 4 + k * 8
        h.box(f"v6_bolt{k}", (half_w + 0.7, skirt_y[1] - 1.4, z - 0.4), (half_w + 1.1, skirt_y[1] - 0.6, z + 0.4), "steel",
              mirror=True)
    # separate road wheels: rim + hub cap outside each painted wheel
    t = el(m, "track_0_l")
    x1 = t.bounds()[1][0]
    for k, (z, y, r) in enumerate(t.params["wheels"]):
        h.box(f"v6_rim{k}", (x1, y - 0.7 * r, z - 0.7 * r), (x1 + 0.25, y + 0.7 * r, z + 0.7 * r), "gunmetal", mirror=True)
        h.box(f"v6_hub{k}", (x1 + 0.25, y - 0.32 * r, z - 0.32 * r), (x1 + 0.6, y + 0.32 * r, z + 0.32 * r), "steel",
              mirror=True)
    return h


def turret_kit(m, tur, roof_y, x_peri, z_peri, crate, n_peri=2):
    t = grp(m, tur)
    for k in range(n_peri):
        x = x_peri + k * 3.2
        t.box(f"v6_periscope{k}", (x, roof_y, z_peri), (x + 2.2, roof_y + 1.4, z_peri + 1.2), "gunmetal")
        t.box(f"v6_periscope_lens{k}", (x + 0.3, roof_y + 0.3, z_peri + 1.2), (x + 1.9, roof_y + 1.1, z_peri + 1.4), "lens")
    (x0, y0, z0), (x1, y1, z1) = crate
    t.box("v6_crate_a", (x0, y0, z0), (x1, y1, z1), "olive_plain")
    t.box("v6_crate_b", (x0 + 0.6, y1, z0 + 0.6), ((x0 + x1) / 2, y1 + (y1 - y0) * 0.6, z1 - 0.6), "sand_plain")
    t.box("v6_strap", (x0 - 0.2, y0 - 0.2, (z0 + z1) / 2 - 0.4), (x1 + 0.2, y1 + 0.2, (z0 + z1) / 2 + 0.4), "frame")
    return t


@kit("rhino")
def rhino(m):
    tracked_hull(m, "hull", 24, 36.8, (13.6, 18.0), -36.8)
    t = turret_kit(m, "turret", 33.6, -7, 4, ((-11.5, 23.6, -35.0), (11.5, 30.5, -31)))
    t.box("v6_turret_lip", (-14.6, 21.6, -24.5), (14.6, 22.6, 12.5), "army")
    b = grp(m, "barrel")
    b.box("v6_mantlet_cover", (-6.6, 22.4, 15.4), (6.6, 33.2, 16.6), "olive_plain")
    bands_z(b, "v6_tube_band", 0, 28, 1.8, 1.8, (20, 42), "metal_dark")
    ring_z(b, "v6_brake_baffle", 0, 28, 3.4, 3.4, 0.6, 52, 53, "gunmetal")


@kit("hydre")
def hydre(m):
    tracked_hull(m, "hull", 22.4, 35.2, (12, 17.6), -35.2)
    turret_kit(m, "turret", 32, -6.5, -2, ((-9.5, 22, -31), (9.5, 28.5, -28)))
    t = grp(m, "turret")
    # boxy SAM launchers: 2x2 open tubes per box (dark recessed cores), lid hinges, warning stripes
    for k, (x, y) in enumerate(((14.2, 28.3), (17.8, 28.3), (14.2, 32.5), (17.8, 32.5))):
        ring_z(t, f"v6_tube{k}", x, y, 1.6, 1.9, 0.45, 4.4, 5.3, "army", mirror=True)
        t.box(f"v6_tube_core{k}", (x - 1.15, y - 1.45, 4.4), (x + 1.15, y + 1.45, 4.8), "bore", mirror=True)
    t.box("v6_stripe", (12.1, 25.7, 0.4), (19.9, 35.1, 1.4), "hazard", mirror=True)
    t.box("v6_hinge", (12.1, 34.8, 3.4), (19.9, 35.4, 4.4), "gunmetal", mirror=True)
    # radar: rim, feed struts, rear drive (spun by Java with the `radar` group)
    r = grp(m, "radar")
    ring_z(r, "v6_rim", 0, 38.6, 7.5, 4.5, 0.6, -17.2, -15.5, "steel")
    r.box("v6_strut_top", (-0.3, 41.2, -15.6), (0.3, 41.8, -10.8), "steel")
    r.box("v6_strut_bot", (-0.3, 35.4, -15.6), (0.3, 36.0, -10.8), "steel")
    r.box("v6_drive", (-2, 36.6, -19.8), (2, 40.6, -18.2), "gunmetal")
    g = grp(m, "guns")
    bands_z(g, "v6_barrel_band", 5.6, 28.8, 0.9, 0.9, (28, 34), "gunmetal", mirror=True)


@kit("taureau")
def taureau(m):
    h = tracked_hull(m, "hull", 24, 40, (13.6, 18.0), -40)
    # spades at the rear (folded), hydraulic rams
    h.box("v6_spade", (9, 4, -43.6), (19, 13, -42.6), "metal_dark", mirror=True)
    h.box("v6_spade_ram", (13, 13, -42.6), (15, 15, -40), "steel", mirror=True)
    turret_kit(m, "turret", 36, 1, -10, ((-14, 25.4, -47.0), (14, 31.4, -43.5)), n_peri=1)
    b = grp(m, "barrel")
    b.box("v6_recoil_sleeve", (-2.5, 27.9, 24), (2.5, 32.8, 31), "gunmetal")
    ring_z(b, "v6_brake_baffle", 0, 30.4, 3.6, 3.6, 0.6, 68, 69, "gunmetal")
    ring_z(b, "v6_brake_baffle2", 0, 30.4, 3.6, 3.6, 0.6, 71, 72, "gunmetal")
    bands_z(b, "v6_tube_band", 0, 30.35, 1.8, 1.75, (36, 56, 62), "metal_dark")


@kit("mule")
def mule(m):
    b = grp(m, "body")
    # bull bar
    b.box("v6_bull_top", (-9, 16, 31.5), (9, 17.2, 32.7), "gunmetal")
    b.box("v6_bull_post", (6.5, 8, 31.5), (7.7, 16, 32.7), "gunmetal", mirror=True)
    b.box("v6_bull_mid", (-9, 11.5, 31.6), (9, 12.3, 32.5), "gunmetal")
    # cab: mirrors, windscreen frame bottom, door hinges
    b.box("v6_mirror", (12.5, 20, 7.2), (15, 22.5, 8.0), "frame", mirror=True)
    b.box("v6_cowl", (-12, 17, 7.5), (12, 18.2, 9.5), "army")
    b.box("v6_hood_vent", (-6, 17, 12), (6, 17.6, 20), "vent")
    # spare wheel: hub + bracket
    b.box("v6_spare_hub", (-1.6, 13.4, -29.6), (1.6, 16.6, -29), "steel")
    b.box("v6_spare_bracket", (-3, 17.2, -27), (3, 18.2, -24), "gunmetal")
    b.box("v6_mud_flap", (12.2, 5.5, -27.8), (16.4, 11.5, -27.2), "black", mirror=True)
    for wg in ("wheel_fl", "wheel_rl", "wheel_fr", "wheel_rr"):
        g = grp(m, wg)
        (x0, y0, z0), (x1, y1, z1) = el(m, wg + "_a").bounds()
        cz, cy = (z0 + z1) / 2, (y0 + y1) / 2
        x = x1 if x1 > 0 else x0 - 0.5
        g.box(f"v6_{wg}_hub", (x, cy - 1.6, cz - 1.6), (x + 0.5, cy + 1.6, cz + 1.6), "steel")


# -- weapons and racks --------------------------------------------------------------------------------------------
def muzzle(g, name, cx, cy, hw, z, mat="gunmetal", depth=0.6):
    """Open tube end: thin ring proud of the face at z plus a dark recessed core."""
    ring_z(g, name, cx, cy, hw, hw, max(0.25, hw * 0.3), z, z + depth, mat)
    g.box(name + "_bore", (cx - hw * 0.7, cy - hw * 0.7, z), (cx + hw * 0.7, cy + hw * 0.7, z + 0.2), "bore")


def rack_kit(g, y_top, half, z0, z1, stripe_y):
    """Sway braces pressing on the store, an ejector shoe and a warning stripe on the pylon."""
    for k, z in enumerate((z0, z1)):
        g.box(f"v6_brace{k}", (half - 0.9, y_top - 0.9, z - 0.3), (half + 0.3, y_top + 0.2, z + 0.3), "steel", mirror=True)
    g.box("v6_shoe", (-0.7, y_top - 0.3, (z0 + z1) / 2 - 1.5), (0.7, y_top + 0.1, (z0 + z1) / 2 + 1.5), "gunmetal")
    g.box("v6_stripe", (-1.15, stripe_y, z0 - 1), (1.15, stripe_y + 0.8, z1 + 1), "hazard")


@kit("jet_gun")
def jet_gun(m):
    g = grp(m, "gun")
    muzzle(g, "v6_muzzle", 0, 0, 1.25, 11)
    bands_z(g, "v6_jacket", 0, 0, 1, 1, (4.5, 6.0, 7.5), "gunmetal", grow=0.2, width=0.5)
    g.box("v6_chute", (-0.8, -3.2, -2.6), (0.8, -2.5, 0.6), "olive_plain")


@kit("heavy_gun")
def heavy_gun(m):
    g = grp(m, "barrels")
    for k in range(7):
        (x0, y0, _), (x1, y1, _) = el(m, f"barrel_{k}").bounds()
        cx, cy = (x0 + x1) / 2, (y0 + y1) / 2
        g.box(f"v6_tip{k}", (cx - 0.7, cy - 0.7, 12.2), (cx + 0.7, cy + 0.7, 13.0), "gunmetal")
        g.box(f"v6_bore{k}", (cx - 0.35, cy - 0.35, 13.0), (cx + 0.35, cy + 0.35, 13.2), "bore")
    g.box("v6_clamp_rear", (-3.2, -3.2, -1.6), (3.2, 3.2, -0.8), "gunmetal")
    gg = grp(m, "gun")
    bands_z(gg, "v6_drum_band", 0, 0, 3.6, 3.6, (-7,), "hazard", width=1.2)
    gg.box("v6_motor", (-1.8, 3.6, -11), (1.8, 5.0, -6), "metal_dark")


@kit("rocket_pod")
def rocket_pod(m):
    g = grp(m, "pod")
    for k, (x, y) in enumerate(((0, -6.5), (2.4, -6.5), (-2.4, -6.5), (1.2, -4.4), (-1.2, -4.4), (1.2, -8.6),
                                (-1.2, -8.6))):
        muzzle(g, f"v6_tube{k}", x, y, 1.0, 8, depth=0.5)
    bands_z(g, "v6_band", 0, -6.5, 4, 4, (5.5,), "hazard", grow=0.15, width=1.2)
    bands_z(g, "v6_ring", 0, -6.5, 4, 4, (-4,), "gunmetal", grow=0.2, width=0.8)
    g.box("v6_shoe", (-1.4, -2.5, -6), (1.4, -2.0, 2), "gunmetal")


@kit("missile_pod")
def missile_pod(m):
    g = grp(m, "pod")
    rack_kit(g, -3.5, 1.5, -9, 3, -1.5)
    steps_z(g, "v6_seeker", 0, -5, 1.3, 1.3, 16.8, 0.6, 2, 0.4, "gunmetal")
    bands_z(g, "v6_band", 0, -5, 1.5, 1.5, (6, -2), "yellow", grow=0.15, width=0.6)
    ring_z(g, "v6_canard", 0, -5, 3.4, 3.4, 0.25, -12, -11.4, "white")


def _bomb_rack(m, z_body0, z_body1, z_tail, fin_hw, fin_mat, band_mat):
    g = grp(m, "rack")
    rack_kit(g, -1.5, 2.5, z_body0 + 2, z_body1 - 2, 0.6)
    bands_z(g, "v6_band", 0, -4, 2.5, 2.5, ((z_body0 + z_body1) / 2 + 2,), band_mat, grow=0.15, width=0.8)
    ring_z(g, "v6_fin_ring", 0, -4, fin_hw, fin_hw - 0.5, 0.3, z_tail, z_tail + 1, fin_mat)
    steps_z(g, "v6_nose", 0, -4, 1.8, 1.8, z_body1 + 4.5, 0.5, 1, 0.5, "tube", last_mat="steel")


@kit("bomb_rack")
def bomb_rack(m):
    _bomb_rack(m, -6, 6, -13.5, 4, "olive_plain", "yellow")


@kit("cluster_bomb_rack")
def cluster_bomb_rack(m):
    _bomb_rack(m, -8, 7, -15.5, 4.5, "white", "yellow")


@kit("orbital_beacon_rack")
def orbital_beacon_rack(m):
    g = grp(m, "rack")
    rack_kit(g, -1.5, 2.0, -3, 2, 0.6)
    ring_z(g, "v6_fin_ring", 0, -3.5, 3.5, 3.0, 0.3, -9, -8.2, "gunmetal")


@kit("flare_launcher")
def flare_launcher(m):
    g = grp(m, "launcher")
    for k, (x, y) in enumerate(((-1.8, -3.6), (0, -3.6), (1.8, -3.6), (-1.8, -1.9), (0, -1.9), (1.8, -1.9))):
        g.box(f"v6_cell{k}", (x - 0.6, y - 0.6, -4.3), (x + 0.6, y + 0.6, -4.0), "bore")
    g.box("v6_stripe", (-3.15, -1.9, -4.15), (3.15, -0.9, 4.15), "hazard")
    g.box("v6_cap", (-2.6, -4.9, -3.5), (2.6, -4.5, 3.5), "metal")


# -- projectiles ----------------------------------------------------------------------------------------------------
def _has_fins(m):
    return any("fin" in e.name for e in m.elems())


@kit("rocket_projectile", "missile_projectile")
def _guided(m):
    projectile_kit(m, glow=True, fins=not _has_fins(m), nose_steps=1)


@kit("bomb_projectile", "cluster_bomb_projectile", "napalm_bomb_projectile", "thermobaric_bomb_projectile",
     "bunker_buster_projectile", "seismic_bomb_projectile", "smoke_bomb_projectile", "shrapnel_bomb_projectile",
     "nuke_bomb_projectile", "titan_bomb_projectile", "cryo_bomb_projectile", "emp_bomb_projectile",
     "tesla_bomb_projectile", "singularity_bomb_projectile")
def _bomb(m):
    colors = {"napalm": "orange", "thermobaric": "orange", "bunker": "metal_dark", "seismic": "brass",
              "smoke": "white", "shrapnel": "red", "nuke": "yellow", "titan": "red", "cryo": "white", "emp": "teal",
              "tesla": "copper", "singularity": "black"}
    band = next((c for k, c in colors.items() if m.id.startswith(k)), "yellow")
    projectile_kit(m, band_mat=band, glow=False, fins=not _has_fins(m), nose_steps=1)
    g = m.root.children[0]
    es = list(g.walk_elems())
    lo = [min(e.bounds()[0][i] for e in es) for i in range(3)]
    hi = [max(e.bounds()[1][i] for e in es) for i in range(3)]
    cx, cy, cz = [(a + b) / 2 for a, b in zip(lo, hi)]
    r = min(hi[0] - cx, hi[1] - cy)
    if m.id.startswith("singularity"):  # orbiting halo ring around the waist
        ring_z(g, "v6_halo", cx, cy, r + 2.2, r + 2.2, 0.5, cz - 0.4, cz + 0.4, "accretion")
    elif m.id.startswith("tesla"):  # coil rings stacked along the body
        for k in range(3):
            z = lo[2] + (hi[2] - lo[2]) * (0.35 + 0.12 * k)
            ring_z(g, f"v6_coil{k}", cx, cy, r + 0.8, r + 0.8, 0.45, z - 0.3, z + 0.3, "copper")
    elif m.id.startswith(("nuke", "titan")):  # tail drag ring + nose cap ring
        ring_z(g, "v6_drag_ring", cx, cy, r + 1.0, r + 1.0, 0.5, lo[2] + 0.4, lo[2] + 1.6, "gunmetal")
    elif m.id.startswith("cryo"):
        for k, (dx, dy) in enumerate(((1, 1), (-1, 1), (1, -1), (-1, -1))):
            g.box(f"v6_frost{k}", (cx + dx * r * 0.7 - 0.4, cy + dy * r * 0.7 - 0.4, cz - 2),
                  (cx + dx * r * 0.7 + 0.4, cy + dy * r * 0.7 + 0.4, cz + 2), "ice_plain")
    elif m.id.startswith("emp"):
        ring_z(g, "v6_emitter", cx, cy, r + 0.6, r + 0.6, 0.4, cz + 1.5, cz + 2.3, "teal")


@kit("shell_projectile", "artillery_shell_projectile")
def _shell(m):
    projectile_kit(m, band_mat="copper", glow=False, fins=False, canard=False, nose_steps=0)


# -- space set (V5) ------------------------------------------------------------------------------------------------
def space_greebles(m, main, glow, panel_mat, window_mat, k_big=8, per=3, seed=6):
    """Panel blocks on top of the largest cubes, an emissive window strip on the outer side of each."""
    g, gg = grp(m, main), grp(m, glow)
    cubes = [e for e in g.children if not isinstance(e, Group) and e.kind == "cube" and not e.name.startswith("v6_")]
    vol = lambda e: (lambda lo, hi: (hi[0] - lo[0]) * (hi[1] - lo[1]) * (hi[2] - lo[2]))(*e.bounds())
    for i, e in enumerate(sorted(cubes, key=vol, reverse=True)[:k_big]):
        (x0, y0, z0), (x1, y1, z1) = e.bounds()
        if min(x1 - x0, z1 - z0) < 6:
            continue
        greebles(g, f"v6_gr{i}_", x0 + 1, x1 - 1, z0 + 1, z1 - 1, y1, panel_mat, n=per, seed=seed + i,
                 size=(1.5, min(5.0, (x1 - x0) / 3)), h=(0.5, 1.2))
        cx = (x0 + x1) / 2
        side = x1 if cx >= 0 else x0 - 0.3
        if y1 - y0 >= 3:
            ym = (y0 + y1) / 2
            gg.box(f"v6_win{i}", (side, ym - 0.4, z0 + (z1 - z0) * 0.2), (side + 0.3, ym + 0.4, z1 - (z1 - z0) * 0.2),
                   window_mat)


@kit("mothership")
def mothership(m):
    space_greebles(m, "hull", "glow", "gunmetal", "alien_glow", k_big=10)


@kit("jupiter_station")
def jupiter_station(m):
    space_greebles(m, "station", "glow", "gunmetal", "beacon_light", k_big=8, seed=11)
    g = grp(m, "station")
    for i, e in enumerate([e for e in g.children if not isinstance(e, Group) and e.mat in ("radiator", "solar")]):
        (x0, y0, z0), (x1, y1, z1) = e.bounds()
        d = [x1 - x0, y1 - y0, z1 - z0]
        thin = d.index(min(d))
        if thin != 1:
            continue
        g.box(f"v6_frame{i}a", (x0 - 0.3, y0 - 0.3, z0 - 0.3), (x1 + 0.3, y1 + 0.3, z0 + 0.5), "frame")
        g.box(f"v6_frame{i}b", (x0 - 0.3, y0 - 0.3, z1 - 0.5), (x1 + 0.3, y1 + 0.3, z1 + 0.3), "frame")


@kit("orbital_satellite")
def orbital_satellite(m):
    g = grp(m, "satellite")
    g.box("v6_pframe_a", (6, -0.7, 4.5), (22.4, 0.7, 5.3), "frame", mirror=True)
    g.box("v6_pframe_b", (6, -0.7, -5.3), (22.4, 0.7, -4.5), "frame", mirror=True)
    g.box("v6_pframe_end", (21.6, -0.7, -4.5), (22.4, 0.7, 4.5), "frame", mirror=True)
    g.box("v6_pspar", (13.7, -0.65, -4.5), (14.3, 0.65, 4.5), "frame", mirror=True)
    g.box("v6_window", (4.0, 1.0, -3.2), (4.3, 1.8, 3.2), "glow", mirror=True)
    ring_z(g, "v6_lens_ring", 0, 0, 2.9, 2.9, 0.5, 7, 8.2, "steel")
    g.box("v6_lens_glass", (-1.8, -1.8, 7.8), (1.8, 1.8, 8.1), "lens")
    ring_z(g, "v6_thruster_ring", 0, 0, 2.0, 2.0, 0.4, -7.2, -6.2, "gunmetal")


@kit("meteor_rock")
def meteor_rock(m):
    import math
    import random
    g = grp(m, "rock")
    rng = random.Random(42)
    for k in range(16):
        u, v = rng.uniform(-1, 1), rng.uniform(0, 2 * math.pi)
        s = math.sqrt(1 - u * u)
        c = (21 * s * math.cos(v), 17 * u, 1 + 26 * s * math.sin(v))
        w = rng.uniform(3, 7)
        g.box(f"v6_lump{k}", [p - w / 2 for p in c], [p + w / 2 for p in c], "rock")


@kit("cruise_missile")
def cruise_missile(m):
    g = grp(m, "missile")
    bands_z(g, "v6_band", 0, 0, 3.6, 3.6, (12, -8), "yellow", grow=0.2, width=0.8)


@kit("mirv_warhead")
def mirv_warhead(m):
    g = grp(m, "warhead")
    bands_z(g, "v6_band", 0, 0, 4.6, 4.2, (-4,), "gunmetal", grow=0.2, width=0.8)
