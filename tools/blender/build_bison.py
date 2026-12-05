"""Builds the V9 Bison: V6-painted entity atlas, item icon, Blender scene + IA .bbmodel (like build_v7.py).

Usage: python tools/blender/build_bison.py [--paint-only]
"""
import json
import os
import sys

import build_v7  # sets sys.path (tools/textures, tools/blender) and runs Blender

sys.path.insert(0, build_v7.TOOLS)
import paint  # noqa: E402
import icons  # noqa: E402
import textures_v6  # noqa: E402
from specs import bison  # noqa: E402

paint.SPEC_MODULES.append("bison")

ICON = [
    "................",
    "................",
    ".....k..........",
    ".....k..........",
    "..OOOOOOOO......",
    ".OOOOOOOOOOooooD",
    ".OOOOOOOOOO.....",
    "OOOOOOOOOOOOOOO.",
    "OOOOOOOOOOOOOOOO",
    "oooooooooooooooo",
    "okkkkkkkkkkkkkko",
    "kOkKOkKOkKOkKOkK",
    ".kkkkkkkkkkkkkk.",
    "................",
    "................",
    "................",
]


def main(argv):
    os.makedirs(paint.BUILD, exist_ok=True)
    textures_v6.build_entities(["bison"])
    icons.render(icons.grid(ICON)).save(os.path.join(textures_v6.TEX, "item", "bison.png"))
    if "--paint-only" in argv:
        return
    model = bison.models()[0]  # atlas layout for Blender: same spec and packer as build_entities
    textures_v6.prepare(model)
    _, layout = paint.build_model(model)
    with open(os.path.join(paint.BUILD, "bison.json"), "w") as f:
        json.dump(layout, f, indent=1)
    a = build_v7.ASSETS
    build_v7.blender("build_scene.py", os.path.join("tools", "build", "bison.json"),
                     os.path.join(a, "textures", "entity", "bison.png"), os.path.join("docs", "previews"),
                     os.path.join("tools", "blender", "blend", "bison.blend"), os.path.join(a, "objects", "bison.bbmodel"))


if __name__ == "__main__":
    main(sys.argv[1:])
