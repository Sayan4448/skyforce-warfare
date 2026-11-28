"""V4 special bomb projectiles (docs/V4-CONTRACT.md section 2): one model `<item id>_projectile` per BombType.

Nose +Z, centred on the origin (bomb axis on y = 0), drawn in V1 px and exported x1.25 like every projectile
(tools/blender/scales.py). Root group `bomb` holds the casing; parts meant to glow (EMP coils, Tesla spark
tips, singularity core and accretion disc) sit in a root group `glow` so a renderer may draw them full-bright.
The heavy bomb renderer loads `skyforce:<id>_projectile` and falls back to `bomb_projectile`.
"""
import math

from sfspec import Model
from decals import decal, TREFOIL, FLAME, SNOWFLAKE

# Stepped round section: rects (half-x, half-y) as fractions of the radius. The near-square rect (index 2)
# reaches an exposed end; the two others stop `inset` px short so no two end caps are ever coplanar.
ROUND = ((1.0, 0.6), (0.6, 1.0), (0.85, 0.85))
# Two-rect cross for slim bodies (first rect reaches the ends).
CROSS = ((1.0, 0.7), (0.7, 1.0))


def round_body(g, name, stations, mat, params=None, ends=(True, True), inset=0.5, profile=ROUND):
    """Body of revolution along Z through stations [(z, r), ...] (ascending z), built from overlapping
    frustums with the stepped section `profile`. Joints between stations drop their hidden caps; ends[i]
    False drops that end cap too (it is buried in another part)."""
    full = max(range(len(profile)), key=lambda t: min(profile[t]))
    n = len(stations) - 1
    for k in range(n):
        (z0, r0), (z1, r1) = stations[k], stations[k + 1]
        for t, (kx, ky) in enumerate(profile):
            a = z0 + (inset if k == 0 and ends[0] and t != full else 0.0)
            b = z1 - (inset if k == n - 1 and ends[1] and t != full else 0.0)
            faces = {}
            if k > 0 or not ends[0]:
                faces["north"] = None
            if k < n - 1 or not ends[1]:
                faces["south"] = None
            g.taper_z(f"{name}_{k}{'abc'[t]}", (-kx * r0, kx * r0, -ky * r0, ky * r0, a),
                      (-kx * r1, kx * r1, -ky * r1, ky * r1, b), mat, params=dict(params or {}), faces=faces)


def fins(g, name, z0, z1, span, mat, t=0.3):
    """Cruciform tail: one horizontal fin across, the vertical fin split above/below it (no coplanar overlap)."""
    g.box(name + "_h", (-span, -t, z0), (span, t, z1), mat)
    g.box(name + "_up", (-t, t, z0), (t, span, z1), mat)
    g.box(name + "_dn", (-t, -span, z0), (t, -t, z1), mat)


def axis_spikes(g, name, z, rb, rt, hb, ht, mat):
    """Four spikes along +-X and +-Y at height z: frustums from a hb-half base buried at radius rb to a
    ht-half tip at radius rt (base faces dropped)."""
    g.taper_x(name + "_l", (rb, -hb, hb, z - hb, z + hb), (rt, -ht, ht, z - ht, z + ht), mat, faces={"west": None})
    g.taper_x(name + "_r", (-rt, -ht, ht, z - ht, z + ht), (-rb, -hb, hb, z - hb, z + hb), mat, faces={"east": None})
    g.taper_y(name + "_u", (-hb, hb, z - hb, z + hb, rb), (-ht, ht, z - ht, z + ht, rt), mat, faces={"down": None})
    g.taper_y(name + "_d", (-ht, ht, z - ht, z + ht, -rt), (-hb, hb, z - hb, z + hb, -rb), mat, faces={"up": None})


def diag_spike(g, name, z, ang_deg, rb, rt, hb, ht, mat):
    """One spike pointing at ang_deg in the XY plane (hexahedron mesh). Corners keep the from/to order on
    every axis: the tip is the 'to' side along X when it points to +X, the side offsets follow +Y."""
    a = math.radians(ang_deg)
    d = (math.cos(a), math.sin(a))
    pv = (-d[1], d[0])
    tip_ix = 1 if d[0] > 0 else 0
    ysel = 1 if pv[1] > 0 else -1

    def fn(ix, iy, iz):
        r, h = (rt, ht) if ix == tip_ix else (rb, hb)
        s = (1 if iy else -1) * ysel
        return (d[0] * r + pv[0] * h * s, d[1] * r + pv[1] * h * s, z + (h if iz else -h))

    g.hexa(name, fn, mat, faces={("west" if tip_ix == 1 else "east"): None})


