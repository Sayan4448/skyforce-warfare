"""V2 projectile models: nose +Z, centred on the origin."""
from sfspec import Model
from specs.parts import glow_quad
from specs.weapons_v2 import cluster_bomb, beacon_capsule

OLIVE = {"ramp": "olive", "base": 2}


def models():
    out = []

    m = Model("rocket_projectile", seed=51, kind="projectile")
    g = m.group("rocket", (0, 0, 0))
    g.box("body", (-1, -1, -8), (1, 1, 5), "tube", params={"ramp": "olive", "base": 3, "bands": [(-8, -6.5, "white")]})
    g.box("warhead", (-1.2, -1.2, 5), (1.2, 1.2, 7.5), "tube",
          params={"ramp": "olive", "base": 2, "bands": [(6, 7, "yellow")]})
    g.taper_z("nose", (-1.2, 1.2, -1.2, 1.2, 7.5), (-0.3, 0.3, -0.3, 0.3, 10.5), "tube", params=OLIVE,
              faces={"north": None})
    g.box("fin_side", (1, -0.2, -8), (2.6, 0.2, -5.5), "steel", mirror=True)
    g.box("fin_v", (-0.2, -2.6, -8), (0.2, 2.6, -5.5), "steel")
    glow_quad(g, "exhaust", (-0.8, -0.8, -8.6), (0.8, 0.8, -8.1))
    out.append(m)

    m = Model("bomblet_projectile", seed=52, kind="projectile")
    g = m.group("bomblet", (0, 0, 0))
    paint = {"ramp": "yellow", "base": 3, "bands": [(-0.5, 0.5, "olive")]}
    g.box("body", (-2, -1.5, -3), (2, 1.5, 3), "tube", params=paint)
    g.box("body_round", (-1.5, -2, -2.8), (1.5, 2, 2.8), "tube", params=paint)
    g.box("fuze", (-0.6, -0.6, 3), (0.6, 0.6, 4.2), "brass", faces={"north": None})
    g.taper_z("decelerator", (-1.6, 1.6, -1.6, 1.6, -5.2), (-0.7, 0.7, -0.7, 0.7, -3), "white",
              faces={"south": None})
    out.append(m)

    # beacon: body in root group `beacon`, glowing red parts in root group `light` (blink / full-bright)
    m = Model("beacon_projectile", seed=53, kind="projectile")
    g = m.group("beacon", (0, 0, 0))
    lg = m.group("light", (0, 0, 0))
    beacon_capsule(g, lg, 0.0, "", strobe=True)
    g.box("antenna", (-0.3, 2, -4.5), (0.3, 5, -3.9), "frame", faces={"down": None})
    out.append(m)

    m = Model("artillery_shell_projectile", seed=54, kind="projectile")
    g = m.group("shell", (0, 0, 0))
    g.box("body", (-2, -2, -6), (2, 2, 3), "tube", params={"ramp": "olive", "base": 3, "bands": [(1.5, 3, "yellow")]})
    g.box("driving_band", (-2.2, -2.2, -4.6), (2.2, 2.2, -3.6), "copper")
    g.taper_z("ogive", (-2, 2, -2, 2, 3), (-0.9, 0.9, -0.9, 0.9, 8), "tube", params={"ramp": "olive", "base": 3},
              faces={"north": None})
    g.box("fuze", (-0.9, -0.9, 8), (0.9, 0.9, 9.2), "brass", faces={"north": None})
    g.taper_z("fuze_tip", (-0.9, 0.9, -0.9, 0.9, 9.2), (-0.3, 0.3, -0.3, 0.3, 10.5), "steel", faces={"north": None})
    glow_quad(g, "tracer", (-1.4, -1.4, -6.6), (1.4, 1.4, -6.1))
    out.append(m)

    # optional: the unopened dispenser in flight (same shape as on cluster_bomb_rack)
    m = Model("cluster_bomb_projectile", seed=55, kind="projectile")
    g = m.group("cluster_bomb", (0, 0, 0))
    cluster_bomb(g, 0.0, "")
    out.append(m)
    return out


# V6 detail pass (child cubes only, see specs/detail_v6.py)
from specs import detail_v6 as _v6  # noqa: E402
models = _v6.wrap(models)
