"""Mounted weapon models (SimpleWeaponRenderer). Origin = mount point, +Z = forward."""
from sfspec import Model

MISSILE_BANDS = {"ramp": "white", "base": 4, "bands": [(6, 8, "orange"), (-5, -3.5, "yellow")]}
BOMB_PAINT = {"ramp": "olive", "base": 3, "bands": [(3.5, 5, "yellow")]}


def missile(g, y, prefix, fins_up=True):
    """1.8-block missile centred on z = 0, body axis at height y. Nose +Z."""
    g.box(prefix + "body", (-1.5, y - 1.5, -12), (1.5, y + 1.5, 12), "tube", params=MISSILE_BANDS)
    g.taper_z(prefix + "seeker", (-1.5, 1.5, y - 1.5, y + 1.5, 12), (-0.5, 0.5, y - 0.5, y + 0.5, 16.8), "gunmetal",
              faces={"north": None})
    g.box(prefix + "fin_side", (1.5, y - 0.25, -12), (4, y + 0.25, -7.5), "white", mirror=True)
    g.box(prefix + "fin_low", (-0.25, y - 4, -12), (0.25, y - 1.5, -7.5), "white")
    if fins_up:
        g.box(prefix + "fin_high", (-0.25, y + 1.5, -12), (0.25, y + 4, -7.5), "white")
    g.box(prefix + "canard_side", (1.5, y - 0.25, 8), (3, y + 0.25, 10), "white", mirror=True)


def bomb(g, y, prefix, fin_down=4.0):
    """Low-drag bomb (5 px calibre) centred on z = 0, axis at height y."""
    r = 2.5
    g.box(prefix + "body", (-r, y - r, -6), (r, y + r, 6), "tube", params=BOMB_PAINT)
    g.taper_z(prefix + "nose", (-r, r, y - r, y + r, 6), (-1.25, 1.25, y - 1.25, y + 1.25, 10.5), "tube",
              params=BOMB_PAINT, faces={"north": None})
    g.box(prefix + "fuze", (-0.5, y - 0.5, 10.5), (0.5, y + 0.5, 11.5), "brass", faces={"north": None})
    g.taper_z(prefix + "tail", (-1.25, 1.25, y - 1.25, y + 1.25, -10.5), (-r, r, y - r, y + r, -6), "tube",
              params=BOMB_PAINT, faces={"south": None})
    g.box(prefix + "fin_h", (-4, y - 0.25, -13.5), (4, y + 0.25, -9.5), "olive_plain")
    g.box(prefix + "fin_v", (-0.25, y - fin_down, -13.5), (0.25, y + 4, -9.5), "olive_plain")


def models():
    out = []

    gun = Model("jet_gun", seed=3, kind="weapon")
    g = gun.group("gun", (0, 0, 0))
    g.box("housing", (-1.5, -1.5, -4), (1.5, 1.5, 3), "gunmetal")
    g.box("barrel", (-1, -1, 3), (1, 1, 9), "steel", faces={"north": None})
    g.box("muzzle", (-1.25, -1.25, 9), (1.25, 1.25, 11), "gunmetal", faces={"south": "bore"})
    g.box("feed", (-1, -2.5, -3), (1, -1.5, 1), "metal_dark", faces={"up": None})
    out.append(gun)

    pod = Model("missile_pod", seed=4, kind="weapon")
    g = pod.group("pod", (0, 0, 0))
    # pylon reaches 1 px above the mount and sits behind it, so it meets the wing skin; the missile
    # nose sticks out ahead of the leading edge
    g.box("pylon", (-1, -2.5, -12), (1, 1, 0), "metal")
    g.box("rail", (-1.5, -3.5, -12), (1.5, -2.5, 6), "gunmetal")
    missile(g, -5.0, "missile_", fins_up=False)
    out.append(pod)

    # mount sits 2.4 px under the fuselage: pylon reaches up, bomb clears the ground when parked
    rack = Model("bomb_rack", seed=5, kind="weapon")
    g = rack.group("rack", (0, 0, 0))
    g.box("pylon", (-1, -1, -6), (1, 2.5, 6), "metal")
    g.box("shackle", (-2, -1.5, -5), (2, -0.5, 5), "gunmetal")
    bomb(g, -4.0, "bomb_", fin_down=3.0)
    out.append(rack)

    fl = Model("flare_launcher", seed=6, kind="weapon")
    g = fl.group("launcher", (0, 0, 0))
    g.box("mount", (-1.5, -1, -2), (1.5, 0, 2), "metal")
    g.box("box", (-3, -4.5, -4), (3, -1, 4), "gunmetal", faces={"down": "tubes", "north": "tubes", "east": "hazard",
                                                              "west": "hazard"})
    out.append(fl)
    return out


# V6 detail pass (child cubes only, see specs/detail_v6.py)
from specs import detail_v6 as _v6  # noqa: E402
models = _v6.wrap(models)