def nuke():
    """Fat, egg-shaped implosion bomb: yellow casing, black nose cap and joint band, hazard stripes on the
    tail cone, radiation trefoils, box tail shroud with yellow/black stripes."""
    paint = {"ramp": "yellow", "base": 3, "grain": 0.2, "band_base": 2,
             "bands": [(9.5, 20, "frame"), (-3.5, -2.5, "frame"), (-20, -12, "frame")],
             "hazard": [(-12, -8.5)], "seams": [7.5, -7.0]}
    m = Model("nuke_bomb_projectile", seed=61, kind="projectile", decals=[
        decal(TREFOIL, (6.5, 0, 3.0), "east", tol=1.0),
        decal(TREFOIL, (-6.5, 0, 3.0), "west", tol=1.0),
        decal(TREFOIL, (0, 6.5, 3.0), "up", tol=1.0),
    ])
    g = m.group("bomb", (0, 0, 0))
    round_body(g, "body", [(-16, 2.2), (-12, 3.6), (-9, 5.4), (-5, 6.5), (3, 6.5), (7, 6.0), (10, 4.8),
                           (12, 3.0), (13, 1.6)], "casing", paint)
    g.box("nose_plate", (-1.0, -1.0, 12.9), (1.0, 1.0, 13.5), "black", faces={"north": None})
    # box tail shroud around the cruciform fins
    s, w = 6.5, 0.8
    g.box("shroud_top", (-s, s - w, -21), (s, s, -15), "hazard")
    g.box("shroud_bottom", (-s, -s, -21), (s, -s + w, -15), "hazard")
    g.box("shroud_side", (s - w, -s + w, -21), (s, s - w, -15), "hazard", mirror=True)
    fins(g, "fin", -20.5, -13, s - w, "black", t=0.35)
    return m


def napalm():
    """Unfinned-style aluminium fire canister: rounded ends, red bands, filler caps, lugs, red igniters,
    flame pictograms, small stub fins."""
    paint = {"ramp": "bare", "base": 3, "grain": 0.2, "bands": [(-8, -6.8, "red"), (5.8, 7, "red")],
             "seams": [-10.5, 9.0]}
    m = Model("napalm_bomb_projectile", seed=62, kind="projectile", decals=[
        decal(FLAME, (3.3, 0, -0.5), "east", tol=1.0),
        decal(FLAME, (-3.3, 0, -0.5), "west", tol=1.0),
    ])
    g = m.group("bomb", (0, 0, 0))
    round_body(g, "body", [(-13, 1.4), (-12, 2.6), (-10, 3.3), (8, 3.3), (10.5, 2.8), (12.5, 1.8), (13.5, 1.0)],
               "casing", paint)
    g.box("filler_a", (-0.8, 3.0, -4.0), (0.8, 3.9, -2.5), "brass", faces={"down": None})
    g.box("filler_b", (-0.8, 3.0, 2.5), (0.8, 3.9, 4.0), "brass", faces={"down": None})
    g.box("lug_a", (-0.3, 3.0, -6.0), (0.3, 4.3, -5.0), "steel", faces={"down": None})
    g.box("lug_b", (-0.3, 3.0, 5.0), (0.3, 4.3, 6.0), "steel", faces={"down": None})
    g.box("igniter_nose", (-0.7, -0.7, 13.3), (0.7, 0.7, 14.3), "red", faces={"north": None})
    g.box("igniter_tail", (-0.7, -0.7, -14.0), (0.7, 0.7, -12.8), "red", faces={"south": None})
    fins(g, "fin", -13.5, -10.5, 4.0, "metal", t=0.25)
    return m


def thermobaric():
    """Fuel-air bomb: dark olive casing, orange rings, white band with a row of vent ports, long standoff
    probe on the nose."""
    paint = {"ramp": "olive_dark", "base": 3, "grain": 0.22,
             "bands": [(-6, -5, "orange"), (2, 3, "orange"), (-2.5, 0, "white")],
             "holes": [(-2.5, 0)], "seams": [-7.5, 4.5]}
    m = Model("thermobaric_bomb_projectile", seed=63, kind="projectile")
    g = m.group("bomb", (0, 0, 0))
    round_body(g, "body", [(-12, 1.6), (-9, 2.8), (-7, 4.0), (4, 4.0), (6.5, 3.4), (8, 2.2), (8.8, 1.2)],
               "casing", paint)
    g.box("probe", (-0.45, -0.45, 8.5), (0.45, 0.45, 15.5), "steel", faces={"north": None, "south": None})
    g.box("probe_tip", (-1.1, -1.1, 15.5), (1.1, 1.1, 16.5), "brass")
    g.box("probe_collar", (-0.8, -0.8, 11.5), (0.8, 0.8, 12.2), "orange")
    fins(g, "fin", -14.5, -9.5, 4.6, "olive_plain")
    return m


