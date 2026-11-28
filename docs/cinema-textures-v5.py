"""V5 orbital cinematic textures (Jupiter's ring, the energy core racing around it, the Minecraft planet it hits), into
src/main/resources/assets/skyforce/textures/effect/cinema/. Run: python docs/cinema-textures-v5.py

jupiter_ring.png  256x64  planetary ring: U = radius (inner edge 0 -> outer edge 1), V = around (tiles). Alpha = density:
                          faint dusty inner ring, dense bright main ring full of ringlets, a dark gap (the core's
                          race track, at U 0.55-0.62), the outer ring with a thin gap, a narrow outermost ringlet.
                          SpaceScene.ringDensity() mirrors this profile for the ring's shadow on Jupiter.
energy_core.png   128x128 the charged core: white-hot centre, electric blue plasma swirls, fine rays (additive)
spark.png         32x32   four-point sparkle with a soft halo (additive, tinted by vertex colour)
trail.png         64x16   light-trail cross section: U across the ribbon (soft edges, hot centre line), V along it
mc_planet.png     128x16  8 pixel-art block tiles for the voxel planet, 16x16 each: water, grass, sand, snow, stone,
                          forest, ice, cloud (low contrast: they are seen small, without mipmaps)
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


def smooth(e0, e1, x):
    t = np.clip((x - e0) / (e1 - e0), 0, 1)
    return t * t * (3 - 2 * t)


def noise1d(n, cells, rng, wrap=False):
    """Smooth 1D value noise over n samples."""
    grid = rng.random(cells + 1)
    if wrap:
        grid[-1] = grid[0]
    xs = np.linspace(0, cells, n, endpoint=False)
    i = np.floor(xs).astype(int)
    f = xs - i
    f = f * f * (3 - 2 * f)
    return grid[i] + (grid[i + 1] - grid[i]) * f


def ring_density(u):
    """Main density profile (0..1) across the ring, U 0 = inner edge. Mirrored in SpaceScene.ringDensity()."""
    d = 0.28 * smooth(0.00, 0.04, u) * (1 - smooth(0.16, 0.20, u))           # faint inner ring
    d += 0.92 * smooth(0.17, 0.21, u) * (1 - smooth(0.53, 0.555, u))         # dense main ring
    d += 0.04 * smooth(0.55, 0.56, u) * (1 - smooth(0.61, 0.62, u))          # the gap (race track)
    d += 0.66 * smooth(0.615, 0.64, u) * (1 - smooth(0.86, 0.89, u))        # outer ring
    d *= 1 - 0.85 * smooth(0.785, 0.79, u) * (1 - smooth(0.80, 0.805, u))    # thin gap in the outer ring
    d += 0.50 * smooth(0.935, 0.945, u) * (1 - smooth(0.955, 0.965, u))      # narrow outermost ringlet
    return d


def jupiter_ring():
    w, h = 256, 64
    rng = np.random.default_rng(23)
    u = (np.arange(w) + 0.5) / w
    base = ring_density(u)
    # fine ringlets: high-frequency radial structure, stronger in the dense rings
    fine = 0.55 * noise1d(w, 90, rng) + 0.30 * noise1d(w, 37, rng) + 0.15 * noise1d(w, 160, rng)
    dens = base * (0.70 + 0.55 * (fine - 0.5) * 2 * 0.5 + 0.15)
    dens = np.clip(dens, 0, 1)
    # colour across: dusty grey-brown inside, cream main ring, greyer outer ring
    cream = np.array([238.0, 224.0, 196.0])
    tan = np.array([206.0, 178.0, 140.0])
    dust = np.array([150.0, 130.0, 112.0])
    grey = np.array([196.0, 190.0, 180.0])
    col = np.zeros((w, 3))
    for i, x in enumerate(u):
        if x < 0.19:
            c = dust
        elif x < 0.56:
            k = (x - 0.19) / 0.37
            c = tan * (1 - k) + cream * k
        else:
            k = min(1.0, (x - 0.56) / 0.3)
            c = cream * (1 - k) + grey * k
        col[i] = c * (0.9 + 0.2 * fine[i])
    # azimuthal clumps: a few percent, tileable around the ring
    clump = noise1d(h, 8, rng, wrap=True)
    clump2 = noise1d(h, 16, rng, wrap=True)
    az = (0.96 + 0.035 * clump + 0.02 * clump2)[:, None]
    rgb = np.repeat(col[None, :, :], h, axis=0)
    a = np.clip(np.repeat(dens[None, :], h, axis=0) * az, 0, 1) * 255
    rgb = rgb * az[..., None]
    save(np.concatenate([rgb, a[..., None]], axis=2), "jupiter_ring.png")


def energy_core():
    n = 128
    rng = np.random.default_rng(31)
    y, x = np.mgrid[0:n, 0:n]
    dx = (x + 0.5) / n * 2 - 1
    dy = (y + 0.5) / n * 2 - 1
    r = np.sqrt(dx * dx + dy * dy)
    ang = np.arctan2(dy, dx)
    # plasma swirl: noise in (angle twisted by radius, radius)
    twist = ang + r * 5.0
    sw = np.zeros_like(r)
    for k, amp in ((3, 0.5), (7, 0.3), (13, 0.2)):
        ph = rng.random() * 6.283
        sw += amp * (0.5 + 0.5 * np.sin(twist * k + ph + np.sin(r * 9 + ph) * 1.5))
    rays = np.zeros_like(r)
    for k in range(18):
        a0 = rng.random() * 6.283
        width = 0.02 + 0.03 * rng.random()
        da = np.angle(np.exp(1j * (ang - a0)))
        rays += np.exp(-(da / width) ** 2) * (0.4 + 0.6 * rng.random())
    body = np.exp(-(r / 0.42) ** 2)
    halo = np.exp(-(r / 0.75) ** 2) * 0.5
    hot = np.exp(-(r / 0.16) ** 2)
    plasma = body * (0.55 + 0.45 * sw)
    rayl = rays * np.exp(-(r / 0.85) ** 2) * smooth(0.1, 0.3, r) * 0.55
    inten = np.clip(plasma + halo * 0.6 + rayl, 0, 1.2)
    rgb = np.zeros((n, n, 3))
    blue = np.array([90.0, 170.0, 255.0])
    cyan = np.array([150.0, 235.0, 255.0])
    white = np.array([255.0, 255.0, 255.0])
    t = np.clip(sw, 0, 1)[..., None]
    col = blue * (1 - t) + cyan * t
    w = np.clip(hot * 1.4, 0, 1)[..., None]
    col = col * (1 - w) + white * w
    rgb = col  # additive: the alpha carries the intensity
    alpha = np.clip(inten, 0, 1) * smooth(1.0, 0.92, r)
    save(np.concatenate([rgb, (alpha * 255)[..., None]], axis=2), "energy_core.png")


def spark():
    n = 32
    y, x = np.mgrid[0:n, 0:n]
    dx = (x + 0.5) / n * 2 - 1
    dy = (y + 0.5) / n * 2 - 1
    r = np.sqrt(dx * dx + dy * dy)
    star = np.exp(-(np.abs(dx) / 0.06) ** 2) * np.exp(-(np.abs(dy) / 0.9) ** 2)
    star += np.exp(-(np.abs(dy) / 0.06) ** 2) * np.exp(-(np.abs(dx) / 0.9) ** 2)
    glow = np.exp(-(r / 0.35) ** 2)
    core = np.exp(-(r / 0.12) ** 2)
    a = np.clip(star * 0.8 + glow * 0.6 + core, 0, 1) * smooth(1.0, 0.85, r)
    rgb = np.full((n, n, 3), 255.0)
    save(np.concatenate([rgb, (a * 255)[..., None]], axis=2), "spark.png")


def trail():
    w, h = 64, 16
    u = (np.arange(w) + 0.5) / w * 2 - 1
    soft = np.exp(-(u / 0.55) ** 2)
    line = np.exp(-(u / 0.12) ** 2)
    a = np.clip(soft * 0.65 + line, 0, 1) * smooth(1.0, 0.9, np.abs(u))
    rgb = np.full((h, w, 3), 255.0)
    alpha = np.repeat((a * 255)[None, :], h, axis=0)
    save(np.concatenate([rgb, alpha[..., None]], axis=2), "trail.png")


def mc_planet():
    rng = np.random.default_rng(42)
    tiles = [
        ("water", (52, 92, 196), 0.10, None),
        ("grass", (98, 160, 62), 0.16, None),
        ("sand", (219, 207, 160), 0.10, None),
        ("snow", (240, 248, 252), 0.05, None),
        ("stone", (128, 128, 128), 0.18, None),
        ("forest", (48, 104, 40), 0.22, None),
        ("ice", (150, 190, 245), 0.08, None),
        ("cloud", (250, 250, 250), 0.02, None),
    ]
    out = np.zeros((16, 16 * len(tiles), 4))
    for i, (name, c, var, _) in enumerate(tiles):
        base = np.array(c, dtype=float)
        n = rng.random((16, 16))
        if name == "water":
            # horizontal ripples, like the animated water texture's darker streaks
            yy = np.arange(16)[:, None]
            n = 0.6 * n + 0.4 * (0.5 + 0.5 * np.sin(yy * 1.3 + rng.random((1, 16)) * 2))
        if name == "forest":
            n = np.where(rng.random((16, 16)) < 0.25, n * 0.4, n)
        tile = base[None, None, :] * (1 - var + 2 * var * n[..., None])
        # a faint darker frame so neighbouring blocks read as blocks up close
        edge = np.zeros((16, 16))
        edge[0, :] = edge[15, :] = edge[:, 0] = edge[:, 15] = 1
        tile *= (1 - 0.10 * edge)[..., None]
        out[:, i * 16:(i + 1) * 16, :3] = tile
        out[:, i * 16:(i + 1) * 16, 3] = 255
    save(out, "mc_planet.png")


if __name__ == "__main__":
    jupiter_ring()
    energy_core()
    spark()
    trail()
    mc_planet()
