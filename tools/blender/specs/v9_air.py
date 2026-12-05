"""V9 aircraft (docs/V9-CONTRACT.md "air"): Harfang stealth fighter and Albatros cargo plane.

IA pixels before the x1.5 jet scale (16 px = 1 block, +X = left, +Y = up, +Z = nose), like the V2 jets.
Groups follow jet/client/JetRenderer: body, canopy, gear_*, elevator_*, rudder*, nozzle_glow, afterburner,
plus prop_1..prop_4 (Albatros, spin about Z at their pivot). The Albatros ramp is its `canopy` group: hinged at
the cabin floor, it drops when nobody is aboard, exactly like a fighter canopy opens.
"""
from sfspec import Model
from specs import cockpit as ck
from specs.parts import nose_gear, main_gear, flame, glow_quad

S = 1.5  # same scale as every jet (JetType.SCALE)

# --- Harfang: twin-engine stealth fighter, canted fins, closed belly bays -----------------------------------
Y0, Y1 = 9.6, 22.0       # fuselage bottom / top
SEAT = (0.0, 0.8, 1.8)   # blocks, x1.5 = passengerPositions (0, 1.2, 2.7)
Z0 = 16.0                # canopy hinge = rear of the cockpit tub
NOSE_R, NOSE_F = (7.0, Y0, 22.0, 30.0), (5.5, 11.5, 20.5, 50.0)
NZ, NY = 7.5, 15.5       # nozzle centre |x|, y
SK = "stealth"


def nose_at(z):
    t = (z - NOSE_R[3]) / (NOSE_F[3] - NOSE_R[3])
    return tuple(a + (b - a) * t for a, b in zip(NOSE_R[:3], NOSE_F[:3]))


def harfang():
    m = Model("harfang", seed=57, scale=S, mat_params={SK: {"slope": 0.65}})
    f = ck.SeatFrame(SEAT, S)
    z1, zws = f.z(0.95), f.z(1.08)
    body = m.group("body", (0, 0, 0))
    body.box("fuselage", (-7, Y0, -40), (7, Y1, Z0), SK, faces={"south": "cockpit"})
    ck.hull_section(body, f, Z0, 30, (7, Y0), (7, Y0), SK)
    w1, b1, t1 = nose_at(z1)
    ck.hull_section(body, f, 30, z1, (7, Y0), (w1, b1), SK, name="pit_nose")
    body.taper_z("nose", (-w1, w1, b1, t1, z1), (-5.5, 5.5, 11.5, 20.5, 50), SK, faces={"north": "cockpit"})
    ck.coaming(body, f, z1, zws + 0.4, zws + 4.0, lambda z: nose_at(z)[0::2], SK)
    body.taper_z("radome", (-5.5, 5.5, 11.5, 20.5, 50), (-1, 1, 15.5, 17, 66), SK, faces={"north": None})
    # sharp chine running from the nose tip into the intake shoulders
    body.taper_z("chine", (6.5, 14, 15, 16.5, 24), (1, 2.5, 15.5, 16.5, 64), SK, mirror=True)
    body.box("spine", (-4, 22, -40), (4, 24.5, Z0), SK, faces={"down": None})
    body.taper_z("spine_tail", (-2, 2, 22, 23, -56), (-4, 4, 22, 24.5, -40), SK, faces={"down": None, "south": None})
    # slanted intakes blended into wide engine shoulders, flat 2D nozzles between the fins
    body.taper_z("intake", (7, 15, Y0 + 1, 21, -40), (7, 13.5, Y0 + 2, 20, 24), SK,
                 faces={"south": "intake", "west": None}, mirror=True)
    body.box("engine", (2, Y0, -58), (14, 21, -40), SK, faces={"south": None}, mirror=True)
    body.box("keel", (-2, Y0, -60), (2, 14, -40), SK, faces={"south": None})
    body.box("nozzle", (3, 12, -64), (12, 19, -58), "nozzle", faces={"north": "soot", "south": None}, mirror=True)
    # closed weapon bays: two long belly doors and one small door on each shoulder
    body.box("bay_door", (0.4, Y0 - 0.4, -22), (6.6, Y0, 12), "gunmetal", faces={"up": None}, mirror=True)
    body.box("side_bay", (8, Y0 + 0.6, -14), (13, Y0 + 1, 6), "gunmetal", faces={"up": None}, mirror=True)
    # diamond wings
    body.taper_x("wing", (14, 13.4, 16, -44, 14), (46, 14, 15, -34, -24), SK, faces={"west": None}, mirror=True)
    body.box("navlight", (45.6, 14.1, -25), (46.4, 14.9, -24), "red", faces={"west": None})
    body.box("navlight_r", (-46.4, 14.1, -25), (-45.6, 14.9, -24), "teal", faces={"east": None})
    # outward-canted fins
    body.taper_y("fin", (13.5, 15.5, -60, -40, 20), (19.5, 20.7, -60, -50, 36), SK, mirror=True)

    can = m.group("canopy", (0, 22, Z0))
    ck.canopy(can, f, z_rear=f.rel_z(Z0 + 0.3), rear=(ck.W_RIM, ck.RIM, 4.3 * f.s / 16, f.rel_y(24.5) + 0.04),
              z_main=-0.30, z_bow=0.12, z_ws=1.08, ws=(0.45, ck.RIM, 0.22, ck.RIM + 0.14))
    ck.interior(m, f, z_rear=-0.42, z_front=0.95, deck=(f.rel_z(Z0), 0.78))

    el = m.group("elevator_left", (24, 15, -58))
    stab = el.taper_x("stab_l", (15, 14.2, 15.8, -68, -48), (36, 14.6, 15.4, -66, -58), SK, faces={"west": None})
    m.group("elevator_right", (-24, 15, -58)).mirror_of(stab, "stab_r")
    rl = m.group("rudder_left", (17, 26, -60))
    rud = rl.taper_y("rudder_l", (13.9, 15.1, -65, -60, 21), (18.9, 20.1, -63.5, -60, 33), SK)
    m.group("rudder_right", (-17, 26, -60)).mirror_of(rud, "rudder_r")

    gear = m.group("gear", (0, 0, 0))
    nose_gear(gear, (0, Y0, 41.6), r=3.0, strut_top=11.5)
    main_gear(gear, (16, Y0, -9.6), r=3.5, wheel_x=13, strut_top=12.7)

    glow = m.group("nozzle_glow", (0, NY, -63))
    gd = glow_quad(glow, "glow_disc_l", (NZ - 4, 12.5, -58.6), (NZ + 4, 18.5, -58.1))
    glow.mirror_of(gd, "glow_disc_r")
    ab = m.group("afterburner", (0, NY, -64))
    flame(ab, "flame_l", NZ, NY, -64)
    flame(ab, "flame_r", -NZ, NY, -64)
    return m


