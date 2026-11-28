"""Corbeau: stealth flying wing with a double-W saw-tooth trailing edge. Part names/pivots:
docs/V2-CONTRACT.md section 4. No rudder, no afterburner; elevator_left/right are the outer elevons.

Planform (px): leading edge z = 32 - 0.65|x|; every trailing-edge segment is parallel to one of the
leading edges (slope +-0.65), as on real stealth wings. Semi-span 72 px (4.5 blocks).
V3 (scale x1.5): the seat (0, 0.55, 1.0) -> (0, 0.825, 1.5) sits in a tub cut through the centre wing strip,
between two sloped side fairings; a bubble canopy (glass_*) rises above the hump so only the pilot's head shows.
"""
from sfspec import Model
from decals import decal, ROUNDEL_7, recolor, LOWVIS
from scales import scale_of
from specs import cockpit as ck
from specs.parts import nose_gear, main_gear

SEAT = (0.0, 0.55, 1.0)
Z0 = 8.0  # canopy hinge = rear of the cockpit tub

Y0 = 8.0  # flat underside (contract: gear pivots y = 0.5)
K = 0.65  # edge slope
APEX = 32.0
BREAKS = [0, 8, 16, 22, 33, 44, 58, 72]
TOP = [(0, 14.5), (16, 13.5), (22, 12.9), (44, 11.5), (58, 10.6), (72, 9.6)]
ELEVON = (44, 58)  # span of the elevon cut-out; its hinge line is z = HINGE_Z
HINGE_Z = -32.0


def le(x):
    return APEX - K * x


def te(x):
    if x <= 22:
        return -45.1 + K * x
    if x <= 44:
        return -30.8 - K * (x - 22)
    return -45.1 + K * (x - 44)


def top(x):
    for (x0, y0), (x1, y1) in zip(TOP, TOP[1:]):
        if x0 <= x <= x1:
            return y0 + (y1 - y0) * (x - x0) / (x1 - x0)
    return TOP[-1][1]


