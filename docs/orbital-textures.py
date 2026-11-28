"""Generates the orbital strike effect textures (pixel-art, glow-friendly) into
src/main/resources/assets/skyforce/textures/effect/. Run: python docs/orbital-textures.py

Textures are mostly white/greyscale with alpha so the renderer can tint each layer;
ring.png and marker.png bake their own colours. All are rendered additively.
"""
import math
import os
import random

from PIL import Image

OUT = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources",
                   "assets", "skyforce", "textures", "effect")
os.makedirs(OUT, exist_ok=True)


def save(img, name):
    img.save(os.path.join(OUT, name))
    print("wrote", name, img.size)


def q(v, steps=6):
    """Quantise 0..1 to a few levels for a pixel-art look."""
    v = max(0.0, min(1.0, v))
    return round(v * steps) / steps


def ring():
    # U = around the ring (tiles), V = inner (0) -> outer (15). Banded like planetary rings.
    w, h = 128, 16
    img = Image.new("RGBA", (w, h))
    rnd = random.Random(7)
    # (alpha, r, g, b) per radial row: faint inner dust, bright band, gap, wide band, gap, outer band
    rows = [
        (50, 140, 220, 255), (90, 170, 235, 255),
        (220, 235, 250, 255), (255, 255, 255, 255), (210, 220, 245, 255),
        (25, 120, 180, 255),
        (150, 255, 236, 190), (200, 255, 242, 205), (235, 255, 248, 225), (200, 255, 242, 205), (140, 255, 230, 180),
        (20, 120, 180, 255),
        (170, 160, 230, 255), (120, 130, 210, 255),
        (60, 110, 180, 255), (25, 90, 150, 255),
    ]
    for x in range(w):
        # energy glyphs every 16 px + sparse sparkles so the spin reads clearly
        glyph = (x % 16) in (0, 1, 2) or (x % 32) in (8,)
        for y in range(h):
            a, r, g, b = rows[y]
            if glyph and 2 <= y <= 10:
                a = min(255, a + 60)
            if rnd.random() < 0.06:
                a = min(255, a + 70)
            if rnd.random() < 0.04:
                a = a // 2
            img.putpixel((x, y), (r, g, b, a))
    save(img, "ring.png")


def beam():
    # U = across the beam (bright centre, stepped falloff), V = along the beam (tiles vertically).
    w, h = 32, 64
    img = Image.new("RGBA", (w, h))
    rnd = random.Random(11)
    streaks = [rnd.randrange(4, 28) for _ in range(6)]
    for y in range(h):
        pulse = 0.75 + 0.25 * math.cos(2 * math.pi * y / 16.0)
        for x in range(w):
            d = abs((x + 0.5) - w / 2) / (w / 2)  # 0 centre .. 1 edge
            core = q(1.0 - d ** 1.6, 7)
            v = core * pulse
            for s in streaks:
                if x == s and (y + s * 3) % 64 < 24:
                    v = min(1.0, v + 0.35)
            img.putpixel((x, y), (255, 255, 255, int(255 * q(v, 8))))
    save(img, "beam.png")


def swirl():
    # Diagonal helix stripes, tileable, for the rotating beam cylinders.
    w = h = 32
    img = Image.new("RGBA", (w, h))
    for y in range(h):
        for x in range(w):
            t = ((x + y) % 16) / 16.0
            v = max(0.0, 1.0 - abs(t - 0.5) * 3.2)
            t2 = ((x * 2 - y) % 32) / 32.0
            v = max(v, 0.45 * max(0.0, 1.0 - abs(t2 - 0.5) * 5.0))
            img.putpixel((x, y), (255, 255, 255, int(255 * q(v, 5))))
    save(img, "swirl.png")


def glow():
    # Stepped radial glow with a faint four-point star (flares, orbs, impact light).
    s = 32
    img = Image.new("RGBA", (s, s))
    c = s / 2
    for y in range(s):
        for x in range(s):
            dx, dy = (x + 0.5 - c) / c, (y + 0.5 - c) / c
            d = math.hypot(dx, dy)
            v = max(0.0, 1.0 - d) ** 1.8
            star = max(0.0, 1.0 - abs(dx) * 10) * max(0.0, 1.0 - abs(dy)) + \
                max(0.0, 1.0 - abs(dy) * 10) * max(0.0, 1.0 - abs(dx))
            v = min(1.0, v + 0.55 * star)
            img.putpixel((x, y), (255, 255, 255, int(255 * q(v, 7))))
    save(img, "glow.png")


