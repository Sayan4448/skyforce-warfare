"""Generates the cinematic space textures into
src/main/resources/assets/skyforce/textures/effect/cinema/. Run: python docs/cinema-textures.py

jupiter.png  512x256 equirectangular gas giant: cream / tan / rust belts, turbulent band edges, Great Red Spot
stars.png    512x256 equirectangular starfield with a faint violet-blue nebula band (opaque: the scene backdrop)
io.png       128x64  sulphur-yellow moon with volcanic spots
europa.png   128x64  ice-white moon with brown cracks
flare.png    64x64   smooth radial glow (white, alpha falloff) for the sun, cores and impact flashes
white.png    8x8     plain white (tinted untextured glows: atmospheres)
Deterministic (fixed seeds), numpy + Pillow.
"""
import math
import os

import numpy as np
from PIL import Image

OUT = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources",
                   "assets", "skyforce", "textures", "effect", "cinema")
os.makedirs(OUT, exist_ok=True)


def save(arr, name):
    img = Image.fromarray(np.clip(arr, 0, 255).astype(np.uint8), "RGBA")
    img.save(os.path.join(OUT, name), optimize=True)
    print("wrote", name, img.size)


def value_noise(w, h, cells_x, cells_y, rng, wrap_x=True):
    """Smooth value noise, tileable horizontally (planets wrap around in longitude)."""
    grid = rng.random((cells_y + 1, cells_x + (0 if wrap_x else 1)))
    ys = np.linspace(0, cells_y, h, endpoint=False)
    xs = np.linspace(0, cells_x, w, endpoint=False)
    y0 = np.floor(ys).astype(int)
    x0 = np.floor(xs).astype(int)
    fy = ys - y0
    fx = xs - x0
    fy = fy * fy * (3 - 2 * fy)
    fx = fx * fx * (3 - 2 * fx)
    x1 = (x0 + 1) % grid.shape[1] if wrap_x else x0 + 1
    y1 = np.minimum(y0 + 1, cells_y)
    a = grid[y0][:, x0]
    b = grid[y0][:, x1]
    c = grid[y1][:, x0]
    d = grid[y1][:, x1]
    top = a + (b - a) * fx[None, :]
    bot = c + (d - c) * fx[None, :]
    return top + (bot - top) * fy[:, None]


def fbm(w, h, base_x, base_y, octaves, rng, gain=0.5):
    total = np.zeros((h, w))
    amp, norm = 1.0, 0.0
    for o in range(octaves):
        total += amp * value_noise(w, h, base_x * 2 ** o, base_y * 2 ** o, rng)
        norm += amp
        amp *= gain
    return total / norm


def hexc(s):
    s = s.lstrip("#")
    return np.array([int(s[i:i + 2], 16) for i in (0, 2, 4)], dtype=float)


def jupiter():
    w, h = 512, 256
    rng = np.random.default_rng(11)
    lat = (np.arange(h) + 0.5) / h * 2 - 1            # -1 (north pole) .. 1 (south pole)
    lon = (np.arange(w) + 0.5) / w                    # 0 .. 1
    # turbulence warps the band latitude so the belts wave and curl
    warp = (fbm(w, h, 6, 4, 5, rng) - 0.5) * 0.10
    warp += (fbm(w, h, 24, 16, 3, rng) - 0.5) * 0.035
    la = lat[:, None] + warp
    # band palette from north to south (latitude stops, colour)
    stops = [
        (-1.00, "#6f6a73"), (-0.82, "#8b7b6c"), (-0.66, "#b79c7c"), (-0.55, "#d8c3a0"),
        (-0.45, "#a4704a"), (-0.37, "#c98e5c"), (-0.30, "#efe2c6"), (-0.18, "#f3e9d2"),
        (-0.10, "#b8794a"), (-0.03, "#8e5534"), (0.04, "#d7a777"), (0.10, "#f1e4c8"),
        (0.20, "#e8d3ae"), (0.27, "#a8673e"), (0.34, "#c3875a"), (0.42, "#efe0c2"),
        (0.52, "#c9a27a"), (0.62, "#9d7b62"), (0.78, "#857466"), (1.00, "#6a6670"),
    ]
    sl = np.array([s[0] for s in stops])
    sc = np.array([hexc(s[1]) for s in stops])
    flat = np.clip(la, -1, 1).ravel()
    idx = np.clip(np.searchsorted(sl, flat) - 1, 0, len(sl) - 2)
    t = (flat - sl[idx]) / (sl[idx + 1] - sl[idx])
    t = t * t * (3 - 2 * t)
    col = sc[idx] + (sc[idx + 1] - sc[idx]) * t[:, None]
    col = col.reshape(h, w, 3)
    # fine streaks along the bands + darker festoons
    streak = fbm(w, h, 64, 48, 3, rng)
    col *= (0.88 + 0.24 * streak)[..., None]
    fest = fbm(w, h, 18, 30, 4, rng)
    col *= (1.0 - 0.18 * np.clip((fest - 0.62) * 4, 0, 1))[..., None]

    # Great "Red Spot": an elliptical swirl with a pale collar, in the northern belts here (not the south like the real
    # one) so it faces the cinematic cameras, which see the planet's upper half
    cx, cy, rx, ry = 0.64, 0.37, 0.052, 0.038
    dx = (lon[None, :] - cx)
    dx = (dx + 0.5) % 1.0 - 0.5
    dy = ((np.arange(h) + 0.5) / h)[:, None] - cy
    d = np.sqrt((dx / rx) ** 2 + (dy / ry) ** 2)
    ang = np.arctan2(dy / ry, dx / rx)
    swirl = 0.5 + 0.5 * np.sin(ang * 2 + d * 7.0)
    spot = np.clip(1.25 - d, 0, 1)
    spot = spot * spot * (3 - 2 * spot)
    red = hexc("#b9432a") * (0.86 + 0.18 * swirl[..., None])
    collar = np.clip(1 - np.abs(d - 1.15) * 4, 0, 1)
    col = col * (1 - spot[..., None]) + red * spot[..., None]
    col = col * (1 - 0.6 * collar[..., None]) + hexc("#f4e8d2") * 0.6 * collar[..., None]
    # a couple of white ovals
    for (ox, oy, orx, ory) in ((0.25, 0.69, 0.018, 0.012), (0.33, 0.70, 0.015, 0.010), (0.88, 0.33, 0.02, 0.012)):
        ddx = ((lon[None, :] - ox) + 0.5) % 1.0 - 0.5
        dd = np.sqrt((ddx / orx) ** 2 + ((((np.arange(h) + 0.5) / h)[:, None] - oy) / ory) ** 2)
        o = np.clip(1.2 - dd, 0, 1)[..., None]
        col = col * (1 - o) + hexc("#fbf6ec") * o
    alpha = np.full((h, w, 1), 255.0)
    save(np.concatenate([col, alpha], axis=2), "jupiter.png")


