"""V2 mounted weapon models (SimpleWeaponRenderer). Origin = mount point, +Z = forward.

Shared shapes (cluster bomb, beacon capsule) are reused by specs/projectiles_v2.py.
"""
import math

from sfspec import Model

POD_PAINT = {"ramp": "olive", "base": 3, "bands": [(6.5, 8, "yellow")]}
CLUSTER_PAINT = {"ramp": "white", "base": 2, "seam": True,
                 "bands": [(4, 5.2, "yellow"), (0, 1.2, "yellow"), (-4, -2.8, "yellow")]}
CLUSTER_NOSE = {"ramp": "white", "base": 2}


def cluster_bomb(g, y, prefix, fin_down=3.5):
    """Dispenser bomb (5 px calibre, yellow stripes, clamshell seam) centred on z = 0, axis at height y."""
    r = 2.5
    g.box(prefix + "body", (-r, y - r, -8), (r, y + r, 7), "tube", params=CLUSTER_PAINT)
    g.taper_z(prefix + "nose", (-r, r, y - r, y + r, 7), (-1.2, 1.2, y - 1.2, y + 1.2, 11), "tube",
              params=CLUSTER_NOSE, faces={"north": None})
    g.box(prefix + "fuze", (-0.5, y - 0.5, 11), (0.5, y + 0.5, 12), "brass", faces={"north": None})
    g.taper_z(prefix + "tail", (-1.5, 1.5, y - 1.5, y + 1.5, -12), (-r, r, y - r, y + r, -8), "tube",
              params=CLUSTER_NOSE, faces={"south": None})
    g.box(prefix + "fin_h", (-4.5, y - 0.25, -15.5), (4.5, y + 0.25, -10.5), "white")
    g.box(prefix + "fin_v", (-0.25, y - fin_down, -15.5), (0.25, y + 4, -10.5), "white")


def beacon_capsule(g, lg, y, prefix, strobe=False):
    """Black capsule with gold trim and fins; glowing red parts go to group lg (may equal g)."""
    r = 2.0
    g.box(prefix + "body", (-r, y - r, -5), (r, y + r, 4), "black")
    g.taper_z(prefix + "nose", (-r, r, y - r, y + r, 4), (-0.9, 0.9, y - 0.9, y + 0.9, 7.5), "black",
              faces={"north": None})
    g.taper_z(prefix + "tail", (-1.2, 1.2, y - 1.2, y + 1.2, -7), (-r, r, y - r, y + r, -5), "black",
              faces={"south": None})
    g.box(prefix + "trim", (-2.2, y - 2.2, 2.2), (2.2, y + 2.2, 2.8), "gold")
    g.box(prefix + "fin_h", (-3.5, y - 0.2, -9), (3.5, y + 0.2, -6), "gunmetal")
    g.box(prefix + "fin_v", (-0.2, y - 2.8, -9), (0.2, y + 2.8, -6), "gunmetal")
    lg.box(prefix + "band", (-2.15, y - 2.15, -1.5), (2.15, y + 2.15, 0.5), "beacon_light", params={"band": True})
    lg.box(prefix + "lens", (-0.7, y - 0.7, 7.5), (0.7, y + 0.7, 8.3), "beacon_light", faces={"north": None})
    if strobe:
        lg.box(prefix + "strobe", (-0.6, y + 2, -3.5), (0.6, y + 2.8, -2.3), "beacon_light", faces={"down": None})


def models():
    out = []

    # six-tube rocket pod; the pylon reaches 3 px up to the Marteau's outer wing (station +-2.6, 0.5, 0.2)
    pod = Model("rocket_pod", seed=41, kind="weapon")
    g = pod.group("pod", (0, 0, 0))
    g.box("pylon", (-1, -2.5, -8), (1, 3, 4), "metal")
    g.box("pod_body", (-4, -10.5, -10), (4, -2.5, 8), "tube", faces={"south": "cells"}, params=POD_PAINT)
    g.box("pod_round", (-3, -11.5, -9.5), (3, -1.5, 7.5), "tube", params=POD_PAINT)  # octagonal profile
    g.taper_z("pod_tail", (-2.5, 2.5, -9, -4, -13), (-4, 4, -10.5, -2.5, -10), "tube", faces={"south": None},
              params=POD_PAINT)
    out.append(pod)

    # seven-barrel rotary cannon for the Marteau's nose (mount 0, 0.7, 3.6); drum hides inside the nose.
    # Group `barrels` can be spun about Z by a custom renderer.
    hg = Model("heavy_gun", seed=42, kind="weapon")
    g = hg.group("gun", (0, 0, 0))
    g.box("drum", (-3.6, -3.6, -12), (3.6, 3.6, -2), "gunmetal")
    b = g.group("barrels", (0, 0, 0))
    for k in range(7):
        a = math.radians(90 + k * 360 / 7)
        cx, cy = round(2.3 * math.cos(a), 3), round(2.3 * math.sin(a), 3)
        b.box(f"barrel_{k}", (cx - 0.6, cy - 0.6, -2), (cx + 0.6, cy + 0.6, 13), "steel",
              faces={"north": None, "south": "soot"}, share="hg_barrel")
    b.box("spindle", (-0.7, -0.7, -2), (0.7, 0.7, 11), "gunmetal", faces={"north": None})
    b.box("clamp_mid", (-3.2, -3.2, 4), (3.2, 3.2, 5), "gunmetal")
    b.box("clamp_front", (-3.2, -3.2, 10), (3.2, 3.2, 11.2), "gunmetal")
    out.append(hg)

    cr = Model("cluster_bomb_rack", seed=43, kind="weapon")
    g = cr.group("rack", (0, 0, 0))
    g.box("pylon", (-1, -1, -7), (1, 2.5, 7), "metal")
    g.box("shackle", (-2, -1.5, -6), (2, -0.5, 6), "gunmetal")
    cluster_bomb(g, -4.0, "bomb_")
    out.append(cr)

    br = Model("orbital_beacon_rack", seed=44, kind="weapon")
    g = br.group("rack", (0, 0, 0))
    g.box("pylon", (-1, -1, -5), (1, 2.5, 5), "metal")
    g.box("shackle", (-1.8, -1.5, -4), (1.8, -0.5, 4), "gunmetal")
    beacon_capsule(g, g, -3.5, "beacon_")
    out.append(br)
    return out


# V6 detail pass (child cubes only, see specs/detail_v6.py)
from specs import detail_v6 as _v6  # noqa: E402
models = _v6.wrap(models)
