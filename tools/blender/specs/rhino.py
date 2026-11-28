"""Rhino: main battle tank. Part names/pivots: docs/V1-CONTRACT.md section 4.

track_0..3 are root groups holding the same track geometry with links shifted by 1 px per frame
(link period 4 px). Showing them in order 0, 1, 2, 3 makes the tank roll forward.
"""
from sfspec import Model
from decals import decal, ROUNDEL_9, text_bitmap
from specs.parts import track_frames

TRACK = {"y": (0.0, 13.0), "zb": (-30.0, 30.0), "zt": (-36.0, 36.0),
         "wheels": [(-24, 6.5, 4.5), (-12, 6.5, 4.5), (0, 6.5, 4.5), (12, 6.5, 4.5), (24, 6.5, 4.5),
                    (31, 7.5, 4.0), (-31, 7.5, 4.0)]}


def models():
    num = text_bitmap("21")
    m = Model("rhino", seed=21, mat_params={
        "army": {"camo": True, "camo_scale": 18.0, "wear": 0.3, "dirt_y": 5.0},
    }, decals=[
        decal(num, (12.0, 27.5, -6), "east", tol=2.0, only="turret_body"),
        decal(num, (-12.0, 27.5, -6), "west", tol=2.0, only="turret_body"),
        decal(ROUNDEL_9, (13.33, 27.5, -18), "east", tol=2.0, only="turret_body"),
        decal(ROUNDEL_9, (-13.33, 27.5, -18), "west", tol=2.0, only="turret_body"),
        decal(ROUNDEL_9, (0, 18.76, 29), "up", tol=1.6, flipv=True, only="glacis"),
    ], preview_hide={"track_1", "track_2", "track_3"})

    hull = m.group("hull", (0, 0, 0))
    hull.box("lower_hull", (-17, 2, -32), (17, 13.6, 32), "army", faces={"up": None})
    hull.taper_z("lower_glacis", (-17, 17, 2, 13.6, 32), (-17, 17, 9, 13.6, 36.8), "army",
                 faces={"north": None, "up": None})
    hull.box("upper_hull", (-24, 13.6, -36.8), (24, 21.6, 22), "army", faces={"south": None})
    hull.taper_z("glacis", (-24, 24, 13.6, 21.6, 22), (-24, 24, 13.6, 15.6, 36.8), "army",
                 faces={"north": None})
    hull.box("headlight", (18, 15.4, 35.2), (21.5, 18.4, 37.6), "frame", faces={"south": "headlight"}, mirror=True)
    hull.box("tow_hook", (9, 9.5, 36.8), (12, 12, 38.5), "frame", faces={"north": None}, mirror=True)
    hull.box("exhaust", (12, 15, -38.6), (16, 19, -36.8), "metal_dark", faces={"north": "bore", "south": None},
             params={"rim": "metal"}, mirror=True)
    hull.box("taillight", (19.5, 18.5, -37.4), (22.5, 20.5, -36.8), "taillight", faces={"south": None}, mirror=True)
    hull.box("engine_deck", (-11, 21.6, -35), (11, 22.2, -25), "vent", faces={"down": None})
    hull.box("toolbox", (18.5, 21.6, -32), (23.5, 24.6, -16), "army", faces={"down": None}, mirror=True)

    # tracks: 4 animation frames, each a root group with both sides
    track_frames(m, 17, 24, TRACK["y"][1], TRACK["zb"], TRACK["zt"], TRACK["wheels"], 6.5)

    # turret (yaw about its pivot), barrel (pitch), roof machine gun
    tur = m.group("turret", (0, 21.6, -3.2))
    tur.taper_z("turret_body", (-14, 14, 21.6, 33.6, -24), (-10, 10, 21.6, 31.6, 12), "army",
                faces={"down": None})
    tur.box("bustle", (-12, 23.6, -31), (12, 32.6, -24), "army", faces={"south": None})
    tur.box("hatch_ring_rear", (1.4, 32.4, -14.6), (11.4, 34.4, -12.6), "army")
    tur.box("hatch_ring_front", (1.4, 32.4, -6.6), (11.4, 34.4, -4.6), "army")
    tur.box("hatch_ring_a", (1.4, 32.4, -12.6), (3.4, 34.4, -6.6), "army")
    tur.box("hatch_ring_b", (9.4, 32.4, -12.6), (11.4, 34.4, -6.6), "army")
    tur.box("hatch_hole", (3.4, 32.4, -12.6), (9.4, 33.6, -6.6), "soot",
            faces={f: None for f in ("north", "south", "east", "west", "down")})
    tur.box("hatch_lid", (1.4, 34.4, -16.6), (11.4, 43.4, -14.6), "army")
    tur.box("antenna_base", (-12.5, 33, -22.5), (-9.5, 35, -19.5), "gunmetal", faces={"down": None})
    tur.box("antenna", (-11.5, 35, -21.5), (-10.5, 58, -20.5), "frame", faces={"down": None})
    tur.box("smoke_launcher", (10.4, 26, 3), (13.4, 30, 9), "army", faces={"south": "bore", "west": None},
            params={"rim": "olive"}, mirror=True)

    bar = tur.group("barrel", (0, 28, 11.2))
    bar.box("mantlet", (-6, 23, 11), (6, 32.6, 16), "army")
    bar.box("gun_tube", (-1.75, 26.25, 16), (1.75, 29.75, 50), "army", faces={"south": None, "north": None})
    bar.box("fume_extractor", (-2.5, 25.5, 28), (2.5, 30.5, 36), "army")
    bar.box("muzzle_brake", (-3, 25, 50), (3, 31, 56), "metal_dark", faces={"south": "bore"},
            params={"rim": "metal"})

    mg = tur.group("mg", (-8, 32.8, -8))
    mg.box("mg_post", (-9, 32.4, -9), (-7, 36.5, -7), "gunmetal")
    mg.box("mg_body", (-9.75, 36.5, -13), (-6.25, 39.5, -2), "gunmetal")
    mg.box("mg_barrel", (-8.5, 37.5, -2), (-7.5, 38.5, 9), "gunmetal", faces={"north": None})
    mg.box("mg_ammo", (-12.75, 36, -10), (-9.75, 39, -5), "olive_plain")
    mg.box("mg_shield", (-12.5, 35, -2.5), (-3.5, 41, -1.5), "army")
    return [m]


# V6 detail pass (child cubes only, see specs/detail_v6.py)
from specs import detail_v6 as _v6  # noqa: E402
models = _v6.wrap(models)
