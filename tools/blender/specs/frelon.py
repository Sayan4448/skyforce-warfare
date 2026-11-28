"""Frelon: tandem attack helicopter (docs/V3-CONTRACT.md section 7), designed at its final size (scale 1).

Groups: body, cockpit (cockpit_pilot + cockpit_gunner interiors), canopy (glass_* + frames, static),
rotor (pivot (0, 3.3, 0.2), spins about Y), tail_rotor (pivot (0.35, 2.4, -6.2), spins about X, on the left
side of the fin), chin_gun (pivot (0, 0.9, 3.4): turret + barrel, barrel axis at the nose-gun mount height 0.7),
skids. Seats: pilot rear/high (0, 1.3, 0.8), gunner front/low (0, 0.9, 2.2). Stub wings carry the rocket
(+-1.7, 1.1, 0.4) and missile (+-2.3, 1.1, 0.4) stations; a ventral fairing on the boom carries the flares
(0, 1.2, -3.0). Original insignia: SkyForce roundel on the boom, hornet badge on the nose, number 14.
"""
from sfspec import Model
from decals import decal, ROUNDEL_13, ROUNDEL_9, HORNET_11, text_bitmap
from specs import cockpit as ck

PILOT = (0.0, 1.3, 0.8)
GUNNER = (0.0, 0.9, 2.2)
HW = 10.0      # fuselage half-width (px)
BELLY = 9.0
TOP = 38.0     # fuselage top behind the pilot
ZP0, ZP1 = 6.0, 28.0    # pilot tub (rear, front)
ZG0 = 28.8              # gunner tub rear (blast screen between the crew stations: ZP1..ZG0)
NOSE_R, NOSE_F = (HW, 12.84, 29.92, 50.4), (5.0, 16.0, 23.0, 64.0)  # nose taper (half-width, bottom, top, z)
ROTOR = (0.0, 52.8, 3.2)
TAIL_ROTOR = (5.6, 38.4, -99.2)
CHIN = (0.0, 14.4, 54.4)


def nose_at(z):
    t = (z - NOSE_R[3]) / (NOSE_F[3] - NOSE_R[3])
    return tuple(a + (b - a) * t for a, b in zip(NOSE_R[:3], NOSE_F[:3]))


