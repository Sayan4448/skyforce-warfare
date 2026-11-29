"""V7 models (docs/V7-REQUESTS.md, role models): three original cubic models.

  alien_tripod   tall three-legged walker (after the public-domain idea of H.G. Wells' 1898 novel; no film design):
                 octagonal hood on a hip hub, three splayed jointed legs, hanging tentacles, heat-ray projector
  alien_drone    small scout saucer: stepped disc, glass dome, spinning rim ring, belly eye
  heavy_bomber   four-jet long-wing heavy bomber: shoulder wing, H-less single fin, tail turret, belly bomb bay
                 (two hinged doors + visible bomb load)

IA pixels (16 px = 1 block, +X = left, +Y = up, +Z = front), scale 1, origin = entity position (ground, centre).
Bones whose name contains "glow" hold the parts meant to be drawn full-bright.

alien_tripod groups (rest pose = the modelled pose; pivots in px):
  body (0,148,0) static hip hub + root `glow` (hub lamp)
  head (0,156,0) hood, yaw/pitch; children heat_ray (0,166,30) [child heat_ray_glow: lens, emitter (0,166,55)],
                 head_glow (visor)
  legN_upper pivot = hip HN, child legN_lower pivot = knee KN; foot FN. N=0 rear, 1 front-left (+X), 2 front-right.
      direction dN = (sin aN, cos aN), aN = 180, 60, 300 deg; HN = 18 dN @ y 148, KN = 50 dN @ y 120, FN = 58 dN @ y 4
  tentacle0..2 pivots (r 8 at az 0/120/240, y 140), hang straight down 38 px
alien_drone groups: body, ring (0,5,0) spins about Y, glow
heavy_bomber groups: body, bay_doors -> bay_door_left (hinge x=+6, y=0, along Z) / bay_door_right (x=-6), bay_load
  (8 bombs, hide once dropped), glow (exhaust + nav lights). Bay opening x -6..6, z -30..26 at y 0.
"""
import math

import space_v5_paint  # noqa: F401  (registers the alien painters)
from sfspec import Model
from specs.space_v5 import round_y, disc_stack, bar, swept_fin, octagon_ring

HULL = {"ring": 8.0, "plates": 0.3}

LEG_AZ = (180.0, 60.0, 300.0)
HIP_R, HIP_Y = 18.0, 148.0
KNEE_R, KNEE_Y = 50.0, 120.0
FOOT_R, FOOT_Y = 58.0, 4.0


def _at(r, az, y):
    a = math.radians(az)
    return (r * math.sin(a), y, r * math.cos(a))


def _cube(g, name, c, half, y0, y1, mat, **kw):
    return g.box(name, (c[0] - half, y0, c[2] - half), (c[0] + half, y1, c[2] + half), mat, **kw)


