"""Preview: each jet with its weapon models at the contract mount points (V1-CONTRACT section 4,
V2-CONTRACT section 2), to check that pylons meet the skin and stores clear the gear.
Writes docs/previews/<jet>_armed_{front34,side}.png. Run after paint.py:
blender -b --factory-startup --python tools/blender/preview_loadout.py [jet ...]
"""
import json
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import build_scene as bs  # noqa: E402

REPO = os.path.dirname(os.path.dirname(HERE))
TEX = os.path.join(REPO, "src", "main", "resources", "assets", "skyforce", "textures", "entity")


def px(x, y, z):
    """Contract mount point (blocks) -> IA px."""
    return (x * 16, y * 16, z * 16)


# (model, mount point in IA px); None = the aircraft itself
LOADOUTS = {
    # gun, two missile points, bomb point
    "faucon": [("faucon", None), ("jet_gun", (-7.2, 15.2, 41.6)), ("missile_pod", (30.4, 12, -9.6)),
               ("missile_pod", (-30.4, 12, -9.6)), ("bomb_rack", (0, 7.2, -3.2))],
    # gun, missiles A and B, bombs, flares
    "gerfaut": [("gerfaut", None), ("jet_gun", px(-0.5, 1.0, 3.0)),
                ("missile_pod", px(2.2, 0.75, -1.0)), ("missile_pod", px(-2.2, 0.75, -1.0)),
                ("missile_pod", px(1.2, 0.6, 0.0)), ("missile_pod", px(-1.2, 0.6, 0.0)),
                ("bomb_rack", px(0, 0.45, -0.3)), ("flare_launcher", px(0, 0.6, -3.6))],
    # heavy gun, rockets, bombs on the left station, cluster bombs on the right one (both share +-1.5), flares
    "marteau": [("marteau", None), ("heavy_gun", px(0, 0.7, 3.6)),
                ("rocket_pod", px(2.6, 0.5, 0.2)), ("rocket_pod", px(-2.6, 0.5, 0.2)),
                ("bomb_rack", px(1.5, 0.5, 0.0)), ("cluster_bomb_rack", px(-1.5, 0.5, -0.4)),
                ("flare_launcher", px(0, 0.8, -3.2))],
    # bombs left, cluster bombs right (they share +-0.6), beacon, missiles, flares
    "corbeau": [("corbeau", None), ("bomb_rack", px(0.6, 0.4, 0.2)), ("cluster_bomb_rack", px(-0.6, 0.4, -0.4)),
                ("orbital_beacon_rack", px(0, 0.4, 0.0)),
                ("missile_pod", px(1.6, 0.5, 0.0)), ("missile_pod", px(-1.6, 0.5, 0.0)),
                ("flare_launcher", px(0, 0.6, -2.4))],
}


def main(jets):
    for jet in jets:
        objs = []
        for k, (mid, mount) in enumerate(LOADOUTS[jet]):
            with open(os.path.join(HERE, "..", "build", mid + ".json")) as f:
                layout = json.load(f)
            objs += bs.build(layout, os.path.join(TEX, mid + ".png"), offset=mount, reset=k == 0)
        bs.render_views(f"{jet}_armed", objs, os.path.join(REPO, "docs", "previews"), "vehicle",
                        only=("front34", "side"))
        print(f"SKYFORCE_OK {jet}_armed")


if __name__ == "__main__":
    argv = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
    main(argv or list(LOADOUTS))