def stars():
    w, h = 512, 256
    rng = np.random.default_rng(5)
    img = np.zeros((h, w, 3))
    # nebula: a diagonal-ish band of violet / blue haze
    neb = fbm(w, h, 8, 4, 5, rng)
    yy = (np.arange(h) / h)[:, None]
    xx = (np.arange(w) / w)[None, :]
    band = np.exp(-((yy - 0.5 - 0.18 * np.sin(xx * 2 * math.pi)) ** 2) / 0.012)
    haze = np.clip((neb - 0.45) * 2.2, 0, 1) * band
    img += haze[..., None] * np.array([46.0, 22.0, 70.0])
    img += (np.clip((neb - 0.6) * 3, 0, 1) * band)[..., None] * np.array([10.0, 30.0, 60.0])
    # stars: many faint, few bright with a cross
    n = 1400
    xs = rng.integers(0, w, n)
    ys = rng.integers(0, h, n)
    mag = rng.random(n) ** 3
    tint = rng.random(n)
    for x, y, m, tt in zip(xs, ys, mag, tint):
        c = np.array([255.0, 244.0, 230.0]) if tt < 0.6 else (np.array([200.0, 220.0, 255.0]) if tt < 0.85 else np.array([255.0, 210.0, 170.0]))
        v = 70 + 185 * m
        img[y, x] = np.maximum(img[y, x], c * v / 255)
        if m > 0.55:
            for ox, oy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                img[(y + oy) % h, (x + ox) % w] = np.maximum(img[(y + oy) % h, (x + ox) % w], c * v * 0.45 / 255)
    alpha = np.full((h, w, 1), 255.0)
    save(np.concatenate([img, alpha], axis=2), "stars.png")


def moon(name, base, dark, spots, seed):
    w, h = 128, 64
    rng = np.random.default_rng(seed)
    n = fbm(w, h, 6, 3, 5, rng)
    col = hexc(base)[None, None, :] * (0.75 + 0.4 * n[..., None])
    m = fbm(w, h, 16, 8, 3, rng)
    col = col * (1 - 0.5 * np.clip((m - 0.6) * 4, 0, 1))[..., None] + hexc(dark) * 0.5 * np.clip((m - 0.6) * 4, 0, 1)[..., None]
    for _ in range(spots):
        x, y, r = rng.integers(0, w), rng.integers(8, h - 8), rng.integers(1, 4)
        for yy in range(max(0, y - r), min(h, y + r + 1)):
            for xx in range(x - r, x + r + 1):
                if (xx - x) ** 2 + (yy - y) ** 2 <= r * r:
                    col[yy, xx % w] = col[yy, xx % w] * 0.4 + hexc(dark) * 0.6
    alpha = np.full((h, w, 1), 255.0)
    save(np.concatenate([col, alpha], axis=2), name)


def flare():
    s = 64
    y, x = np.mgrid[0:s, 0:s]
    d = np.sqrt((x - s / 2 + 0.5) ** 2 + (y - s / 2 + 0.5) ** 2) / (s / 2)
    a = np.clip(1 - d, 0, 1) ** 2.2
    a = a * 0.75 + np.clip(1 - d * 3.2, 0, 1) ** 1.5 * 0.25
    img = np.zeros((s, s, 4))
    img[..., :3] = 255
    img[..., 3] = a * 255
    save(img, "flare.png")


def white():
    img = np.full((8, 8, 4), 255.0)
    save(img, "white.png")


if __name__ == "__main__":
    jupiter()
    stars()
    moon("io.png", "#d9c25a", "#7a4a1e", 26, 21)
    moon("europa.png", "#e7ded0", "#8a6a4e", 6, 22)
    flare()
    white()
