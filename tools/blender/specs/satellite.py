"""Optional orbital satellite (icon / effects). Sensor lens faces +Z; centred on the origin."""
from sfspec import Model


def models():
    m = Model("orbital_satellite", seed=31, kind="projectile")
    g = m.group("satellite", (0, 0, 0))
    g.box("bus", (-4, -4, -5), (4, 4, 5), "gold")
    g.box("arm", (4, -0.5, -0.5), (6, 0.5, 0.5), "steel", mirror=True)
    g.box("panel", (6, -0.5, -5), (22, 0.5, 5), "solar", mirror=True)
    g.box("lens_barrel", (-2.5, -2.5, 5), (2.5, 2.5, 8), "gunmetal", faces={"south": "lens"})
    g.box("dish_mast", (-0.5, 4, -0.5), (0.5, 8, 0.5), "steel")
    g.box("dish", (-3, 8, -3), (3, 9, 3), "white")
    g.box("thruster", (-1.5, -1.5, -6.5), (1.5, 1.5, -5), "metal_dark", faces={"north": "bore"})
    return [m]


# V6 detail pass (child cubes only, see specs/detail_v6.py)
from specs import detail_v6 as _v6  # noqa: E402
models = _v6.wrap(models)
