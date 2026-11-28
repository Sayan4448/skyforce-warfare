"""Corbeau: stealth flying wing with a double-W saw-tooth trailing edge. Part names/pivots:
docs/V2-CONTRACT.md section 4. No rudder, no afterburner; elevator_left/right are the outer elevons.

Planform (px): leading edge z = 32 - 0.65|x|; every trailing-edge segment is parallel to one of the
leading edges (slope +-0.65), as on real stealth wings. Semi-span 72 px (4.5 blocks).
"""
from sfspec import Model
from decals import decal, ROUNDEL_7, recolor, LOWVIS
from specs.parts import nose_gear, main_gear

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

    body = m.group("body", (0, 0, 0))
    # wing: spanwise strips, flat underside, thickness tapering to the tips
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
        body.taper_x(f"wing_{k}", (xa, Y0, top(xa), za, le(xa)), (xb, Y0, top(xb), zb, le(xb)), "stealth",
                     faces=faces, mirror=True)
    # centre body: bay and cockpit hump, sloped sides (top narrower than the base) to blend into the wing
    body.hexa("hump", lambda ix, iy, iz: (
        (1 if ix else -1) * [[7, 12], [4, 8]][iy][iz], [13, [15.0, 20.8][iz]][iy], [-38, 2][iz]),
        "stealth", faces={"down": None})
    body.hexa("hump_mid", lambda ix, iy, iz: ((1 if ix else -1) * [12, 8][iy], [13, 20.8][iy], [2, 8][iz]),
              "stealth", faces={"down": None, "south": None})
    # engine humps: intakes on top at the front, flat nozzle slots that follow the trailing edge
    body.hexa("engine", lambda ix, iy, iz: (
        [[[8.3, 17.3], [7.5, 18.1]], [[9.3, 16.3], [8.5, 17.1]]][iy][iz][ix],
        [Y0, [14.8, 16.6][iz]][iy],
        te([[8.3, 17.3], [9.3, 16.3]][iy][ix]) + 1.0 if iz == 0 else 0.0), "stealth",
        faces={"down": None, "south": "intake", "north": "intake"}, mirror=True)

    # canopy: sloping cockpit roof with four windows, hinged at its rear edge
    can = m.group("canopy", (0, 20.8, 8))
    can.hexa("cockpit_roof", lambda ix, iy, iz: (
        (1 if ix else -1) * [[12, 6], [8, 4]][iy][iz], [13, [20.8, 15.2][iz]][iy], [8, 27][iz]),
        "cockpit_windows", faces={"down": None, "north": None},
        params={"win_z1": 22, "win_depth": 6, "win_x": [(-5.5, -3), (-2.5, -0.3), (0.3, 2.5), (3, 5.5)]})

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