def bunker_buster():
    """Long slim penetrator: dark steel case, hardened pointed steel nose, yellow fill band, olive tail kit
    with big fins and small canards."""
    paint = {"ramp": "gunmetal", "base": 3, "grain": 0.2, "band_base": 4,
             "bands": [(9, 30, "steel"), (7.5, 9, "yellow"), (-25, -12, "olive")], "seams": [-12.5, 2.0]}
    m = Model("bunker_buster_projectile", seed=64, kind="projectile")
    g = m.group("bomb", (0, 0, 0))
    round_body(g, "body", [(-20, 1.6), (-17, 2.6), (9, 2.6), (13, 2.2), (16.5, 1.4), (19.5, 0.6), (20.5, 0.3)],
               "casing", paint, profile=CROSS)
    fins(g, "fin", -21.5, -15, 4.6, "olive_plain", t=0.3)
    fins(g, "canard", 4.5, 6.5, 3.6, "olive_plain", t=0.25)
    return m


def titan():
    """Huge blast bomb: very long sand casing, black/yellow rings, four lattice grid fins, lifting lugs."""
    paint = {"ramp": "khaki", "base": 3, "grain": 0.14,
             "bands": [(-19, -17.5, "frame"), (12, 13.5, "yellow"), (21, 30, "olive")],
             "seams": [-23, -8, 2, 17]}
    m = Model("titan_bomb_projectile", seed=65, kind="projectile")
    g = m.group("bomb", (0, 0, 0))
    round_body(g, "body", [(-30, 2.6), (-27, 4.2), (-23, 5.4), (-19, 6.0), (16, 6.0), (20, 5.4), (23.5, 4.0),
                           (26, 2.4), (27, 1.2)], "casing", paint)
    # grid fins: the lattice faces forward/back (MOAB-style), roots buried in the tail cone
    g.box("grid_top", (-4, 3.8, -26.5), (4, 12.5, -24.5), "grid_fin")
    g.box("grid_bottom", (-4, -12.5, -26.5), (4, -3.8, -24.5), "grid_fin")
    g.box("grid_side", (3.8, -4, -26.5), (12.5, 4, -24.5), "grid_fin", mirror=True)
    g.box("lug_a", (-0.6, 5.6, -6.5), (0.6, 7.0, -4.5), "steel", faces={"down": None})
    g.box("lug_b", (-0.6, 5.6, 7.5), (0.6, 7.0, 9.5), "steel", faces={"down": None})
    g.box("strake", (5.6, -0.3, -16), (7.0, 0.3, 6), "sand_plain", mirror=True, faces={"west": None})
    return m


def emp():
    """Electromagnetic pulse bomb: dark navy casing ringed by three glowing blue coils, emitter lens nose."""
    paint = {"ramp": "navy", "base": 2, "grain": 0.2, "seams": [-7.0, 6.5]}
    coil = {"ramp": "electric", "base": 3}
    m = Model("emp_bomb_projectile", seed=66, kind="projectile")
    g = m.group("bomb", (0, 0, 0))
    glow = m.group("glow", (0, 0, 0))
    round_body(g, "body", [(-11, 1.4), (-9, 2.4), (-7.5, 3.0), (6, 3.0), (8, 2.5), (9.5, 1.6), (10.2, 0.9)],
               "casing", paint)
    for k, (z0, z1) in enumerate(((-6.0, -3.5), (-1.25, 1.25), (3.5, 6.0))):
        round_body(glow, f"coil{k}", [(z0, 3.8), (z1, 3.8)], "coil", coil)
    glow.box("emitter", (-1.0, -1.0, 10.0), (1.0, 1.0, 10.9), "lens", faces={"north": None})
    fins(g, "fin", -12.5, -8, 4.2, "gunmetal")
    return m