# --- Albatros: high-wing four-turboprop cargo plane, hollow hold, rear ramp ---------------------------------
B, FL, RY, RT = 6.0, 8.0, 32.0, 34.0   # belly, floor top, ceiling, roof top
HW, IW = 14.0, 12.0                    # outer / inner half-width
SILL = 19.0                            # bottom of the cockpit windows
RAMP_Z, TAIL_Z = -50.0, -78.0
# x1.5 / 16 = passengerPositions in data/skyforce/aircraft/albatros.json: pilot front left, then left/right rows
SEATS = [(6.4, 44.8), (-6.4, 44.8), (6.4, 25.6), (-6.4, 25.6), (6.4, 10.7), (-6.4, 10.7), (6.4, -4.3), (-6.4, -4.3)]
PROPS = [62.0, 34.0, -34.0, -62.0]     # prop_1..prop_4, left tip to right tip
PROP_Y, PROP_Z = 34.5, 25.0


def albatros():
    m = Model("albatros", seed=91, scale=S, mat_params={
        "jet": {"panels": [("z", 16, 0)], "camo_scale": 30.0, "camo_cut": 0.6,
                "light": "eagle_light", "dark": "eagle_dark"}})
    body = m.group("body", (0, 0, 0))
    inside = {"west": "cockpit"}  # left wall seen from the hold (mirrored for the right wall)
    body.box("floor", (-HW, B, RAMP_Z), (HW, FL, 56), "jet", faces={"up": "cockpit"})
    body.box("roof", (-HW, RY, TAIL_Z), (HW, RT, 57), "jet", faces={"down": "cockpit"})
    body.box("wall", (IW, FL, RAMP_Z), (HW, RY, 40), "jet", faces=inside, mirror=True)
    body.taper_z("wall_tail", (IW, HW, 21, RY, TAIL_Z), (IW, HW, B, RY, RAMP_Z), "jet", faces=inside, mirror=True)
    body.taper_z("tailcone", (-4, 4, 25, 31, -98), (-HW, HW, 21, RT, TAIL_Z), "jet", faces={"south": "cockpit"})
    # flight deck: low walls, wrap-around glass, dash, short nose
    body.box("deck_wall", (IW, FL, 40), (HW, SILL, 56), "jet", faces=inside, mirror=True)
    body.box("glass_side", (IW + 0.5, SILL, 40), (HW - 0.5, RY, 54), "glass", mirror=True)
    body.box("pillar", (IW, SILL, 54), (HW, RY, 57), "frame", mirror=True)
    body.box("glass_front", (-IW, SILL, 55.5), (IW, RY, 56.5), "glass")
    body.box("glass_post", (-0.5, SILL, 55.3), (0.5, RY, 56.7), "frame")
    body.taper_z("nose", (-HW, HW, B, SILL, 56), (-7, 7, 8.5, 16, 66), "jet", faces={"north": "cockpit"})
    body.taper_z("radome", (-7, 7, 8.5, 16, 66), (-3, 3, 10.5, 14, 70), "gunmetal", faces={"north": None})
    body.box("dash", (-11, 14, 52), (11, SILL, 55.5), "cockpit", faces={"north": "instruments"})
    body.box("yoke", (5.4, 14, 49.5), (7.4, 16, 52), "frame")
    for k, (x, z) in enumerate(SEATS):
        body.box(f"seat{k}", (x - 3.5, FL, z - 3), (x + 3.5, FL + 2, z + 3), "seat")
        body.box(f"seat_back{k}", (x - 3.5, FL + 2, z - 4), (x + 3.5, FL + 12, z - 3), "seat")
    # the hold: two strapped crates in front of the ramp
    body.box("crate_a", (-6, FL, -30), (6, FL + 9, -18), "olive_plain")
    body.box("crate_b", (-5, FL, -46), (5, FL + 7, -34), "brass")
    # high wing, four nacelles, exhausts
    body.box("wing_box", (-HW, RT, -10), (HW, RT + 4, 18), "jet", faces={"down": None})
    body.taper_x("wing", (HW, RT + 0.5, RT + 4, -10, 18), (90, RT + 2, RT + 3.5, -4, 10), "jet",
                 faces={"west": None}, mirror=True)
    body.box("navlight", (89.6, RT + 2.2, 9), (90.6, RT + 3.3, 10), "red", faces={"west": None})
    body.box("navlight_r", (-90.6, RT + 2.2, 9), (-89.6, RT + 3.3, 10), "teal", faces={"east": None})
    for k, x in enumerate(PROPS[:2]):
        body.box(f"nacelle{k}", (x - 4.5, 30, -6), (x + 4.5, 38.5, 24), "jet", mirror=True)
        body.box(f"exhaust{k}", (x - 2, 31, -9), (x + 2, 34, -6), "nozzle", faces={"north": "soot", "south": None},
                 mirror=True)
    # gear sponsons, flare dispensers, tail
    body.box("sponson", (HW, 7, -18), (18.5, 15, 8), "jet", faces={"west": None}, mirror=True)
    body.box("flare_box", (HW, 10, -42), (15, 14, -36), "gunmetal", faces={"west": None}, mirror=True)
    body.taper_y("fin", (-1.5, 1.5, -96, -72, RT), (-1, 1, -98, -84, 62), "jet", faces={"down": None})
    body.box("fin_cap", (-1, 62, -98.5), (1, 63, -84), "gunmetal")

    ramp = m.group("canopy", (0, B, RAMP_Z))  # hinge on the floor edge; JetRenderer swings it down when empty
    ramp.taper_z("ramp", (-IW, IW, 21, 23, TAIL_Z), (-IW, IW, B, FL, RAMP_Z), "metal")

    el = m.group("elevator_left", (16, 28, -92))
    stab = el.taper_x("stab_l", (3, 27, 29, -98, -82), (34, 27.5, 28.5, -98, -88), "jet", faces={"west": None})
    m.group("elevator_right", (-16, 28, -92)).mirror_of(stab, "stab_r")
    m.group("rudder", (0, 46, -97)).taper_y("rudder_p", (-1, 1, -103, -96, 36), (-0.8, 0.8, -103, -98, 60), "jet")

    for k, x in enumerate(PROPS):
        p = m.group(f"prop_{k + 1}", (x, PROP_Y, PROP_Z))
        p.box(f"prop{k}_hub", (x - 1.5, PROP_Y - 1.5, 24), (x + 1.5, PROP_Y + 1.5, 28.5), "steel", faces={"north": None})
        p.box(f"prop{k}_up", (x - 1.5, PROP_Y + 1.5, 25.5), (x + 1.5, PROP_Y + 13, 26.5), "frame")
        p.box(f"prop{k}_down", (x - 1.5, PROP_Y - 13, 25.5), (x + 1.5, PROP_Y - 1.5, 26.5), "frame")
        p.box(f"prop{k}_left", (x + 1.5, PROP_Y - 1.5, 25.5), (x + 13, PROP_Y + 1.5, 26.5), "frame")
        p.box(f"prop{k}_right", (x - 13, PROP_Y - 1.5, 25.5), (x - 1.5, PROP_Y + 1.5, 26.5), "frame")

    gear = m.group("gear", (0, 0, 0))
    nose_gear(gear, (0, B, 47), r=3.0, strut_top=B)
    main_gear(gear, (16, B + 1, -5), r=3.5, tandem=9.0)
    return m


def models():
    return [harfang(), albatros()]
