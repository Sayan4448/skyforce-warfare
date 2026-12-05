"""Builds the V9 aircraft (specs/v9_air.py) exactly like build_v7.py, plus their 16x16 item icons.

Usage: python tools/blender/build_v9_air.py [harfang|albatros ...] [--paint-only]
"""
import os
import sys

import build_v7
from PIL import Image, ImageDraw
from specs import v9_air

build_v7.space_v5 = v9_air
build_v7.IDS = [m.id for m in v9_air.models()]


def icon(model):
    """Top view of the spec (nose up) on 16x16, drawn bottom to top, lighter with height."""
    elems = sorted(model.elems(), key=lambda e: max(p[1] for p in e.corners))
    pts = [(p[0], p[2]) for e in elems for p in e.corners]
    z_lo, z_hi = min(z for _, z in pts), max(z for _, z in pts)
    span = max(max(abs(x) for x, _ in pts) * 2, z_hi - z_lo)
    ys = [max(p[1] for p in e.corners) for e in elems]
    img = Image.new("RGBA", (64, 64))
    d = ImageDraw.Draw(img)
    for e, y in zip(elems, ys):
        if e.mat in ("flame", "glow", "cockpit", "seat", "instruments"):
            continue
        xs, zs = [p[0] for p in e.corners], [p[2] for p in e.corners]
        g = 200 if e.mat == "glass" else int(60 + 90 * (y - min(ys)) / (max(ys) - min(ys)))
        d.rectangle([32 - max(xs) / span * 60, 32 - (max(zs) - (z_lo + z_hi) / 2) / span * 60,
                     32 - min(xs) / span * 60, 32 - (min(zs) - (z_lo + z_hi) / 2) / span * 60],
                    fill=(g, g + 6, g + 14, 255))
    return img.resize((16, 16), Image.BOX)


if __name__ == "__main__":
    only = [a for a in sys.argv[1:] if not a.startswith("--")]
    build_v7.main(sys.argv[1:])
    for m in v9_air.models():
        if not only or m.id in only:
            icon(m).save(os.path.join(build_v7.ASSETS, "textures", "item", m.id + ".png"))