def singularity():
    """Black-hole bomb: black end caps with violet rims joined by a 4-strut cage around a dark glowing core,
    a bright violet accretion disc around the core, black fins with violet tips."""
    case = {"ramp": "stealth", "base": 1, "grain": 0.15,
            "bands": [(-5.8, -5, "plasma"), (5.01, 5.8, "plasma")]}
    m = Model("singularity_bomb_projectile", seed=67, kind="projectile")
    g = m.group("bomb", (0, 0, 0))
    glow = m.group("glow", (0, 0, 0))
    round_body(g, "rear", [(-11, 1.6), (-9, 2.6), (-6.5, 3.6), (-5, 3.6)], "casing", case)
    round_body(g, "front", [(5, 3.6), (6.5, 3.6), (9, 2.4), (10.5, 1.0)], "casing", case)
    for sx, sy, tag in ((1, 1, "ne"), (-1, 1, "nw"), (1, -1, "se"), (-1, -1, "sw")):
        x0, x1 = sorted((2.35 * sx, 2.85 * sx))
        y0, y1 = sorted((2.35 * sy, 2.85 * sy))
        g.box("strut_" + tag, (x0, y0, -5.5), (x1, y1, 5.5), "black", faces={"north": None, "south": None})
    round_body(glow, "core", [(-4.5, 1.8), (-3, 3.0), (3, 3.0), (4.5, 1.8)], "void")
    round_body(glow, "disc", [(-0.45, 5.0), (0.45, 5.0)], "accretion", {"radius": 5.0}, inset=0.2)
    fins(g, "fin", -13, -8.5, 4.4, "stealth_plain")
    glow.box("fin_tip_l", (4.4, -0.35, -13), (5.0, 0.35, -10.5), "plasma", faces={"west": None})
    glow.box("fin_tip_r", (-5.0, -0.35, -13), (-4.4, 0.35, -10.5), "plasma", faces={"east": None})
    glow.box("fin_tip_u", (-0.35, 4.4, -13), (0.35, 5.0, -10.5), "plasma", faces={"down": None})
    glow.box("fin_tip_d", (-0.35, -5.0, -13), (0.35, -4.4, -10.5), "plasma", faces={"up": None})
    return m


def cryo():
    """Cryogenic bomb: frosted light-blue casing, navy rings, snowflakes, coolant valve, icicles."""
    paint = {"ramp": "ice", "base": 3, "grain": 0.2, "frost": 0.07,
             "bands": [(-6.5, -5.5, "navy"), (4, 5, "navy")], "seams": [-7.0, 6.0]}
    m = Model("cryo_bomb_projectile", seed=68, kind="projectile", decals=[
        decal(SNOWFLAKE, (3.2, 0, -0.75), "east", tol=1.0),
        decal(SNOWFLAKE, (-3.2, 0, -0.75), "west", tol=1.0),
    ])
    g = m.group("bomb", (0, 0, 0))
    round_body(g, "body", [(-11, 1.5), (-9, 2.6), (-7.5, 3.2), (6, 3.2), (8.5, 2.6), (10, 1.6), (10.8, 0.9)],
               "casing", paint)
    g.box("valve", (-0.6, 3.0, -3.6), (0.6, 3.9, -2.4), "steel", faces={"down": None})
    g.box("valve_knob", (-1.1, 3.9, -3.3), (1.1, 4.3, -2.7), "teal")
    for k, z in enumerate((-4.0, -1.0, 2.5)):
        ln = 3.0 if k != 1 else 2.2
        g.taper_y(f"icicle{k}", (-0.2, 0.2, z - 0.2, z + 0.2, -3.0 - ln), (-0.8, 0.8, z - 0.8, z + 0.8, -2.9),
                  "icicle", faces={"up": None})
    fins(g, "fin", -12.5, -8.5, 4.4, "ice_plain")
    return m


def tesla():
    """Tesla bomb: gunmetal tail section, big copper coil, ceramic insulator stack and a steel electrode ball
    with glowing cyan spark tips."""
    body = {"ramp": "gunmetal", "base": 3, "grain": 0.2, "bands": [(-8, -7.2, "copper")], "seams": [-5.0]}
    m = Model("tesla_bomb_projectile", seed=69, kind="projectile")
    g = m.group("bomb", (0, 0, 0))
    glow = m.group("glow", (0, 0, 0))
    round_body(g, "body", [(-11, 1.4), (-9, 2.3), (-7.5, 2.8), (-3.5, 2.8)], "casing", body, ends=(True, False))
    round_body(g, "coil", [(-3.5, 3.5), (4.5, 3.5)], "coil", {"ramp": "copper", "base": 3})
    round_body(g, "neck", [(4.5, 1.5), (8.5, 1.5)], "metal", ends=(False, False))
    for k, z in enumerate((5.2, 6.3, 7.4)):
        round_body(g, f"insulator{k}", [(z, 2.3), (z + 0.8, 2.3)], "ceramic", inset=0.2)
    round_body(g, "ball", [(8.5, 1.8), (9.5, 2.8), (12, 2.8), (13, 1.8)], "steel")
    for tag, frm, to, drop in (("l", (2.6, -0.5, 10.3), (3.4, 0.5, 11.3), "west"),
                               ("r", (-3.4, -0.5, 10.3), (-2.6, 0.5, 11.3), "east"),
                               ("u", (-0.5, 2.6, 10.3), (0.5, 3.4, 11.3), "down"),
                               ("d", (-0.5, -3.4, 10.3), (0.5, -2.6, 11.3), "up")):
        glow.box("spark_" + tag, frm, to, "lens", faces={drop: None})
    glow.box("spark_nose", (-0.5, -0.5, 12.9), (0.5, 0.5, 13.7), "lens", faces={"north": None})
    fins(g, "fin", -12.5, -8, 4.0, "gunmetal")
    return m


