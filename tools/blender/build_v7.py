"""Builds the V7 models (tools/blender/specs/v7.py): paint + Blender scene, previews and IA .bbmodel, like build_v5.py.

Usage: python tools/blender/build_v7.py [alien_tripod|alien_drone|heavy_bomber ...] [--paint-only]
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
from specs import v7 as space_v5  # noqa: E402  (V7 models, see specs/v7.py)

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


if __name__ == "__main__":
    main(sys.argv[1:])