def dome():
    # Hexagonal energy cells (Voronoi edges of a lattice periodic in the texture).
    w, h = 64, 56
    a1, a2 = (16.0, 0.0), (8.0, 14.0)
    # unique lattice points inside one texture period, then tiled by +-period offsets
    base = set()
    for i in range(-8, 9):
        for j in range(-8, 9):
            px, py = i * a1[0] + j * a2[0], i * a1[1] + j * a2[1]
            base.add((px % w, py % h))
    pts = [(px + ox, py + oy) for px, py in base for ox in (-w, 0, w) for oy in (-h, 0, h)]
    img = Image.new("RGBA", (w, h))
    rnd = random.Random(3)
    for y in range(h):
        for x in range(w):
            ds = sorted(math.hypot(x + 0.5 - px, y + 0.5 - py) for px, py in pts)
            edge = ds[1] - ds[0]
            if edge < 1.1:
                v = 0.9
            elif edge < 2.2:
                v = 0.45
            else:
                v = 0.10 + 0.08 * max(0.0, 1.0 - ds[0] / 8.0)
            if rnd.random() < 0.02:
                v = min(1.0, v + 0.4)
            img.putpixel((x, y), (255, 255, 255, int(255 * q(v, 6))))
    save(img, "dome.png")


def shockwave():
    # U = around (tiles), V = trailing edge (0) -> leading edge (15).
    w, h = 64, 16
    img = Image.new("RGBA", (w, h))
    rnd = random.Random(5)
    for x in range(w):
        jitter = rnd.random() * 0.25
        for y in range(h):
            t = y / (h - 1)
            v = t ** 2.2 * (0.8 + jitter)
            if y >= h - 2:
                v = 1.0
            img.putpixel((x, y), (255, 255, 255, int(255 * q(v, 6))))
    save(img, "shockwave.png")


def marker():
    # Top-down target marker: outer ring, dashed inner ring, crosshair with gap, inward chevrons.
    s = 64
    img = Image.new("RGBA", (s, s))
    c = s / 2
    red, orange, pale = (255, 60, 40), (255, 140, 60), (255, 210, 150)
    for y in range(s):
        for x in range(s):
            dx, dy = x + 0.5 - c, y + 0.5 - c
            d = math.hypot(dx, dy)
            ang = math.atan2(dy, dx)
            col, a = None, 0
            if 29.5 <= d <= 31.5:
                col, a = red, 230
            elif 27.5 <= d < 29.5:
                col, a = red, 70
            elif 20.5 <= d <= 22 and int((ang + math.pi) / (2 * math.pi) * 24) % 2 == 0:
                col, a = orange, 200
            elif (abs(dx) < 1.0 or abs(dy) < 1.0) and 6 < d < 27:
                col, a = orange, 170
            elif 2.0 <= d <= 3.5:
                col, a = pale, 240
            # chevrons pointing to the centre on the four axes
            for k in range(4):
                th = k * math.pi / 2
                ux, uy = math.cos(th), math.sin(th)
                along = dx * ux + dy * uy
                across = abs(-dx * uy + dy * ux)
                if 23 <= along <= 27 and across <= (along - 23) * 0.9:
                    col, a = pale, 230
            if col:
                img.putpixel((x, y), col + (a,))
    save(img, "marker.png")


def flash_vignette():
    # Screen flash: soft centre, saturated edges (stretched full screen by the overlay).
    s = 128
    img = Image.new("RGBA", (s, s))
    c = s / 2
    for y in range(s):
        for x in range(s):
            d = min(1.0, math.hypot(x + 0.5 - c, y + 0.5 - c) / (c * 1.15))
            v = 0.25 + 0.75 * d ** 1.6
            img.putpixel((x, y), (255, 255, 255, int(255 * v)))
    save(img, "flash_vignette.png")


if __name__ == "__main__":
    ring(); beam(); swirl(); glow(); dome(); shockwave(); marker(); flash_vignette()