def alien_tripod():
    m = Model("alien_tripod", seed=71, kind="vehicle", mat_params={"alien_hull": HULL})
    body = m.group("body", (0, HIP_Y, 0))
    round_y(body, "hub", [(136.0, 8.0), (142.0, 18.0), (150.0, 22.0), (156.0, 18.0)], "gunmetal",
            ends=(True, False))
    glow = m.group("glow", (0, 136, 0))
    glow.box("hub_lamp", (-3, 133.5, -3), (3, 136.2, 3), "alien_glow", params={"base": 4})

    for n, az in enumerate(LEG_AZ):
        h, k, f = _at(HIP_R, az, HIP_Y), _at(KNEE_R, az, KNEE_Y), _at(FOOT_R, az, FOOT_Y)
        up = m.group(f"leg{n}_upper", h)
        _cube(up, f"hip{n}", h, 4.5, HIP_Y - 5, HIP_Y + 5, "copper")
        bar(up, f"thigh{n}", (k[0], KNEE_Y + 3, k[2]), (h[0], HIP_Y - 4, h[2]), 3.0, "gunmetal",
            faces={"up": None, "down": None})
        bar(up, f"thigh_rod{n}", (k[0] * 0.92, KNEE_Y + 8, k[2] * 0.92), (h[0] * 1.3, HIP_Y - 10, h[2] * 1.3), 1.0,
            "steel", faces={"up": None, "down": None})
        lo = up.group(f"leg{n}_lower", k)
        _cube(lo, f"knee{n}", k, 4.0, KNEE_Y - 4, KNEE_Y + 4, "copper")
        mid = tuple(a + (b - a) * 0.45 for a, b in zip(f, k))
        bar(lo, f"shin{n}", (mid[0], mid[1], mid[2]), (k[0], KNEE_Y - 3.5, k[2]), 2.6, "gunmetal",
            faces={"up": None})
        bar(lo, f"piston{n}", (f[0], FOOT_Y + 5, f[2]), (mid[0], mid[1] + 2, mid[2]), 1.4, "steel",
            faces={"up": None, "down": None})
        _cube(lo, f"ankle{n}", f, 2.8, FOOT_Y + 2, FOOT_Y + 8, "copper")
        _cube(lo, f"foot{n}", f, 5.0, 0.0, FOOT_Y + 0.5, "gunmetal")
        for t in range(3):
            lo.box(f"toe{n}_{t}", (f[0] - 1.5, 0.0, f[2]), (f[0] + 1.5, 3.0, f[2] + 11.0), "steel",
                   rot=(0.0, az + 120.0 * t, 0.0), origin=(f[0], 1.5, f[2]))

    for t in range(3):
        p = _at(8.0, 120.0 * t, 140.0)
        g = m.group(f"tentacle{t}", p)
        for s in range(4):
            half = 1.6 - 0.25 * s
            _cube(g, f"tent{t}_{s}", p, half, 140.0 - 9.5 * (s + 1), 140.0 - 9.5 * s + 0.4, "steel")
        _cube(g, f"tent_claw{t}", p, 2.2, 100.0, 102.6, "copper")

    head = m.group("head", (0, 156, 0))
    round_y(head, "hood", [(156.0, 20.0), (160.0, 27.0), (168.0, 28.0), (176.0, 25.0), (182.0, 19.0),
                           (187.0, 11.0), (189.5, 5.0)], "alien_hull")
    octagon_ring(head, "cowl", 158.6, 161.0, 27.6, 2.0, "copper")
    head.box("crest", (-1.0, 186.0, -16.0), (1.0, 194.0, 8.0), "steel", faces={"down": None})
    head.box("vent", (-6.0, 172.0, -27.4), (6.0, 178.0, -25.0), "gunmetal", faces={"south": None})
    head_glow = head.group("head_glow", (0, 167, 28))
    head_glow.box("visor", (-9.0, 165.0, 26.6), (9.0, 169.0, 28.8), "alien_glow", params={"base": 4},
                  faces={"north": None})

    ray = head.group("heat_ray", (0, 166, 30))
    ray.box("ray_arm", (-2.0, 164.0, 26.0), (2.0, 168.0, 34.0), "steel")
    ray.box("ray_housing", (-5.0, 161.0, 34.0), (5.0, 171.0, 46.0), "gunmetal")
    ray.box("ray_fin", (-0.6, 171.0, 35.0), (0.6, 174.0, 44.0), "copper", faces={"down": None})
    ray.taper_z("ray_barrel", (-3.0, 3.0, 163.0, 169.0, 46.0), (-2.2, 2.2, 163.8, 168.2, 54.0), "copper",
                faces={"north": None, "south": None})
    ray_glow = ray.group("heat_ray_glow", (0, 166, 55))
    ray_glow.box("ray_lens", (-1.8, 164.2, 54.0), (1.8, 167.8, 55.0), "glow", faces={"north": None})
    return m


def alien_drone():
    m = Model("alien_drone", seed=72, kind="projectile", mat_params={"alien_hull": {"ring": 3.0, "plates": 0.3}})
    body = m.group("body", (0, 0, 0))
    disc_stack(body, "disc", [
        (2.0, 4.0, 4.5, 7.5, None),
        (4.0, 6.0, 9.0, 9.0, {"band": 1}),
        (6.0, 7.5, 8.0, 6.0, None),
    ], "alien_hull")
    round_y(body, "dome", [(7.5, 5.0), (9.5, 4.2), (11.0, 2.4)], "alien_glass", ends=(False, True))
    for t in range(3):
        p = _at(5.5, 60.0 + 120.0 * t, 0.0)
        _cube(body, f"emitter{t}", p, 1.2, 1.2, 2.2, "gunmetal", faces={"up": None})
    ring = m.group("ring", (0, 5, 0))
    octagon_ring(ring, "ring", 4.6, 5.4, 9.6, 0.8, "alien_glow", {"every": 2})
    glow = m.group("glow", (0, 1, 0))
    glow.box("eye", (-1.6, 1.0, -1.6), (1.6, 2.1, 1.6), "alien_glow", params={"base": 4}, faces={"up": None})
    return m


def _lead(x):
    """Wing leading edge z at span x (root z 46 at x 8, tip z -8 at x 176)."""
    return 46.0 + (-8.0 - 46.0) * (x - 8.0) / 168.0


