"""V4 preview: the classic bomb_projectile next to the 12 special bomb projectiles, at their real exported size
(x1.25), laid out on a grid so their sizes compare (the nuke is fatter, the titan is the longest).
Writes docs/previews/bombs_v4_lineup_{front34,top}.png. Run after paint.py and build_scene.py:
blender -b --factory-startup --python tools/blender/preview_bombs.py
"""
import json
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import build_scene as bs  # noqa: E402

REPO = os.path.dirname(os.path.dirname(HERE))
TEX = os.path.join(REPO, "src", "main", "resources", "assets", "skyforce", "textures", "entity")
BOMBS = ["bomb", "nuke_bomb", "napalm_bomb", "thermobaric_bomb", "bunker_buster", "titan_bomb", "emp_bomb",
         "singularity_bomb", "cryo_bomb", "tesla_bomb", "seismic_bomb", "smoke_bomb", "shrapnel_bomb"]
COLS, DX, DZ = 5, 2.6 * 16, 5.0 * 16  # grid step in IA px (columns along X, rows along -Z)


def main():
    objs = []
    for k, b in enumerate(BOMBS):
        mid = b + "_projectile"
        with open(os.path.join(HERE, "..", "build", mid + ".json")) as f:
            layout = json.load(f)
        col, row = k % COLS, k // COLS
        # bombs lie on the ground (axis 1 block up) so the lineup reads like stores on a trolley
        objs += bs.build(layout, os.path.join(TEX, mid + ".png"), offset=(-col * DX, 16, -row * DZ), reset=k == 0)
    bs.render_views("bombs_v4_lineup", objs, os.path.join(REPO, "docs", "previews"), "vehicle",
                    only=("front34", "top"))
    print("SKYFORCE_OK bombs_v4_lineup")


if __name__ == "__main__":
    main()