def models():
    m = Model("frelon", seed=14, mat_params={
        "jet": {"panels": [("z", 16, 0)], "camo_scale": 18.0, "camo_cut": 0.55,
                "light": "hornet_light", "dark": "hornet_dark", "belly": "hornet_belly"},
    }, decals=[
        decal(ROUNDEL_13, (5.4, 33.0, -60.0), "east", tol=2.0, only="boom"),
        decal(ROUNDEL_13, (-5.4, 33.0, -60.0), "west", tol=2.0, only="boom"),
        decal(ROUNDEL_9, (1.2, 46.0, -103.0), "east", tol=1.0, only="fin"),
        decal(ROUNDEL_9, (-1.2, 46.0, -103.0), "west", tol=1.0, only="fin"),
        decal(HORNET_11, (7.6, 21.5, 57.0), "east", tol=2.5, only="nose"),
        decal(HORNET_11, (-7.6, 21.5, 57.0), "west", tol=2.5, only="nose"),
        decal(text_bitmap("14", big=True), (17.0, 36.0, -13.0), "east", tol=1.0, only="engine"),
        decal(text_bitmap("14", big=True), (-17.0, 36.0, -13.0), "west", tol=1.0, only="engine"),
    ])
    fp, fg = ck.SeatFrame(PILOT, 1.0), ck.SeatFrame(GUNNER, 1.0)
    rim_p = fp.y(ck.RIM)
    wing_panels = {"panels": [("z", 16, 0), ("x", 12, 1)]}

    body = m.group("body", (0, 0, 0))
    # --- fuselage: engine/transmission bay, pilot tub, blast screen, gunner tub, nose with sensor turret
    body.box("fuselage", (-HW, BELLY, -22), (HW, TOP, ZP0), "jet", faces={"south": "cockpit", "north": None})
    ck.hull_section(body, fp, ZP0, ZP1, (HW, BELLY), (HW, BELLY), "jet", name="pit_p")
    body.box("blast_screen", (-HW, BELLY, ZP1), (HW, rim_p, ZG0), "jet", faces={"north": "cockpit", "south": "cockpit"})
    wn, bn, tn = nose_at(NOSE_R[3])
    ck.hull_section(body, fg, ZG0, NOSE_R[3], (HW, BELLY), (wn, bn), "jet", name="pit_g")
    body.taper_z("nose", (-wn, wn, bn, tn, NOSE_R[3]), (-5, 5, 16, 23, NOSE_F[3]), "jet", faces={"north": "cockpit"})
    zws_g = fg.z(1.08)
    ck.coaming(body, fg, NOSE_R[3], zws_g + 0.4, zws_g + 4.5, lambda z: nose_at(z)[0::2], "jet")
    body.box("sensor", (-4, 15, 63.5), (4, 22, 68.5), "gunmetal", faces={"south": "lens", "north": None})
    body.box("sensor_hood", (-4.5, 22, 61), (4.5, 23.2, 68.5), "jet", faces={"down": None})
    # aft body and tapering tail boom, swept fin, stabiliser with end plates, ventral flare fairing
    body.taper_z("aft_body", (-7, 7, 20, TOP, -34), (-HW, HW, BELLY, TOP, -22), "jet",
                 faces={"south": None, "north": None})
    body.taper_z("boom", (-3, 3, 30, 36, -100), (-7, 7, 20, TOP, -34), "jet", faces={"south": None})
    body.hexa("fin", lambda ix, iy, iz: (
        (1.2 if ix else -1.2), (34.0, 56.0)[iy], ((-106.0, -86.0), (-112.0, -100.0))[iy][iz]), "jet",
        faces={"down": None}, params={"panels": []})
    body.box("fin_cap", (-1.4, 56, -112.5), (1.4, 57.2, -100), "gunmetal")
    body.box("gearbox", (1.2, 36, -101.5), (4.4, 41, -97), "gunmetal", faces={"west": None})
    body.box("stab", (-16, 30, -84), (16, 31.6, -74), "jet", params=wing_panels)
    body.box("stab_plate", (16, 26, -86), (17.2, 35, -73), "jet", mirror=True)
    body.box("flare_fairing", (-2.5, 19.2, -53), (2.5, 23.5, -43), "jet", faces={"up": None})
    body.box("tail_skid", (-0.6, 22, -98), (0.6, 30.5, -95), "steel", faces={"up": None})
    # transmission fairing, rotor mast and swashplate (static), engines with fan intakes and exhausts
    body.box("transmission", (-7, TOP, -16), (7, 45, 6), "jet", faces={"down": None})
    body.box("mast", (-1.5, 45, 1.7), (1.5, 51.4, 4.7), "steel", faces={"down": None})
    body.box("swashplate", (-2.6, 46.5, 0.6), (2.6, 48, 5.8), "gunmetal")
    body.box("engine", (HW, 31, -24), (17, 41, -3), "jet", faces={"west": None}, mirror=True)
    body.box("engine_intake", (10.5, 31.5, -3), (16.5, 40.5, -1.5), "metal", faces={"south": "fan", "north": None},
             mirror=True)
    body.box("engine_exhaust", (11, 32, -29), (16, 40, -24), "nozzle", faces={"north": "soot", "south": None},
             mirror=True)
    body.box("antenna", (-0.5, 45, -12), (0.5, 49, -10), "frame", faces={"down": None})
    # stub wings (rocket and missile stations hang from them)
    body.taper_x("stub_wing", (HW, 19.2, 23.5, -12, 14), (42, 19.2, 22.6, -10, 12), "jet",
                 faces={"west": None}, params=wing_panels, mirror=True)
    body.box("wingtip_rail", (42, 18.6, -11), (43.6, 23.0, 13), "gunmetal", faces={"west": None})
    body.box("wingtip_rail_r", (-43.6, 18.6, -11), (-42, 23.0, 13), "gunmetal", faces={"east": None})
    body.box("navlight", (42.4, 21, 13), (43.4, 22, 14), "red", faces={"north": None})
    body.box("navlight_r", (-43.4, 21, 13), (-42.4, 22, 14), "teal", faces={"north": None})

    # --- crew stations (interiors) and stepped canopy
    cockpit = m.group("cockpit", (0, 0, 0))
    ck.interior(m, fp, side_stick=False, hud=False, name="cockpit_pilot", parent=cockpit, tag="_p")
    ck.interior(m, fg, side_stick=True, hud=False, sight=True, name="cockpit_gunner", parent=cockpit, tag="_g",
                screens=("attitude", "radar"))
    can = m.group("canopy", (0, 0, 0))
    # pilot: rear meets the transmission fairing; its windscreen front is closed by the gunner's rear glass
    ck.canopy(can, fp, z_rear=fp.rel_z(ZP0 + 0.3), rear=(ck.W_RIM, ck.RIM, 0.46, fp.rel_y(45) + 0.04),
              z_main=-0.30, z_bow=0.12, z_ws=fp.rel_z(ZG0), ws=(ck.W_RIM, ck.RIM, 0.25, ck.RIM + 0.10),
              tag="_p", front_face=False)
    # gunner: lower crown (the pilot looks over it), rear glass as tall as the pilot's windscreen, no bows
    top_screen = fg.rel_y(rim_p) + 0.10
    ck.canopy(can, fg, z_rear=fg.rel_z(ZG0 + 0.3), rear=(ck.W_RIM, ck.RIM, ck.W_RIM, top_screen),
              z_main=-0.30, z_bow=0.12, z_ws=1.08, ws=(0.45, ck.RIM, 0.22, ck.RIM + 0.14), top=1.60,
              bow=False, mid_bow=False, tag="_g")

    # --- rotor (spins about Y at its pivot): hub and four blades, 10 blocks across
    rot = m.group("rotor", ROTOR)
    rx, ry, rz = ROTOR
    blade = {"rotor_hub": ROTOR, "axis": "y", "tip": 68.0}
    rot.box("hub", (rx - 3, ry - 1.4, rz - 3), (rx + 3, ry + 1.6, rz + 3), "gunmetal")
    rot.box("hub_cap", (rx - 1.5, ry + 1.6, rz - 1.5), (rx + 1.5, ry + 2.8, rz + 1.5), "steel")
    rot.box("blade_front", (rx - 2.4, ry - 0.4, rz + 3), (rx + 2.4, ry + 0.4, rz + 80), "blade", params=blade)
    rot.box("blade_back", (rx - 2.4, ry - 0.4, rz - 80), (rx + 2.4, ry + 0.4, rz - 3), "blade", params=blade)
    rot.box("blade_left", (rx + 3, ry - 0.4, rz - 2.4), (rx + 80, ry + 0.4, rz + 2.4), "blade", params=blade)
    rot.box("blade_right", (rx - 80, ry - 0.4, rz - 2.4), (rx - 3, ry + 0.4, rz + 2.4), "blade", params=blade)

    # --- tail rotor (spins about X), left side of the fin, 1.8 blocks across
    tr = m.group("tail_rotor", TAIL_ROTOR)
    tx, ty, tz = TAIL_ROTOR
    tblade = {"rotor_hub": TAIL_ROTOR, "axis": "x", "tip": 10.5}
    tr.box("tr_hub", (tx - 1.2, ty - 1.2, tz - 1.2), (tx + 1.2, ty + 1.2, tz + 1.2), "gunmetal")
    tr.box("tr_blade_v", (tx - 0.4, ty - 14.4, tz - 1.0), (tx + 0.4, ty + 14.4, tz + 1.0), "blade", params=tblade)
    tr.box("tr_blade_h", (tx - 0.4, ty - 1.0, tz - 14.4), (tx + 0.4, ty + 1.0, tz + 14.4), "blade", params=tblade)

    # --- chin gun turret (yaw/pitch about its pivot): barrel axis at y 11.2 = the nose-gun mount (0, 0.7, 3.6)
    cg = m.group("chin_gun", CHIN)
    cg.box("turret_mount", (-2, 13.4, 52.4), (2, 16, 56.4), "gunmetal", faces={"up": None})
    cg.box("turret", (-3.2, 8.6, 50.6), (3.2, 13.6, 58.2), "gunmetal")
    cg.box("ammo_feed", (3.2, 9.4, 51.5), (4.2, 12.8, 56), "frame", mirror=True)
    cg.box("gun_shroud", (-1.3, 10, 58.2), (1.3, 12.4, 63.5), "gunmetal", faces={"north": None})
    cg.box("gun_barrel", (-0.7, 10.5, 63.5), (0.7, 11.9, 70.5), "steel", faces={"north": None})
    cg.box("gun_muzzle", (-1.1, 10.1, 70.5), (1.1, 12.3, 72.5), "gunmetal", faces={"south": "bore"},
           params={"rim": "gunmetal"})

    # --- skids: two tubes with upturned toes, struts and cross tubes
    sk = m.group("skids", (0, 0, 0))
    sk.box("skid", (12.5, 0, -24), (15, 1.6, 40), "metal", faces={"south": None}, mirror=True)
    sk.hexa("skid_toe", lambda ix, iy, iz: (
        (12.5, 15)[ix], ((0.0, 4.0)[iz], (1.6, 5.6)[iz])[iy], (40.0, 46.0)[iz]), "metal",
        faces={"north": None}, mirror=True)
    for k, z in enumerate((-12.0, 30.0)):
        top = 9.6 if z < 0 else 10.2
        sk.box(f"strut_{k}", (12, 1.6, z), (13.6, top, z + 2), "metal", mirror=True)
        sk.box(f"cross_tube_{k}", (-12, top - 1.6, z), (12, top, z + 2), "metal", faces={"east": None, "west": None})
    return [m]


# V6 detail pass (child cubes only, see specs/detail_v6.py)
from specs import detail_v6 as _v6  # noqa: E402
models = _v6.wrap(models)
