"""Marteau: straight-wing ground-attack jet with high rear engine pods and an H tail.
Part names/pivots: docs/V2-CONTRACT.md section 4.

The nose carries only a dark gun port: the rotary barrels are the heavy_gun weapon model, mounted at
(0, 0.7, 3.6). Twin fins: root groups rudder_left / rudder_right (hinge at each rudder's leading edge).
Elevators are trailing-edge surfaces of a fixed stabiliser (pivot on the hinge line).
V3 (scale x1.5): high armoured tub around the seat (0, 1.1, 2.0) -> (0, 1.65, 3.0) with raised sills and a coaming,
centre stick, bubble canopy of glass_* elements over an avionics deck.
"""
from sfspec import Model
from decals import decal, ROUNDEL_9, ROUNDEL_7, text_bitmap
from scales import scale_of
from specs import cockpit as ck
from specs.parts import nose_gear, main_gear, glow_quad

Y0 = 9.6
Y1 = 25.0  # fuselage top
SEAT = (0.0, 1.1, 2.0)
Z0 = 22.0  # canopy hinge = rear of the cockpit tub
NOSE_R, NOSE_F = (7.5, Y0, 25.0, 40.0), (5.0, 11.0, 20.0, 54.0)  # nose taper (half-width, bottom, top, z)


def nose_at(z):
    t = (z - NOSE_R[3]) / (NOSE_F[3] - NOSE_R[3])
    return tuple(a + (b - a) * t for a, b in zip(NOSE_R[:3], NOSE_F[:3]))
EX, EY = 14.4, 27.2  # engine pod centre (contract: +-0.9, 1.7, -2.0)
WING_PANELS = {"panels": [("z", 16, 0), ("x", 12, 1)]}


