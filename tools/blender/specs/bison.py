"""Bison (V9): heavy battle tank. Same hook groups and pivots as the Rhino (turret / barrel / mg, track_0..3),
so BisonEntity reuses the Rhino mounts: flat angular turret, deep segmented side skirts, longer gun.
"""
from sfspec import Model
from decals import decal, ROUNDEL_9, text_bitmap
from specs.parts import track_frames
from specs.detail_v6 import tracked_hull, turret_kit, bands_z, ring_z

WHEELS = [(-27, 6.5, 4.5), (-16, 6.5, 4.5), (-5, 6.5, 4.5), (6, 6.5, 4.5), (17, 6.5, 4.5), (28, 6.5, 4.5),
          (35, 7.5, 4.0), (-35, 7.5, 4.0)]


def models():
    num = text_bitmap("44")
    m = Model("bison", seed=44, scale=1.5, mat_params={
        "army": {"camo": True, "camo_scale": 22.0, "wear": 0.25, "dirt_y": 5.0, "scheme": "woodland"},
    }, decals=[
        decal(num, (17.0, 27.0, -8), "east", tol=2.0, only="turret_body"),
        decal(num, (-17.0, 27.0, -8), "west", tol=2.0, only="turret_body"),
        decal(ROUNDEL_9, (17.0, 27.0, -20), "east", tol=2.0, only="turret_body"),
        decal(ROUNDEL_9, (-17.0, 27.0, -20), "west", tol=2.0, only="turret_body"),
    ], preview_hide={"track_1", "track_2", "track_3"})

    hull = m.group("hull", (0, 0, 0))
    hull.box("lower_hull", (-18, 2, -36), (18, 13.6, 36), "army", faces={"up": None})
    hull.taper_z("lower_glacis", (-18, 18, 2, 13.6, 36), (-18, 18, 9, 13.6, 40.8), "army",
                 faces={"north": None, "up": None})
    hull.box("upper_hull", (-26, 13.6, -40.8), (26, 21.6, 24), "army", faces={"south": None})
    hull.taper_z("glacis", (-26, 26, 13.6, 21.6, 24), (-26, 26, 13.6, 15.6, 40.8), "army",
                 faces={"north": None})
    hull.box("headlight", (20, 15.4, 39.2), (23.5, 18.4, 41.6), "frame", faces={"south": "headlight"}, mirror=True)
    hull.box("tow_hook", (10, 9.5, 40.8), (13, 12, 42.5), "frame", faces={"north": None}, mirror=True)
    # two big exhausts on the rear plate (BisonEntity puffs smoke here)
    hull.box("exhaust", (14, 14.5, -43), (19, 19.5, -40.8), "metal_dark", faces={"north": "bore", "south": None},
             params={"rim": "metal"}, mirror=True)
    hull.box("taillight", (21.5, 18.5, -41.4), (24.5, 20.5, -40.8), "taillight", faces={"south": None}, mirror=True)
    hull.box("engine_deck", (-13, 21.6, -39), (13, 22.2, -29), "vent", faces={"down": None})
    hull.box("engine_hump", (-15, 21.6, -29), (15, 23.0, -27.4), "army", faces={"down": None})
    hull.box("toolbox", (20, 21.6, -38), (25.5, 24.6, -22), "army", faces={"down": None}, mirror=True)
    hull.box("fuel_drum", (-9, 15, -45.4), (9, 20, -41), "olive_plain", faces={"south": None})
    hull.box("drum_strap", (-1, 14.8, -45.6), (1, 20.2, -40.9), "frame", faces={"south": None})
    hull.box("driver_hatch", (-5, 21.6, 14), (5, 22.4, 22), "army", faces={"down": None})
    # deep side skirts: five armour plates per side over the top run and half the road wheels
    for k in range(5):
        z0 = -39.5 + k * 15.8
        hull.box(f"skirt_plate{k}", (26.7, 6.5, z0 + 0.4), (27.9, 15.2, z0 + 15.4), "army", faces={"west": None},
                 mirror=True)
        hull.box(f"skirt_rib{k}", (27.9, 7.5, z0 + 7.4), (28.4, 14.2, z0 + 8.4), "olive_plain", faces={"west": None},
                 mirror=True)
    hull.box("fender", (18, 13.6, 40.8), (26.6, 14.6, 42.6), "army", faces={"north": None}, mirror=True)

    track_frames(m, 18, 26, 13.0, (-33.0, 33.0), (-39.5, 39.5), WHEELS, 6.5)

    # flat, angular turret: low box, wedge nose, sloped cheek plates, long bustle
    tur = m.group("turret", (0, 21.6, -3.2))
    tur.box("turret_body", (-17, 21.6, -26), (17, 31.6, 4), "army", faces={"down": None})
    tur.taper_z("turret_nose", (-17, 17, 21.6, 31.6, 4), (-9, 9, 21.6, 30.6, 16), "army",
                faces={"down": None, "north": None})
    tur.taper_z("cheek", (17, 19.5, 22.6, 30.6, -14), (17, 17.4, 22.6, 30.6, 3.5), "army", faces={"west": None},
                mirror=True)
    tur.taper_z("bustle", (-13, 13, 23.6, 30.6, -35), (-16, 16, 22.6, 31.6, -26), "army", faces={"south": None})
    tur.box("bustle_rack", (-14, 23.0, -37), (14, 23.8, -35), "frame")
    tur.box("roof_plate", (-12, 31.6, -22), (12, 32.2, 0), "army", faces={"down": None})
    tur.box("hatch_ring_rear", (1.4, 32.2, -14.6), (11.4, 33.4, -12.6), "army")
    tur.box("hatch_ring_front", (1.4, 32.2, -6.6), (11.4, 33.4, -4.6), "army")
    tur.box("hatch_ring_a", (1.4, 32.2, -12.6), (3.4, 33.4, -6.6), "army")
    tur.box("hatch_ring_b", (9.4, 32.2, -12.6), (11.4, 33.4, -6.6), "army")
    tur.box("hatch_hole", (3.4, 32.2, -12.6), (9.4, 32.6, -6.6), "soot",
            faces={f: None for f in ("north", "south", "east", "west", "down")})
    tur.box("hatch_lid", (1.4, 33.4, -16.6), (11.4, 42.4, -14.6), "army")
    tur.box("sight_box", (-6, 32.2, -3), (-1, 35.2, 2), "gunmetal", faces={"down": None})
    tur.box("antenna_base", (-15.5, 31.6, -24.5), (-12.5, 33.6, -21.5), "gunmetal", faces={"down": None})
    tur.box("antenna", (-14.5, 33.6, -23.5), (-13.5, 58, -22.5), "frame", faces={"down": None})
    for k in range(3):  # smoke grenade launchers on each cheek
        tur.box(f"smoke_launcher{k}", (17.2, 26.4, -24 + k * 3.2), (20, 29, -21.6 + k * 3.2), "army",
                faces={"south": "bore", "west": None}, params={"rim": "olive"}, mirror=True)

    bar = tur.group("barrel", (0, 28, 11.2))
    bar.box("mantlet", (-7, 23.6, 12), (7, 31.2, 18), "army")
    bar.box("gun_tube", (-2, 26, 18), (2, 30, 56), "army", faces={"south": None, "north": None})
    bar.box("thermal_sleeve", (-2.6, 25.4, 20), (2.6, 30.6, 30), "olive_plain", faces={"south": None, "north": None})
    bar.box("fume_extractor", (-3, 25, 34), (3, 31, 43), "army")
    bar.box("muzzle_brake", (-3.4, 24.6, 56), (3.4, 31.4, 62.4), "metal_dark", faces={"south": "bore"},
            params={"rim": "metal"})
    # coaxial machine gun port beside the main gun
    bar.box("coax_barrel", (-5.4, 27.4, 18), (-4.2, 28.6, 24), "gunmetal", faces={"north": None})

    mg = tur.group("mg", (-8, 32.8, -8))
    mg.box("mg_post", (-9, 32.2, -9), (-7, 36.5, -7), "gunmetal")
    mg.box("mg_body", (-9.75, 36.5, -13), (-6.25, 39.5, -2), "gunmetal")
    mg.box("mg_barrel", (-8.5, 37.5, -2), (-7.5, 38.5, 9), "gunmetal", faces={"north": None})
    mg.box("mg_ammo", (-12.75, 36, -10), (-9.75, 39, -5), "olive_plain")
    mg.box("mg_shield", (-12.5, 35, -2.5), (-3.5, 41, -1.5), "army")

    # V6-style detail pass (specs/detail_v6.py helpers)
    tracked_hull(m, "hull", 26, 40.8, (13.6, 18.0), -40.8, skirt_y=(11.0, 14.2))
    t = turret_kit(m, "turret", 32.2, -11.5, -3, ((-12, 23.8, -41.5), (12, 29.6, -37.2)), n_peri=1)
    t.box("v6_turret_lip", (-17.6, 21.6, -26.5), (17.6, 22.4, 4.5), "army")
    bands_z(bar, "v6_tube_band", 0, 28, 2.05, 2.05, (32, 46, 52), "metal_dark")
    ring_z(bar, "v6_brake_baffle", 0, 28, 3.8, 3.8, 0.6, 58, 59, "gunmetal")
    ring_z(bar, "v6_brake_baffle2", 0, 28, 3.8, 3.8, 0.6, 60.4, 61.4, "gunmetal")
    return [m]
