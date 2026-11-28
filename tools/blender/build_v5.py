"""Builds the six V5 space-weapon models (tools/blender/specs/space_v5.py) end to end:

  1. paint (tools/textures/paint.py build_model): UV atlas + pixel-art texture + layout JSON
       -> src/main/resources/assets/skyforce/textures/entity/<id>.png, tools/build/<id>.json
  2. Blender (build_scene.py): scene, standard previews, .blend, IA .bbmodel
       -> assets/skyforce/objects/<id>.bbmodel, tools/blender/blend/<id>.blend, docs/previews/<id>_*.png
  3. Blender (preview_v5.py): V5 views (mothership belly, size lineup at the recommended render scales)
  4. docs/previews/contact_sheet_v5.png (contact_sheet_v5.py)

Usage (CPython 3 with Pillow + numpy; Blender 5.x, $env:BLENDER overrides the path):
  python tools/blender/build_v5.py               (all six)
  python tools/blender/build_v5.py mothership    (some models; previews/sheet still rebuilt)
  python tools/blender/build_v5.py --paint-only  (step 1 only)
Then validate with IA's parser: powershell -File tools/validate/validate.ps1 ("ALL MODELS OK"), and the UVs of the
turned V5 elements: python tools/blender/check_uv_v5.py (validate.ps1's own check_uv.py assumes no rotation).
"""
import json
import os
import subprocess
import sys
import time

HERE = os.path.dirname(os.path.abspath(__file__))
TOOLS = os.path.dirname(HERE)
REPO = os.path.dirname(TOOLS)
sys.path[:0] = [os.path.join(TOOLS, "textures"), HERE]

import paint  # noqa: E402  (tools/textures/paint.py)
from specs import space_v5  # noqa: E402  (also registers the V5 painters)

ASSETS = os.path.join(REPO, "src", "main", "resources", "assets", "skyforce")
BLENDER = os.environ.get("BLENDER", r"C:\Program Files\Blender Foundation\Blender 5.2\blender.exe")
IDS = [m.id for m in space_v5.models()]


def blender(script, *args):
    cmd = [BLENDER, "-b", "--factory-startup", "--python-exit-code", "1", "--python", os.path.join(HERE, script),
           "--", *args]
    t = time.time()
    r = subprocess.run(cmd, cwd=REPO, capture_output=True, text=True, errors="replace")
    ok = [ln for ln in r.stdout.splitlines() if "SKYFORCE_OK" in ln]
    if r.returncode != 0 or not ok:
        print("\n".join((r.stdout + r.stderr).splitlines()[-40:]))
        raise SystemExit(f"Blender failed: {script} {args[:1]}")
    print(f"{ok[-1].strip()}  ({time.time() - t:.0f} s)")


def main(argv):
    paint_only = "--paint-only" in argv
    only = [a for a in argv if not a.startswith("--")]
    for a in only:
        if a not in IDS:
            raise SystemExit(f"unknown model {a}; V5 models: {', '.join(IDS)}")
    os.makedirs(paint.TEX_DIR, exist_ok=True)
    os.makedirs(paint.BUILD, exist_ok=True)
    built = []
    for model in space_v5.models():
        if only and model.id not in only:
            continue
        img, layout = paint.build_model(model)
        img.save(os.path.join(paint.TEX_DIR, model.id + ".png"))
        with open(os.path.join(paint.BUILD, model.id + ".json"), "w") as f:
            json.dump(layout, f, indent=1)
        cubes = sum(1 for e in layout["elements"] if e["kind"] == "cube")
        print(f"painted {model.id}: {layout['texture']['width']}x{layout['texture']['height']}, "
              f"{len(layout['elements'])} elements ({cubes} cubes)")
        built.append(model.id)
    if paint_only:
        return
    for mid in built:
        blender("build_scene.py", os.path.join("tools", "build", mid + ".json"),
                os.path.join(ASSETS, "textures", "entity", mid + ".png"), os.path.join("docs", "previews"),
                os.path.join("tools", "blender", "blend", mid + ".blend"), os.path.join(ASSETS, "objects", mid + ".bbmodel"))
    blender("preview_v5.py")
    r = subprocess.run([sys.executable, os.path.join(HERE, "contact_sheet_v5.py")], cwd=REPO)
    if r.returncode:
        raise SystemExit("contact_sheet_v5.py failed")


if __name__ == "__main__":
    main(sys.argv[1:])