def models():
    lowvis = recolor(ROUNDEL_7, LOWVIS)
    m = Model("corbeau", seed=2, mat_params={"stealth": {"slope": K}}, decals=[
        decal(lowvis, (60, 10.5, -20), "up", flipv=True, only="wing"),
        decal(lowvis, (-60, 10.5, -20), "up", flipv=True, only="wing"),
    ])

    f = ck.SeatFrame(SEAT, scale_of("corbeau"))
    z1, zws = f.z(0.95), f.z(1.08)
    yf, yr, tx = f.y(ck.FLOOR), f.y(ck.RIM), f.l(ck.TUB_W)
    body = m.group("body", (0, 0, 0))
    # wing: spanwise strips, flat underside, thickness tapering to the tips. The centre strip is cut around the
    # cockpit tub: rear part, thin floor under the tub, front part (nose)
    for k, (xa, xb) in enumerate(zip(BREAKS, BREAKS[1:])):
        in_elevon = (xa, xb) == ELEVON
        za, zb = (HINGE_Z, HINGE_Z) if in_elevon else (te(xa), te(xb))
        # joins between strips are hidden; keep the faces that the moving elevon uncovers (x = 44 and 58)
        faces = {}
        if xa < ELEVON[0] or in_elevon:
            faces["west"] = None
        if xb < ELEVON[0] or in_elevon:
            faces["east"] = None
        if xa == 0:
            faces["west"] = None
        if k == 0:
            body.taper_x("wing_0", (xa, Y0, top(xa), za, Z0), (xb, Y0, top(xb), zb, Z0), "stealth",
                         faces=dict(faces, south="cockpit"), mirror=True)
            body.box("wing_0_floor", (xa, Y0, Z0), (xb, yf, z1), "stealth",
                     faces=dict(faces, up="cockpit", north=None, south=None), mirror=True)
            body.taper_x("wing_0_nose", (xa, Y0, top(xa), z1, le(xa)), (xb, Y0, top(xb), z1, le(xb)), "stealth",
                         faces=dict(faces, north="cockpit"), mirror=True)
            continue
        body.taper_x(f"wing_{k}", (xa, Y0, top(xa), za, le(xa)), (xb, Y0, top(xb), zb, le(xb)), "stealth",
                     faces=faces, mirror=True)
    # sloped side fairings around the tub (inner face = cockpit wall), up to the sill
    body.hexa("pit_fairing", lambda ix, iy, iz: (
        tx if ix == 0 else ((12.0, 8.0)[iz] if iy == 0 else 6.6), (yf, yr)[iy], (Z0, z1)[iz]),
        "stealth", faces={"west": "cockpit", "down": None, "north": None, "south": None}, mirror=True)
    # raised nose coaming under the windscreen, sloping down to the wing apex
    ck.coaming(body, f, z1, zws + 0.4, 31.0, lambda z: (min(8.8, (APEX - z) / K - 0.3), top(0)), "stealth")
    # centre body: bay and cockpit hump, sloped sides (top narrower than the base) to blend into the wing
    body.hexa("hump", lambda ix, iy, iz: (
        (1 if ix else -1) * [[7, 12], [4, 8]][iy][iz], [13, [15.0, 20.8][iz]][iy], [-38, 2][iz]),
        "stealth", faces={"down": None})
    body.hexa("hump_mid", lambda ix, iy, iz: ((1 if ix else -1) * [12, 8][iy], [13, 20.8][iy], [2, Z0][iz]),
              "stealth", faces={"down": None})
    # engine humps: intakes on top at the front, flat nozzle slots that follow the trailing edge
    body.hexa("engine", lambda ix, iy, iz: (
        [[[8.3, 17.3], [7.5, 18.1]], [[9.3, 16.3], [8.5, 17.1]]][iy][iz][ix],
        [Y0, [14.8, 16.6][iz]][iy],
        te([[8.3, 17.3], [9.3, 16.3]][iy][ix]) + 1.0 if iz == 0 else 0.0), "stealth",
        faces={"down": None, "south": "intake", "north": "intake"}, mirror=True)

    # bubble canopy hinged at its rear edge, over the tub; avionics deck behind the seat
    can = m.group("canopy", (0, 20.8, Z0))
    ck.canopy(can, f, z_rear=f.rel_z(Z0 + 0.3), rear=(ck.W_RIM, ck.RIM, 0.35, f.rel_y(20.8) + 0.05),
              z_main=-0.30, z_bow=0.12, z_ws=1.08, ws=(0.45, ck.RIM, 0.22, ck.RIM + 0.14))
    ck.interior(m, f, z_rear=-0.42, z_front=0.95, deck=(f.rel_z(Z0), 0.78), deck_faces={"north": None})

    # elevons (hinge line parallel to X at z = -32, contract pivot +-3.0, 0.7, -2.0)
    el = m.group("elevator_left", (48, 11.2, HINGE_Z))
    ev = el.taper_x("elevon_l", (44, Y0, top(44) - 0.1, te(44), HINGE_Z), (58, Y0, top(58) - 0.1, te(58), HINGE_Z),
                    "stealth")
    er = m.group("elevator_right", (-48, 11.2, HINGE_Z))
    er.mirror_of(ev, "elevon_r")

    gear = m.group("gear", (0, 0, 0))
    nose_gear(gear, (0, Y0, 25.6), r=3.0, strut_top=8.4)
    # tandem bogies; wheels inboard of the contract pivots (+-1.4, 0.5, -0.4) to clear the missile station
    main_gear(gear, (22.4, Y0, -6.4), r=3.5, wheel_x=19.6, strut_top=8.4, tandem=8.0)

    # exhaust glow plates just behind the slanted nozzle slots (nozzles +-0.8, 0.8, -2.3)
    glow = m.group("nozzle_glow", (0, 12.8, -36.8))
    gs = glow.hexa("glow_slot_l", lambda ix, iy, iz: (
        [10.3, 15.3][ix], [10.6, 13.8][iy], te([10.3, 15.3][ix]) + 0.6 - 0.3 * (1 - iz)), "glow",
        faces={f: None for f in ("east", "west", "up", "down", "south")})
    glow.mirror_of(gs, "glow_slot_r")
    return [m]


# V6 detail pass (child cubes only, see specs/detail_v6.py)
from specs import detail_v6 as _v6  # noqa: E402
models = _v6.wrap(models)
