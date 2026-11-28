"""Taureau: self-propelled howitzer (big rear turret, very long barrel with a muzzle brake), desert scheme.
Part names/pivots: docs/V2-CONTRACT.md section 4 (same conventions as the Rhino: hull, track_0..3, turret).
Muzzle at (0, 1.9, 4.6) with the barrel level.
"""
from sfspec import Model
from decals import decal, ROUNDEL_9, text_bitmap
from specs.parts import track_frames

WHEELS = [(z, 6.5, 4.2) for z in (-27, -18, -9, 0, 9, 18, 27)] + [(34.5, 7.5, 3.8), (-34.5, 7.5, 3.8)]


def models():
    num = text_bitmap("77")
    m = Model("taureau", seed=77, mat_params={
        "army": {"camo": True, "scheme": "desert", "camo_scale": 20.0, "wear": 0.3, "dirt_y": 5.0},
    }, decals=[
        decal(num, (18, 29, -30), "east", tol=2.0, only="turret_body"),
        decal(num, (-18, 29, -30), "west", tol=2.0, only="turret_body"),
        decal(ROUNDEL_9, (18, 29, -17), "east", tol=2.0, only="turret_body"),
        decal(ROUNDEL_9, (-18, 29, -17), "west", tol=2.0, only="turret_body"),
        decal(ROUNDEL_9, (0, 19.0, 32), "up", tol=1.6, flipv=True, only="glacis"),
    ], preview_hide={"track_1", "track_2", "track_3"})

    hull = m.group("hull", (0, 0, 0))
    hull.box("lower_hull", (-17, 2, -35), (17, 13.6, 35), "army", faces={"up": None})
    hull.taper_z("lower_glacis", (-17, 17, 2, 13.6, 35), (-17, 17, 9, 13.6, 40), "army",
                 faces={"north": None, "up": None})
    hull.box("upper_hull", (-24, 13.6, -40), (24, 21.6, 24), "army", faces={"south": None})
    hull.taper_z("glacis", (-24, 24, 13.6, 21.6, 24), (-24, 24, 13.6, 15.6, 40), "army", faces={"north": None})
    hull.box("headlight", (18, 15.4, 37.4), (21.5, 18.4, 39.8), "frame", faces={"south": "headlight"}, mirror=True)
    hull.box("tow_hook", (9, 9.5, 40), (12, 12, 41.7), "frame", faces={"north": None}, mirror=True)
    hull.box("taillight", (19.5, 18.5, -40.6), (22.5, 20.5, -40), "taillight", faces={"south": None}, mirror=True)
    hull.box("rear_door", (-7, 13, -40.6), (7, 20.6, -40), "army", faces={"south": None})
    # front engine: deck grille on the left, driver's hatch on the right
    hull.box("engine_deck", (4, 21.6, 8), (20, 22.2, 22), "vent", faces={"down": None})
    hull.box("exhaust", (20, 21.6, 10), (23, 23.6, 20), "metal_dark", faces={"down": None, "up": "grille"},
             params={"ramp": "metal"})
    hull.box("driver_hatch", (-15, 21.6, 12), (-7, 22.8, 20), "army", faces={"down": None})
    hull.box("periscope", (-14, 22.8, 19), (-8, 24, 20.6), "frame", faces={"south": "glass", "down": None},
             params={"frame": False})

    track_frames(m, 17, 24, 13.0, (-33.0, 33.0), (-39.0, 39.0), WHEELS, 6.5, hub="khaki")

    tur = m.group("turret", (0, 22.4, -12.8))
    tur.box("turret_body", (-18, 21.8, -40), (18, 36, -4), "army", faces={"down": None})
    tur.taper_z("turret_front", (-18, 18, 21.8, 36, -4), (-14, 14, 23, 34, 5), "army",
                faces={"down": None, "north": None})
    tur.box("basket", (-15, 25, -43.5), (15, 32, -40), "olive_plain", faces={"south": None})
    # commander's hatch over the seat (0.6, 1.6, -1.6)
    tur.box("hatch_ring_rear", (5.1, 36, -30.1), (14.1, 37.8, -28.3), "army")
    tur.box("hatch_ring_front", (5.1, 36, -22.9), (14.1, 37.8, -21.1), "army")
    tur.box("hatch_ring_a", (5.1, 36, -28.3), (6.9, 37.8, -22.9), "army")
    tur.box("hatch_ring_b", (12.3, 36, -28.3), (14.1, 37.8, -22.9), "army")
    tur.box("hatch_hole", (6.9, 36, -28.3), (12.3, 37.0, -22.9), "soot",
            faces={f: None for f in ("north", "south", "east", "west", "down")})
    tur.box("hatch_lid", (14.1, 37.8, -30.1), (15.1, 43.8, -21.1), "army")
    # sights, smoke launchers, antennas
    tur.box("pano_sight", (-12, 36, -16), (-7, 40, -11), "gunmetal", faces={"down": None})
    tur.box("pano_head", (-11.5, 40, -15.5), (-7.5, 42.5, -11.5), "gunmetal", faces={"south": "glass"})
    tur.box("gunner_sight", (-14, 34, 0), (-10, 37.5, 4), "gunmetal", faces={"south": "glass", "down": None})
    tur.box("smoke_launcher", (14.5, 28, -2), (17.5, 32, 4), "army", faces={"south": "tubes"}, mirror=True)
    tur.box("antenna_base", (-17, 36, -39), (-15, 37.5, -37), "gunmetal", faces={"down": None})
    tur.box("antenna", (-16.5, 37.5, -38.5), (-15.5, 60, -37.5), "frame", faces={"down": None})

    bar = tur.group("barrel", (0, 30.4, 6.4))
    bar.box("mantlet", (-6, 25.4, 2), (6, 35.4, 11), "army")
    bar.box("cradle", (-3.5, 27.2, 11), (3.5, 33.6, 24), "army")
    bar.box("recuperator", (1, 33.6, 11), (3, 35, 22), "gunmetal", mirror=True)
    bar.box("gun_tube", (-1.75, 28.65, 24), (1.75, 32.15, 66), "army", faces={"south": None, "north": None})
    bar.box("fume_extractor", (-2.6, 27.8, 40), (2.6, 33, 48), "army")
    bar.box("muzzle_brake", (-3.2, 27.4, 66), (3.2, 33.4, 73.6), "metal_dark",
            faces={"south": "bore", "east": "brake", "west": "brake"}, params={"rim": "metal"})
    return [m]


# V6 detail pass (child cubes only, see specs/detail_v6.py)
from specs import detail_v6 as _v6  # noqa: E402
models = _v6.wrap(models)