def heavy_bomber():
    m = Model("heavy_bomber", seed=73, kind="projectile", mat_params={
        "camo3": {"panels": [("z", 16, 0)], "camo_scale": 26.0}})
    body = m.group("body", (0, 0, 0))
    # fuselage (hollow belly over the bay), nose, glazed cockpit, tail cone
    body.box("fuselage", (-8, 4, -40), (8, 18, 48), "camo3", faces={"north": None, "south": None, "down": None})
    body.box("belly_rail", (6, 0, -40), (8, 4, 48), "camo3", faces={"north": None, "south": None, "up": None},
             mirror=True)
    body.box("belly_fore", (-6, 0, 26), (6, 4, 48), "camo3", faces={"south": None, "up": None})
    body.box("belly_aft", (-6, 0, -40), (6, 4, -30), "camo3", faces={"north": None, "up": None})
    body.box("bay_roof", (-6, 3.6, -30), (6, 4, 26), "metal_dark",
             faces={f: None for f in ("north", "south", "east", "west", "up")})
    body.taper_z("nose", (-8, 8, 0, 18, 48), (-4, 4, 4, 12, 78), "camo3", faces={"north": None})
    body.taper_z("canopy", (-6, 6, 16, 21, 40), (-4, 4, 13, 17, 60), "glass", faces={"north": None, "down": None})
    body.taper_z("nose_glass", (-4.2, 4.2, 4.5, 11.5, 70), (-3, 3, 6, 10, 79), "glass", faces={"north": None})
    body.taper_z("tail", (-3, 3, 10, 16, -96), (-8, 8, 0, 18, -40), "camo3", faces={"south": None})
    body.box("tail_turret", (-3, 9, -101), (3, 15, -96), "glass", faces={"south": None})
    body.box("tail_gun", (-0.5, 11.5, -110), (0.5, 12.5, -101), "steel", faces={"south": None}, mirror=False)
    # long shoulder wing, swept, with four podded jet engines
    body.taper_x("wing", (8, 14, 18, -6, 46), (176, 15.2, 16.8, -30, -8), "camo3", faces={"west": None},
                 mirror=True)
    glow = m.group("glow", (0, 0, 0))
    for k, x in enumerate((52.0, 108.0)):
        z1 = _lead(x)
        z0 = z1 - 32.0
        body.box(f"pylon{k}", (x - 1, 12.5, z1 - 22), (x + 1, 15.5, z1 - 6), "gunmetal",
                 faces={"up": None, "down": None}, mirror=True)
        body.box(f"pod{k}", (x - 6, 3, z0), (x + 6, 13, z1 + 8), "camo3", faces={"north": None, "south": None},
                 mirror=True)
        body.box(f"intake{k}", (x - 5, 4, z1 + 8), (x + 5, 12, z1 + 9), "intake", faces={"north": None},
                 mirror=True)
        body.taper_z(f"nozzle{k}", (x - 4, x + 4, 5, 11, z0 - 5), (x - 6, x + 6, 3, 13, z0), "nozzle",
                     faces={"south": None}, mirror=True)
        glow.box(f"exhaust{k}", (x - 3, 6, z0 - 5.4), (x + 3, 10, z0 - 5), "glow", faces={"south": None},
                 mirror=True)
    # tail: stabiliser + swept fin
    body.taper_x("stab", (3, 14, 16.5, -94, -72), (56, 14.6, 15.8, -98, -88), "camo3", faces={"west": None},
                 mirror=True)
    swept_fin(body, "fin", -1.5, 1.5, 16.0, 56.0, (-96.0, -64.0), (-106.0, -92.0), "camo3", faces={"down": None})
    # nav lights: red on the left (+X) tip, teal on the right, white on the fin
    glow.box("nav_left", (175, 14.8, -24), (177.2, 17.2, -18), "red")
    glow.box("nav_right", (-177.2, 14.8, -24), (-175, 17.2, -18), "teal")
    glow.box("nav_tail", (-0.8, 56, -106), (0.8, 58, -102), "white", faces={"down": None})

    # bomb bay: two doors hinged on the bay edges (rotate about Z to open), and the load inside
    doors = m.group("bay_doors", (0, 0, 0))
    left = doors.group("bay_door_left", (6, 0, 0))
    left.box("door_l", (0.05, 0, -30), (6, 0.8, 26), "camo3")
    right = doors.group("bay_door_right", (-6, 0, 0))
    right.box("door_r", (-6, 0, -30), (-0.05, 0.8, 26), "camo3")
    load = m.group("bay_load", (0, 2, 0))
    for r, x in enumerate((3.0, -3.0)):
        for c, z in enumerate((-28.0, -15.0, -2.0, 11.0)):
            load.box(f"bomb{r}_{c}", (x - 1.6, 0.8, z), (x + 1.6, 3.4, z + 11.0), "olive_plain")
    return m


def models():
    return [alien_tripod(), alien_drone(), heavy_bomber()]
