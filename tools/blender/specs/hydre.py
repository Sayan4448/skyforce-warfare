"""Hydre: tracked anti-aircraft tank (twin long cannons, rotating search radar, missile boxes).
Part names/pivots: docs/V2-CONTRACT.md section 4 (same conventions as the Rhino: hull, track_0..3, turret).

turret (yaw) contains guns (pitch, two barrels at x = +-0.35) and radar (spins about Y); the missile boxes
are fixed to the turret sides around the launch points (+-1.0, 1.9, -0.3).
"""
from sfspec import Model
from decals import decal, ROUNDEL_9, text_bitmap
from specs.parts import track_frames

WHEELS = [(z, 6.0, 3.6) for z in (-21, -14, -7, 0, 7, 14, 21)] + [(29.5, 7.0, 3.4), (-29.5, 7.0, 3.4)]


def models():
    num = text_bitmap("66")
    m = Model("hydre", seed=66, mat_params={
        "army": {"camo": True, "camo_scale": 16.0, "wear": 0.3, "dirt_y": 5.0},
    }, decals=[
        decal(num, (11.6, 26.5, -19), "east", tol=2.0, only="turret_body"),
        decal(num, (-11.6, 26.5, -19), "west", tol=2.0, only="turret_body"),
        decal(ROUNDEL_9, (0, 17.9, 28.5), "up", tol=1.6, flipv=True, only="glacis"),
    ], preview_hide={"track_1", "track_2", "track_3"})

    hull = m.group("hull", (0, 0, 0))
    hull.box("lower_hull", (-15.4, 2, -30), (15.4, 12, 30), "army", faces={"up": None})
    hull.taper_z("lower_glacis", (-15.4, 15.4, 2, 12, 30), (-15.4, 15.4, 8, 12, 34.4), "army",
                 faces={"north": None, "up": None})
    hull.box("upper_hull", (-22.4, 12, -35.2), (22.4, 20.8, 22), "army", faces={"south": None})
    hull.taper_z("glacis", (-22.4, 22.4, 12, 20.8, 22), (-22.4, 22.4, 12, 14.4, 35.2), "army",
                 faces={"north": None})
    hull.box("headlight", (17, 14.4, 32), (20.5, 17, 34.4), "frame", faces={"south": "headlight"}, mirror=True)
    hull.box("tow_hook", (9, 9.5, 34.4), (12, 12, 36), "frame", faces={"north": None}, mirror=True)
    hull.box("exhaust", (12, 14, -36.6), (16, 18, -35.2), "metal_dark", faces={"north": "bore", "south": None},
             params={"rim": "metal"}, mirror=True)
    hull.box("taillight", (18.5, 17.5, -35.8), (21.5, 19.5, -35.2), "taillight", faces={"south": None}, mirror=True)
    hull.box("engine_deck", (-11, 20.8, -33), (11, 21.4, -22), "vent", faces={"down": None})
    hull.box("toolbox", (17, 20.8, -31), (22, 23.2, -18), "army", faces={"down": None}, mirror=True)

    track_frames(m, 15.4, 22.4, 12.0, (-28.0, 28.0), (-34.0, 34.0), WHEELS, 6.0)

    tur = m.group("turret", (0, 20.8, -3.2))
    tur.taper_z("turret_body", (-12, 12, 20.8, 32, -24), (-11, 11, 20.8, 31, 4), "army", faces={"down": None})
    tur.box("bustle", (-10, 22, -28), (10, 30, -24), "army", faces={"south": None})
    # commander's hatch over the seat (0.5, 1.5, -0.7); lid stands on the outer side, clear of the radar sweep
    tur.box("hatch_ring_rear", (3.2, 31, -15.7), (11.2, 33, -14), "army")
    tur.box("hatch_ring_front", (3.2, 31, -8.4), (11.2, 33, -6.7), "army")
    tur.box("hatch_ring_a", (3.2, 31, -14), (4.9, 33, -8.4), "army")
    tur.box("hatch_ring_b", (9.5, 31, -14), (11.2, 33, -8.4), "army")
    tur.box("hatch_hole", (4.9, 31, -14), (9.5, 32.2, -8.4), "soot",
            faces={f: None for f in ("north", "south", "east", "west", "down")})
    tur.box("hatch_lid", (11.2, 33, -15.7), (12.2, 41, -6.7), "army")
    # fixed tracking radar on the turret front, search radar mast at the rear
    tur.box("track_radar", (-3.5, 31, 0.5), (3.5, 36, 3), "dish", faces={"down": None})
    tur.box("radar_mast", (-1, 31, -15.4), (1, 36.4, -13.4), "gunmetal", faces={"down": None})
    tur.box("smoke_launcher", (7.6, 23, 2), (10.6, 26.5, 6), "army", faces={"south": "bore"},
            params={"rim": "olive"}, mirror=True)
    tur.box("antenna_base", (-11.2, 31, -22.6), (-8.8, 32.6, -20.2), "gunmetal", faces={"down": None})
    tur.box("antenna", (-10.5, 32.6, -21.9), (-9.5, 52, -20.9), "frame", faces={"down": None})
    # missile boxes (6 tubes each) on the turret sides
    tur.box("launcher", (12.4, 26, -14), (19.6, 34.8, 4.4), "army",
            faces={"south": "tubes", "north": "tubes", "west": None}, mirror=True)
    tur.box("launcher_arm", (11.2, 28.5, -10), (12.4, 31.5, -3), "gunmetal", faces={"west": None}, mirror=True)

    guns = tur.group("guns", (0, 28.8, 4.8))
    guns.box("mantlet", (-7.5, 25.6, 3), (7.5, 32, 8), "army")
    guns.box("receiver", (3.6, 26.8, 8), (7.6, 30.8, 14), "gunmetal", mirror=True)
    guns.box("jacket", (4.2, 27.4, 14), (7.0, 30.2, 22), "brake", faces={"north": None}, mirror=True)
    guns.box("gun_barrel", (4.7, 27.9, 22), (6.5, 29.7, 38), "steel", faces={"north": None, "south": None},
             mirror=True)
    guns.box("flash_hider", (4.3, 27.5, 38), (6.9, 30.1, 41), "gunmetal", faces={"south": "bore"},
             params={"rim": "gunmetal"}, mirror=True)

    radar = tur.group("radar", (0, 38.4, -14.4))
    radar.box("radar_base", (-1.5, 36.4, -15.9), (1.5, 37.6, -12.9), "gunmetal")
    radar.box("radar_dish", (-7, 34.6, -17), (7, 42.6, -15.8), "dish")
    radar.box("radar_back", (-5, 35.6, -18.2), (5, 41.6, -17), "steel", faces={"south": None})
    radar.box("radar_feed_arm", (-0.5, 38, -15.8), (0.5, 39, -11.5), "steel", faces={"north": None})
    radar.box("radar_feed", (-1, 37.5, -11.5), (1, 39.5, -10.5), "gunmetal")
    radar.box("radar_iff", (-5, 42.6, -16.8), (5, 43.4, -16), "frame", faces={"down": None})
    return [m]


# V6 detail pass (child cubes only, see specs/detail_v6.py)
from specs import detail_v6 as _v6  # noqa: E402
models = _v6.wrap(models)