def seismic():
    """Earthquake bomb: long heavy dark-steel casing (blunt nose, long tail cone), red rings, raised armour
    ring, four long tail fins."""
    paint = {"ramp": "gunmetal", "base": 3, "grain": 0.22,
             "bands": [(9, 10.5, "red"), (-5.5, -4.5, "red")], "seams": [-10.0, 4.0]}
    m = Model("seismic_bomb_projectile", seed=70, kind="projectile")
    g = m.group("bomb", (0, 0, 0))
    round_body(g, "body", [(-24, 1.4), (-20, 2.4), (-14, 3.6), (-8, 4.7), (-4, 5.0), (8, 5.0), (12, 4.4),
                           (15, 3.2), (16.8, 1.6)], "casing", paint)
    round_body(g, "ring", [(-1.0, 5.45), (1.0, 5.45)], "casing", {"ramp": "metal", "base": 2})
    fins(g, "fin", -26, -14, 5.8, "metal_dark", t=0.4)
    return m


def smoke():
    """Smoke canister: grey casing with rows of emission holes, pale band, nozzle on the nose."""
    paint = {"ramp": "bare", "base": 2, "grain": 0.25, "bands": [(-1.5, 0.5, "white"), (-9.5, -8.6, "white")],
             "holes": [(-7, -3.5), (2, 5.5)], "seams": [-7.5, 6.2]}
    m = Model("smoke_bomb_projectile", seed=71, kind="projectile")
    g = m.group("bomb", (0, 0, 0))
    round_body(g, "body", [(-10.5, 1.6), (-9, 2.5), (-7.5, 3.0), (6, 3.0), (7.5, 2.7), (8.5, 2.0)], "casing", paint)
    g.box("nozzle", (-1.2, -1.2, 8.3), (1.2, 1.2, 9.0), "metal", faces={"north": None, "south": "bore"})
    fins(g, "fin", -12, -8, 3.8, "lizard_plain")
    return m


def shrapnel():
    """Fragmentation bomb: olive pre-scored casing bristling with steel spikes (two axial rows, one diagonal
    row, a nose spike), yellow band."""
    paint = {"ramp": "olive", "base": 3, "grain": 0.2, "frag": 3, "bands": [(-6.5, -5.5, "yellow")]}
    m = Model("shrapnel_bomb_projectile", seed=72, kind="projectile")
    g = m.group("bomb", (0, 0, 0))
    round_body(g, "body", [(-10.5, 1.5), (-8.5, 2.6), (-7, 3.2), (5, 3.2), (7, 2.7), (8.8, 1.6), (9.6, 0.8)],
               "casing", paint)
    axis_spikes(g, "spike_a", -4.0, 2.6, 6.0, 0.7, 0.15, "spike")
    axis_spikes(g, "spike_b", 3.5, 2.6, 6.0, 0.7, 0.15, "spike")
    for k, ang in enumerate((45, 135, 225, 315)):
        diag_spike(g, f"spike_c{k}", -0.25, ang, 3.0, 6.6, 0.7, 0.15, "spike")
    g.taper_z("spike_nose", (-0.6, 0.6, -0.6, 0.6, 9.3), (-0.12, 0.12, -0.12, 0.12, 12.5), "spike",
              faces={"north": None})
    fins(g, "fin", -12, -8, 4.2, "olive_plain")
    return m


def models():
    return [nuke(), napalm(), thermobaric(), bunker_buster(), titan(), emp(), singularity(), cryo(), tesla(),
            seismic(), smoke(), shrapnel()]


# V6 detail pass (child cubes only, see specs/detail_v6.py)
from specs import detail_v6 as _v6  # noqa: E402
models = _v6.wrap(models)
