"""Mule: light 4x4 jeep. Part names/pivots: docs/V1-CONTRACT.md section 4.

Each wheel is two crossed boxes (a chunky octagon) under its own group, so Java can spin
wheel_* about X and steer steer_fl / steer_fr about Y.
"""
from sfspec import Model
from decals import decal, ROUNDEL_9, text_bitmap

WR = 6.4  # wheel radius (px)


def add_wheel(group, name, cx, cz, share):
    """cx = wheel centre x (outer side is +x for left wheels)."""
    p = {"radius": WR, "rim": "olive", "center": (cx, WR, cz)}
    group.box(name + "_a", (cx - 3, 0, cz - 4), (cx + 3, 2 * WR, cz + 4), "wheel", share=share + "_a", params=p)
    group.box(name + "_b", (cx - 2.5, WR - 4, cz - WR), (cx + 2.5, WR + 4, cz + WR), "wheel",
              share=share + "_b", params=p)


def models():
    num = text_bitmap("42")
    m = Model("mule", seed=42, mat_params={
        "army": {"tone": True, "wear": 0.35, "dirt_y": 9.5, "panels": [("z", 22, 5)]},
    }, decals=[
        decal(num, (14, 13.2, -2), "east", tol=1.6, only="side_wall"),
        decal(num, (-14, 13.2, -2), "west", tol=1.6, only="side_wall"),
        decal(ROUNDEL_9, (0, 17, 17.5), "up", tol=1.0, flipv=True, only="hood"),
    ])

    body = m.group("body", (0, 0, 0))
    body.box("chassis", (-11, 4.5, -27), (11, 7.2, 27), "frame")
    body.box("floor", (-14, 7.2, -26), (14, 9.2, 8), "army")
    body.box("side_wall", (12, 9.2, -26), (14, 17, 6), "army", mirror=True)
    body.box("rear_wall", (-12, 9.2, -26), (12, 17, -24), "army")
    body.box("dashboard", (-12, 9.2, 6), (12, 18, 8), "army")
    body.box("hood", (-10, 9.2, 8), (10, 17, 26), "army")
    body.box("grille", (-10, 8, 26), (10, 17, 28.8), "army", faces={"south": "grille", "north": None},
             params={"dir": "v"})
    body.box("headlight", (5.5, 12.5, 28.8), (9.5, 16.5, 29.8), "frame", faces={"south": "headlight"}, mirror=True)
    body.box("bumper", (-16, 5.5, 28.8), (16, 8, 31.5), "metal_dark")
    body.box("fender_front", (10, 13, 10), (17.6, 14.6, 27), "army", mirror=True)
    body.box("fender_rear", (12, 13, -27), (17.6, 14.6, -10), "army", mirror=True)
    body.box("taillight", (11, 12, -26.6), (13.5, 14, -26), "taillight", faces={"south": None}, mirror=True)
    # windshield
    body.box("windshield_post", (11, 17, 7), (12.5, 27, 8.5), "frame", mirror=True)
    body.box("windshield_top", (-12.5, 25.5, 7), (12.5, 27, 8.5), "frame")
    body.box("glass_windshield", (-11, 17.5, 7.4), (11, 25.5, 8.1), "glass", params={"frame": False})
    # seats: driver (+x), passenger (-x)
    body.box("seat", (3, 9.2, -4), (11.4, 12, 4), "seat", mirror=True)
    body.box("seat_back", (3, 12, -6), (11.4, 21, -4), "seat", mirror=True)
    body.box("steering_column", (6.6, 12, 4), (7.8, 16, 6), "frame")
    body.box("steering_wheel", (4.2, 15, 3.4), (10.2, 19, 4.4), "frame")
    # roll bar
    body.box("rollbar_post", (11.5, 17, -22), (13.5, 33, -20), "gunmetal", mirror=True)
    body.box("rollbar_top", (-11.5, 31, -22), (11.5, 33, -20), "gunmetal")
    body.box("rollbar_brace", (11.5, 17, -26), (13.5, 19, -22), "gunmetal", mirror=True)
    # rear gear: spare wheel (axis Z), jerry can, antenna
    body.box("spare_wheel_a", (-5, 9.5, -29), (5, 20.5, -26), "wheel",
             params={"axis": "z", "radius": 5.5, "rim": "olive", "center": (0, 15, -27.5)})
    body.box("jerry_can", (-13.5, 9.2, -29.5), (-8.5, 16.5, -26), "olive_plain")
    body.box("antenna", (13.5, 17, -25.5), (14.5, 42, -24.5), "frame")

    # wheels (radius 0.4 block, centre y 0.4)
    fl = m.group("steer_fl", (13.6, 6.4, 18.4))
    add_wheel(fl.group("wheel_fl", (13.6, 6.4, 18.4)), "wheel_fl", 13.6, 18.4, "wheel")
    fr = m.group("steer_fr", (-13.6, 6.4, 18.4))
    add_wheel(fr.group("wheel_fr", (-13.6, 6.4, 18.4)), "wheel_fr", -13.6, 18.4, "wheel")
    add_wheel(m.group("wheel_rl", (13.6, 6.4, -18.4)), "wheel_rl", 13.6, -18.4, "wheel")
    add_wheel(m.group("wheel_rr", (-13.6, 6.4, -18.4)), "wheel_rr", -13.6, -18.4, "wheel")
    return [m]


# V6 detail pass (child cubes only, see specs/detail_v6.py)
from specs import detail_v6 as _v6  # noqa: E402
models = _v6.wrap(models)