def models():
    number = text_bitmap("56")
    m = Model("marteau", seed=56, mat_params={
        "camo3": {"panels": [("z", 16, 0)], "camo_scale": 17.0},
    }, decals=[
        decal(ROUNDEL_9, (40, 13.5, 1), "up", flipv=True, only="wing"),
        decal(ROUNDEL_9, (-40, 13.5, 1), "up", flipv=True, only="wing"),
        decal(ROUNDEL_7, (25.3, 27, -53.5), "east", tol=1.5, only="fin"),
        decal(ROUNDEL_7, (-25.3, 27, -53.5), "west", tol=1.5, only="fin"),
        decal(number, (6.8, 17, 44), "east", tol=1.5, only="nose"),
        decal(number, (-6.8, 17, 44), "west", tol=1.5, only="nose"),
    ])

    f = ck.SeatFrame(SEAT, scale_of("marteau"))
    z1, zws = f.z(0.95), f.z(1.08)
    body = m.group("body", (0, 0, 0))
    # fuselage: blunt nose with the gun port low on the centreline, long tapering tail boom; hollow tub from the
    # canopy hinge to the panel, sills raised above the fuselage top
    body.box("fuselage", (-7.5, Y0, -20), (7.5, Y1, Z0), "camo3", faces={"south": "cockpit", "north": None})
    ck.hull_section(body, f, Z0, 40, (7.5, Y0), (7.5, Y0), "camo3")
    w1, b1, t1 = nose_at(z1)
    ck.hull_section(body, f, 40, z1, (7.5, Y0), (w1, b1), "camo3", name="pit_nose")
    body.taper_z("nose", (-w1, w1, b1, t1, z1), (-5, 5, 11, 20, 54), "camo3", faces={"north": "cockpit"})
    ck.coaming(body, f, z1, zws + 0.4, zws + 5.0, lambda z: nose_at(z)[0::2], "camo3")
    body.box("gun_port", (-3, 8.6, 46), (3, 14, 57), "gunmetal", faces={"south": "bore"}, params={"rim": "gunmetal"})
    body.taper_z("boom", (-4, 4, 12.6, 21, -52), (-7.5, 7.5, Y0, 25, -20), "camo3", faces={"south": None})
    body.box("tail", (-4, 12.6, -60), (4, 21, -52), "camo3", faces={"south": None})
    # hump behind the canopy
    body.taper_z("dorsal", (-3.5, 3.5, 25, 26, -4), (-5, 5, 25, 33, 22), "camo3", faces={"down": None, "south": None})
    body.box("antenna", (-0.5, 26, -12), (0.5, 29, -10), "frame", faces={"down": None})
    # straight thick wing: flat centre section, outer panels with dihedral and drooped tips
    body.box("wing_root", (7.5, Y0, -10), (24, 13.6, 12), "camo3", faces={"west": None, "east": None},
             params=WING_PANELS, mirror=True)
    body.taper_x("wing", (24, Y0, 13.6, -10, 12), (56, 11.2, 13.4, -7, 8), "camo3", faces={"west": None},
                 params=WING_PANELS, mirror=True)
    body.box("wingtip", (56, 10.2, -7.5), (57.5, 13, 8.5), "camo3", faces={"west": None}, mirror=True)
    body.box("navlight", (56, 10.6, 8.5), (57.5, 12, 9.5), "red", faces={"north": None})
    body.box("navlight_r", (-57.5, 10.6, 8.5), (-56, 12, 9.5), "teal", faces={"north": None})
    # main gear pods under the wing (wheels half out, as on the real thing)
    body.box("pod", (16.6, 6.4, -4), (22.6, 10, 12), "camo3", faces={"up": None}, mirror=True)
    body.taper_z("pod_nose", (16.6, 22.6, 6.4, 10, 12), (17.6, 21.6, 7.4, 10, 17), "camo3",
                 faces={"north": None, "up": None}, mirror=True)
    body.taper_z("pod_tail", (18.1, 21.1, 8, 10, -8), (16.6, 22.6, 6.4, 10, -4), "camo3",
                 faces={"south": None, "up": None}, mirror=True)
    # engine pods on short pylons above the rear fuselage
    body.box("eng_pylon", (6, 23, -36), (10, 27, -26), "camo3", faces={"west": None}, mirror=True)
    body.box("nacelle", (EX - 5.2, EY - 5.2, -42), (EX + 5.2, EY + 5.2, -22), "camo3", mirror=True)
    body.box("nacelle_band", (EX - 4.2, EY - 6.2, -41.5), (EX + 4.2, EY + 6.2, -22.5), "camo3", mirror=True)
    body.box("intake_lip", (EX - 5.6, EY - 5.6, -22), (EX + 5.6, EY + 5.6, -20.5), "metal",
             faces={"south": "fan", "north": None}, mirror=True)
    body.taper_z("exhaust", (EX - 3, EX + 3, EY - 3, EY + 3, -48), (EX - 4.2, EX + 4.2, EY - 4.2, EY + 4.2, -42),
                 "nozzle", faces={"north": "soot", "south": None}, mirror=True)
    # fixed stabiliser and H-tail fins at its tips
    body.taper_x("stab", (4, 17, 19, -57, -45), (24, 17.4, 18.6, -57, -49), "camo3", faces={"west": None},
                 params=WING_PANELS, mirror=True)
    body.taper_y("fin", (23.2, 25.2, -58, -47, 11), (23.4, 25, -59, -50, 37.6), "camo3",
                 params={"panels": [("z", 16, 0)]}, mirror=True)
    body.box("fin_cap", (23.2, 37.6, -59.5), (25.2, 38.4, -50), "camo3", mirror=True)

    # bubble canopy hinged at the rear, over the hump; centre stick (side consoles hold the throttles)
    can = m.group("canopy", (0, 25, Z0))
    ck.canopy(can, f, z_rear=f.rel_z(Z0 + 0.3), rear=(ck.W_RIM, ck.RIM, 5.3 * f.s / 16, f.rel_y(33) + 0.05),
              z_main=-0.30, z_bow=0.12, z_ws=1.08, ws=(0.45, ck.RIM, 0.22, ck.RIM + 0.14))
    ck.interior(m, f, z_rear=-0.42, z_front=0.95, side_stick=False, deck=(f.rel_z(Z0), 0.78))

    # elevators on the stabiliser trailing edge, rudders on the fins
    el = m.group("elevator_left", (13.6, 18, -57))
    elev = el.box("elevator_l", (4, 17.3, -62), (23, 18.7, -57), "camo3", params=WING_PANELS)
    er = m.group("elevator_right", (-13.6, 18, -57))
    er.mirror_of(elev, "elevator_r")
    rl = m.group("rudder_left", (24.2, 24, -58.5))
    rud = rl.taper_y("rudder_l", (23.5, 24.9, -63, -58.5, 13), (23.6, 24.8, -62.5, -58.5, 36), "camo3",
                     params={"panels": []})
    rr = m.group("rudder_right", (-24.2, 24, -58.5))
    rr.mirror_of(rud, "rudder_r")

    gear = m.group("gear", (0, 0, 0))
    nose_gear(gear, (0, Y0, 38.4), r=3.0, strut_top=10.4)
    # pivots from the contract (+-1.4, 0.6, 0.2); wheels sit inboard in the pods, clear of the bomb station
    main_gear(gear, (22.4, Y0, 3.2), r=3.5, wheel_x=19.6, strut_top=10)

    glow = m.group("nozzle_glow", (0, EY, -48))
    gd = glow_quad(glow, "glow_disc_l", (EX - 2.4, EY - 2.4, -48.6), (EX + 2.4, EY + 2.4, -48.1))
    glow.mirror_of(gd, "glow_disc_r")
    return [m]


# V6 detail pass (child cubes only, see specs/detail_v6.py)
from specs import detail_v6 as _v6  # noqa: E402
models = _v6.wrap(models)
