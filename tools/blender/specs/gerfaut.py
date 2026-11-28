"""Gerfaut: twin-engine, twin-fin heavy fighter. Part names/pivots: docs/V2-CONTRACT.md section 4.

Twin fins carry one rudder each: root groups rudder_left / rudder_right (hinge at each rudder's leading edge)
instead of the Faucon's single `rudder`. Two flames in the `afterburner` root group.
V3 (scale x1.5): raised cockpit around the seat (0, 0.8, 1.8) -> (0, 1.2, 2.7): hollow tub from the canopy hinge
to the panel with an avionics deck behind the seat, coaming under the windscreen, long bubble canopy of glass_*.
"""
from sfspec import Model
from decals import decal, ROUNDEL_11, ROUNDEL_7, text_bitmap
from scales import scale_of
from specs import cockpit as ck
from specs.parts import nose_gear, main_gear, flame, glow_quad

Y0 = 9.6  # fuselage bottom (px)
Y1 = 22.0  # fuselage top
SEAT = (0.0, 0.8, 1.8)
Z0 = 16.0  # canopy hinge = rear of the cockpit tub
NOSE_R, NOSE_F = (7.0, Y0, 22.0, 30.0), (5.5, 11.5, 20.5, 50.0)  # nose taper (half-width, bottom, top, z)


def nose_at(z):
    """(half_width, bottom, top) of the nose taper at z (px)."""
    t = (z - NOSE_R[3]) / (NOSE_F[3] - NOSE_R[3])
    return tuple(a + (b - a) * t for a, b in zip(NOSE_R[:3], NOSE_F[:3]))
NZ = 8.0  # nozzle centre |x|
NY = 16.0  # nozzle centre y
WING_PANELS = {"panels": [("z", 16, 0), ("x", 12, 1)]}


