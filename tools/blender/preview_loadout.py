"""Preview: the Faucon with its weapon models at the contract mount points (V1-CONTRACT section 4),
to check that pylons meet the skin. Writes docs/previews/faucon_armed_*.png. Run after paint.py:
blender -b --factory-startup --python tools/blender/preview_loadout.py
"""
import json
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import build_scene as bs  # noqa: E402

REPO = os.path.dirname(os.path.dirname(HERE))
TEX = os.path.join(REPO, "src", "main", "resources", "assets", "skyforce", "textures", "entity")
# (model, mount point in IA px) from the contract: gun, two missile points, bomb point
LOADOUT = [("faucon", None), ("jet_gun", (-7.2, 15.2, 41.6)), ("missile_pod", (30.4, 12, -9.6)),
           ("missile_pod", (-30.4, 12, -9.6)), ("bomb_rack", (0, 7.2, -3.2))]

objs = []
for k, (mid, mount) in enumerate(LOADOUT):
    with open(os.path.join(HERE, "..", "build", mid + ".json")) as f:
        layout = json.load(f)
    objs += bs.build(layout, os.path.join(TEX, mid + ".png"), offset=mount, reset=k == 0)
bs.render_views("faucon_armed", objs, os.path.join(REPO, "docs", "previews"), "vehicle", only=("front34", "side"))
print("SKYFORCE_OK faucon_armed")
