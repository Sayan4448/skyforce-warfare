"""Faucon: delta-wing fighter. Part names/pivots: docs/V1-CONTRACT.md section 4 (scaled x1.5 in V3).

V3: open cockpit tub around the seat (0, 0.75, 1.3) -> (0, 1.125, 1.95) once scaled, root group `cockpit`
(seat, side stick, throttle, panel with screens, HUD) and a bubble canopy of glass_* elements with thin frames.
"""
from sfspec import Model
from decals import decal, ROUNDEL_11, ROUNDEL_7, BOLT, text_bitmap
from scales import scale_of
from specs import cockpit as ck

Y0, Y1 = 9.6, 23.6  # fuselage bottom / top (px)
SEAT = (0.0, 0.75, 1.3)  # V1 contract seat (blocks, unscaled)
Z0 = 16.0  # rear edge of the cockpit opening = canopy hinge z (px)


def models():
    number = text_bitmap("07")
    m = Model("faucon", seed=7, mat_params={
        "jet": {"panels": [("z", 16, 0)], "camo_scale": 20.0, "camo_cut": 0.55},
    }, decals=[
        decal(ROUNDEL_11, (28, 14.35, -28), "up", flipv=True, only="wing"),
        decal(ROUNDEL_11, (-28, 14.35, -28), "up", flipv=True, only="wing"),
        decal(ROUNDEL_7, (0.85, 31, -40.5), "east", only="fin"),
        decal(ROUNDEL_7, (-0.85, 31, -40.5), "west", only="fin"),
        # numbers on the intakes: the nose's right side carries the gun (mount -0.45, 0.95, 2.6)
        decal(number, (11.33, 15.4, 8), "east", tol=1.5, only="intake"),
        decal(number, (-11.33, 15.4, 8), "west", tol=1.5, only="intake"),
        decal(BOLT, (5.6, 16.4, 41), "east", tol=2.0, only="nose"),
    ])

    f = ck.SeatFrame(SEAT, scale_of("faucon"))
    z1 = f.z(0.95)  # front edge of the opening (under the glare shield)
    body = m.group("body", (0, 0, 0))
    wing_panels = {"panels": [("z", 16, 0), ("x", 12, 1)]}
    # fuselage: rear piece, hollow cockpit section (floor + side walls up to the sill), front piece
    body.box("fuselage", (-7, Y0, -40), (7, Y1, Z0), "jet", faces={"south": "cockpit"})
    ck.hull_section(body, f, Z0, z1, (7, Y0), (7, Y0), "jet")
    body.box("fuselage_front", (-7, Y0, z1), (7, Y1, 34), "jet", faces={"north": "cockpit"})
    body.taper_z("nose", (-7, 7, Y0, Y1, 34), (-3.5, 3.5, 12.6, 19.6, 50), "jet", faces={"north": None})
    body.taper_z("radome", (-3.5, 3.5, 12.6, 19.6, 50), (-1, 1, 15, 17, 57.6), "gunmetal", faces={"north": None})
    body.box("pitot", (-0.5, 15.5, 57.6), (0.5, 16.5, 62), "steel", faces={"north": None})
    body.taper_z("tail_cone", (-5, 5, 11, 21, -50), (-7, 7, Y0, Y1, -40), "jet", faces={"south": None})
    body.box("spine", (-3.5, Y1, -40), (3.5, 27.6, Z0), "jet", faces={"down": None})
    body.taper_z("spine_tail", (-2, 2, Y1, 25.0, -50), (-3.5, 3.5, Y1, 27.6, -40), "jet",
                 faces={"down": None, "south": None})
    body.box("antenna", (-0.5, 27.6, -12), (0.5, 30.6, -10), "frame", faces={"down": None})
    # intakes (left, mirrored to right)
    body.taper_z("intake", (7, 9.5, 11, 18, -14), (7, 12.5, 11, 20.5, 22), "jet",
                 faces={"south": "intake", "west": None}, mirror=True)
    # cropped delta wings: the tip chord is long enough that the missile mounts (x = +-30.4, z = -9.6)
    # sit under the leading edge
    body.taper_x("wing", (7, 12.6, 14.6, -41.6, 9.6), (44, 13.1, 14.1, -41.6, -22), "jet",
                 faces={"west": None}, params=wing_panels, mirror=True)
    body.box("wingtip", (44, 12.6, -42), (45.5, 14.6, -23), "jet", faces={"west": None}, mirror=True)
    body.box("navlight", (44, 12.9, -23), (45.5, 14.3, -22), "red", faces={"west": None, "north": None})
    # right wingtip nav light is green-teal: hand-placed (mirror would copy red)
    body.box("navlight_r", (-45.5, 12.9, -23), (-44, 14.3, -22), "teal", faces={"east": None, "north": None})
    # vertical fin (fixed part)
    body.taper_y("fin", (-1, 1, -48, -30, Y1), (-0.75, 0.75, -48, -42, 40), "jet",
                 faces={"down": None}, params={"panels": [("z", 16, 0)]})
    body.box("fin_cap", (-1, 40, -48), (1, 41.5, -42), "gunmetal")
    # nozzle ring + dark core
    body.box("nozzle_top", (-5, 19, -57.6), (5, 21, -50), "nozzle", faces={"down": "soot", "south": None})
    body.box("nozzle_bottom", (-5, 11, -57.6), (5, 13, -50), "nozzle", faces={"up": "soot", "south": None})
    body.box("nozzle_side", (3, 13, -57.6), (5, 19, -50), "nozzle", faces={"west": "soot", "south": None,
                                                                       "up": None, "down": None}, mirror=True)
    body.box("nozzle_core", (-3, 13, -51), (3, 19, -50), "soot", faces={"south": None})

    # bubble canopy (hinged at the rear), sized around the seated player; interior under it
    can = m.group("canopy", (0, 21.6, Z0))
    ck.canopy(can, f, z_rear=f.rel_z(Z0 + 0.3), rear=(0.45, ck.RIM, 3.5 * f.s / 16, f.rel_y(27.6)),
              z_main=-0.30, z_bow=0.12, z_ws=1.08, ws=(0.45, ck.RIM, 0.22, f.rel_y(Y1) + 0.06))
    ck.interior(m, f, z_rear=f.rel_z(Z0), z_front=0.95)

    # control surfaces
    el = m.group("elevator_left", (17.6, 15.2, -48))
    stab = el.taper_x("stab_l", (5, 14.2, 16.2, -56, -40), (29, 14.7, 15.7, -57.6, -51), "jet",
                      faces={"west": None}, params=wing_panels)
    er = m.group("elevator_right", (-17.6, 15.2, -48))
    er.mirror_of(stab, "stab_r")
    rud = m.group("rudder", (0, 25.6, -48))
    rud.taper_y("rudder_surface", (-0.9, 0.9, -56, -48, 24.6), (-0.6, 0.6, -54.5, -48, 40), "jet",
                params={"panels": []})

    # landing gear (wheels touch y = 0)
    gear = m.group("gear", (0, 0, 0))
    gf = gear.group("gear_front", (0, 9.6, 35.2))
    gf.box("strut_front", (-0.75, 3, 34.45), (0.75, 9.6, 35.95), "steel")
    gf.box("wheel_front", (-1.5, 0, 32.2), (1.5, 6, 38.2), "wheel", params={"radius": 3.0, "rim": "steel"})
    gl = gear.group("gear_left", (14.4, 9.6, -6.4))
    strut = gl.box("strut_left", (13.65, 3.5, -7.15), (15.15, 12.7, -5.65), "steel")
    wl = gl.box("wheel_left", (12.9, 0, -9.9), (15.9, 7, -2.9), "wheel", share="main_wheel",
                params={"radius": 3.5, "rim": "steel"})
    gr = gear.group("gear_right", (-14.4, 9.6, -6.4))
    gr.mirror_of(strut, "strut_right")
    gr.mirror_of(wl, "wheel_right")

    # engine effects (root groups, rendered by Java only when needed)
    glow = m.group("nozzle_glow", (0, 16, -56))
    glow.box("glow_disc", (-2.9, 13.1, -51.6), (2.9, 18.9, -51.1), "glow",
             faces={f: None for f in ("east", "west", "up", "down", "south")})
    ab = m.group("afterburner", (0, 16, -56))
    ab.taper_z("flame", (-1.2, 1.2, 14.8, 17.2, -81.6), (-3.4, 3.4, 12.6, 19.4, -55), "flame")
    return [m]


# V6 detail pass (child cubes only, see specs/detail_v6.py)
from specs import detail_v6 as _v6  # noqa: E402
models = _v6.wrap(models)