def models():
    number = text_bitmap("33")
    m = Model("gerfaut", seed=33, mat_params={
        "jet": {"panels": [("z", 16, 0)], "camo_scale": 24.0, "camo_cut": 0.53,
                "light": "eagle_light", "dark": "eagle_dark"},
    }, decals=[
        decal(ROUNDEL_11, (31, 15.1, -20), "up", flipv=True, only="wing"),
        decal(ROUNDEL_11, (-31, 15.1, -20), "up", flipv=True, only="wing"),
        decal(ROUNDEL_7, (15.3, 30, -52), "east", tol=1.5, only="fin"),
        decal(ROUNDEL_7, (-15.3, 30, -52), "west", tol=1.5, only="fin"),
        decal(number, (16.3, 15.5, 12), "east", tol=1.5, only="intake"),
        decal(number, (-16.3, 15.5, 12), "west", tol=1.5, only="intake"),
    ])

    f = ck.SeatFrame(SEAT, scale_of("gerfaut"))
    z1, zws = f.z(0.95), f.z(1.08)
    body = m.group("body", (0, 0, 0))
    # fuselage, hollow cockpit section (hinge -> panel), nose, radome
    body.box("fuselage", (-7, Y0, -34), (7, Y1, Z0), "jet", faces={"south": "cockpit"})
    ck.hull_section(body, f, Z0, 30, (7, Y0), (7, Y0), "jet")
    w1, b1, t1 = nose_at(z1)
    ck.hull_section(body, f, 30, z1, (7, Y0), (w1, b1), "jet", name="pit_nose")
    body.taper_z("nose", (-w1, w1, b1, t1, z1), (-5.5, 5.5, 11.5, 20.5, 50), "jet", faces={"north": "cockpit"})
    ck.coaming(body, f, z1, zws + 0.4, zws + 4.0, lambda z: nose_at(z)[0::2], "jet")
    body.taper_z("radome", (-5.5, 5.5, 11.5, 20.5, 50), (-1.5, 1.5, 15, 17.5, 64), "metal", faces={"north": None})
    body.box("pitot", (-0.5, 15.75, 64), (0.5, 16.75, 69), "steel", faces={"north": None})
    # gun bulge on the right side of the nose (gun mount -0.5, 1.0, 3.0)
    body.box("gun_fairing", (-7.5, 13.5, 38), (-5, 18.5, 50), "jet", faces={"east": None})
    body.box("spine", (-4, 22, -44), (4, 24.5, Z0), "jet", faces={"down": None})
    body.taper_z("spine_tail", (-2, 2, 22, 23, -58), (-4, 4, 22, 24.5, -44), "jet",
                 faces={"down": None, "south": None})
    body.box("antenna", (-0.5, 24.5, -10), (0.5, 27.5, -8), "frame", faces={"down": None})
    # big rectangular intakes flaring into the engine nacelles
    body.taper_z("intake", (7, 14, Y0, 22, -34), (7, 17, Y0, 21.5, 26), "jet",
                 faces={"south": "intake", "west": None}, mirror=True)
    body.box("nacelle", (2, Y0, -56), (14, 22, -34), "jet", faces={"south": None}, mirror=True)
    body.box("keel", (-2, Y0, -62), (2, 14, -34), "jet", faces={"south": None})
    # tail booms carrying the fins and stabilators
    body.box("boom", (14, 13, -66), (17, 21, -36), "jet", mirror=True)
    # nozzle rings (exit plane z = -64), dark cores
    body.box("nozzle_top", (NZ - 5, 19.5, -64), (NZ + 5, 21.5, -56), "nozzle", faces={"down": "soot", "south": None},
             mirror=True)
    body.box("nozzle_bottom", (NZ - 5, 10.5, -64), (NZ + 5, 12.5, -56), "nozzle", faces={"up": "soot", "south": None},
             mirror=True)
    body.box("nozzle_out", (NZ + 3, 12.5, -64), (NZ + 5, 19.5, -56), "nozzle",
             faces={"west": "soot", "south": None, "up": None, "down": None}, mirror=True)
    body.box("nozzle_in", (NZ - 5, 12.5, -64), (NZ - 3, 19.5, -56), "nozzle",
             faces={"east": "soot", "south": None, "up": None, "down": None}, mirror=True)
    body.box("nozzle_core", (NZ - 3, 12.5, -57), (NZ + 3, 19.5, -56), "soot", faces={"south": None}, mirror=True)
    # wings: 45 deg leading edge, raked tips; missile station A (+-2.2, 0.75, -1.0) sits under the wing
    body.taper_x("wing", (14, 12.6, 15.6, -46, 10), (48, 13.0, 14.6, -36, -24), "jet",
                 faces={"west": None}, params=WING_PANELS, mirror=True)
    body.box("wingtip", (48, 13.0, -36.5), (49, 14.6, -23.5), "jet", faces={"west": None}, mirror=True)
    body.box("navlight", (48, 13.2, -24.5), (49.2, 14.4, -23.5), "red", faces={"west": None})
    body.box("navlight_r", (-49.2, 13.2, -24.5), (-48, 14.4, -23.5), "teal", faces={"east": None})
    # fixed stub under the wing root: missile station B (+-1.2, 0.6, 0.0) hangs from it
    body.box("pylon_stub", (18.2, 10.5, -10), (20.2, 12.9, 4), "metal", faces={"up": None}, mirror=True)
    # twin fins on the booms (x = +-0.9 blocks)
    body.taper_y("fin", (13.4, 15.4, -58, -38, 21), (13.7, 15.1, -58, -50, 37.4), "jet",
                 params={"panels": [("z", 16, 0)]}, mirror=True)
    body.box("fin_cap", (13.4, 37.4, -58.5), (15.4, 38.4, -50), "gunmetal", mirror=True)

    # long bubble canopy hinged at the rear (F-15 style), avionics deck under its rear half
    can = m.group("canopy", (0, 22, Z0))
    ck.canopy(can, f, z_rear=f.rel_z(Z0 + 0.3), rear=(ck.W_RIM, ck.RIM, 4.3 * f.s / 16, f.rel_y(24.5) + 0.04),
              z_main=-0.30, z_bow=0.12, z_ws=1.08, ws=(0.45, ck.RIM, 0.22, ck.RIM + 0.14))
    ck.interior(m, f, z_rear=-0.42, z_front=0.95, deck=(f.rel_z(Z0), 0.78))

    # all-moving stabilators (pivot mid-chord) and one rudder per fin (hinge at its leading edge)
    el = m.group("elevator_left", (25.6, 15.4, -60.8))
    stab = el.taper_x("stab_l", (17, 14.4, 16.4, -68, -48), (38, 14.9, 15.9, -68, -62), "jet",
                      faces={"west": None}, params=WING_PANELS)
    er = m.group("elevator_right", (-25.6, 15.4, -60.8))
    er.mirror_of(stab, "stab_r")
    rl = m.group("rudder_left", (14.4, 24, -58))
    rud = rl.taper_y("rudder_l", (13.7, 15.1, -63, -58, 21.5), (13.9, 14.9, -61.5, -58, 33), "jet",
                     params={"panels": []})
    rr = m.group("rudder_right", (-14.4, 24, -58))
    rr.mirror_of(rud, "rudder_r")

    # landing gear (wheels touch y = 0); main wheels sit inboard of their pivots to clear station B
    gear = m.group("gear", (0, 0, 0))
    nose_gear(gear, (0, Y0, 41.6), r=3.0, strut_top=11.5)
    main_gear(gear, (16, Y0, -9.6), r=3.5, wheel_x=13, strut_top=12.7)

    # engine effects (root groups, rendered by Java only when needed)
    glow = m.group("nozzle_glow", (0, NY, -63))
    gd = glow_quad(glow, "glow_disc_l", (NZ - 2.9, 12.6, -57.6), (NZ + 2.9, 19.4, -57.1))
    glow.mirror_of(gd, "glow_disc_r")
    ab = m.group("afterburner", (0, NY, -64))
    flame(ab, "flame_l", NZ, NY, -64)
    flame(ab, "flame_r", -NZ, NY, -64)
    return [m]


# V6 detail pass (child cubes only, see specs/detail_v6.py)
from specs import detail_v6 as _v6  # noqa: E402
models = _v6.wrap(models)
