"""Projectile models: nose +Z, centred on the origin."""
from sfspec import Model
from specs.weapons import missile, bomb


def models():
    out = []
    m = Model("missile_projectile", seed=11, kind="projectile")
    g = m.group("missile", (0, 0, 0))
    missile(g, 0.0, "")
    g.box("exhaust", (-1, -1, -12.6), (1, 1, -12), "glow", faces={f: None for f in ("east", "west", "up", "down", "south")})
    out.append(m)

    b = Model("bomb_projectile", seed=12, kind="projectile")
    g = b.group("bomb", (0, 0, 0))
    bomb(g, 0.0, "")
    out.append(b)

    s = Model("shell_projectile", seed=13, kind="projectile")
    g = s.group("shell", (0, 0, 0))
    g.box("case", (-1, -1, -3), (1, 1, 1.5), "brass")
    g.taper_z("tip", (-1, 1, -1, 1, 1.5), (-0.4, 0.4, -0.4, 0.4, 4.5), "steel", faces={"north": None})
    g.box("tracer", (-0.75, -0.75, -3.5), (0.75, 0.75, -3), "glow", faces={"south": None})
    out.append(s)
    return out


# V6 detail pass (child cubes only, see specs/detail_v6.py)
from specs import detail_v6 as _v6  # noqa: E402
models = _v6.wrap(models)
