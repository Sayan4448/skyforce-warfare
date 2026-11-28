"""SkyForce V5 textures: the 6 space remote icons and the 12 space effect textures.

Usage:
    python tools/textures_v5.py                 -> writes every texture + docs/previews/textures_v5.png
    python tools/textures_v5.py --previews DIR  -> also writes x8 / x4 working previews into DIR

Outputs
    src/main/resources/assets/skyforce/textures/item/<id>.png          16x16 icons (same renderer rules as
        tools/textures/icons.py: material letters -> 6-shade ramps, top-left light, dark 1 px outline)
    src/main/resources/assets/skyforce/textures/effect/space/<name>.png effect textures (RGBA, power of two)
    docs/previews/textures_v5.png                                       preview sheet

Effect texture conventions (all colours are BAKED; draw them with a white vertex colour, tint/fade with the vertex
colour / alpha). RGB is the un-premultiplied hue everywhere (also where alpha = 0, so linear filtering never makes dark
fringes) and alpha is the intensity / opacity. Additive = `BombRenderTypes.glow` (src*alpha + dst), alpha-blended =
`BombRenderTypes.smoke` (translucent). Every texture is fully transparent on its outer border.

  name            size     layout                                                              blend
  plasma          128x128  sphere sprite (billboard): white-hot core, blue-white body with       additive
                           convection cells, bright limb, blue corona; sphere edge at r = 0.55
                           of the half size, corona fades to 0 at r = 1
  plasma_trail    32x128   U = across (bright centre), V = along the trail; tiles seamlessly    additive
                           in V (scroll V, fade the tail with vertex alpha)
  accretion_disk  128x128  top-down disc (lay it flat, spin it): transparent hole r < 0.2,      additive
                           white-hot inner edge r = 0.22-0.3 -> yellow -> orange -> red, fades
                           to 0 at r = 0.98; spiral streaks; rotationally seamless
  lensing_ring    128x128  camera-facing billboard around the black core: transparent inside   additive
                           r = 0.36, thin photon ring at r = 0.38 (+ ghost at 0.415), soft
                           blue-white lensing halo with smeared star arcs out to r = 1;
                           Doppler side (left, -U) ~25 % brighter
  portal_vortex   128x128  top-down spinning vortex: near-black opaque centre, 3 dark violet    alpha-blended
                           spiral arms, bright violet rim at r = 0.80 turning green at           (additive also
                           r = 0.86, fades to 0 at r = 0.98; spin it                             works: rim only)
  alien_glow      128x128  radial sprite: mint-white core, green glow, 6 soft rays, faint       additive
                           hexagonal tech ring at r = 0.55
  alien_beam      32x128   U = across (white-green core, green, emerald halo), V = along;      additive
                           pulses every 32 px + helical streaks, tiles seamlessly in V
  meteor_fire     64x128   U = across, V = along the plume; white-yellow core, orange, red      additive
                           turbulent edges; tiles seamlessly in V (fade the tail with vertex alpha)
  rock_dust       128x128  dust puff sprite, brown-grey, lit from the top-left, lumpy edge      alpha-blended
                           (rotate each billboard randomly)
  warhead_trail   32x128   U = across, V = along; thin re-entry streak: white core, orange,     additive
                           red edge, fast streaks; tiles seamlessly in V
  jupiter_ring    128x64   U = around the ring (tiles seamlessly in U), V = inner edge (v = 0)  either (alpha =
                           -> outer edge (v = 1); cream / ochre / dusty bands with a dark gap,    ring opacity)
                           alpha 0 on both edges
  energy_core     128x128  radial sprite: white core, cyan glow, violet edge, 7 crackling        additive
                           lightning arcs and a soft 4-point flare; fades to 0 at r = 1

(r is the distance from the centre in units of the half size, so r = 1 touches the middle of each edge.)
"""
import math
import os
import sys

import numpy as np
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.dirname(HERE)
sys.path.insert(0, os.path.join(HERE, "textures"))
import icons  # noqa: E402  (reuse: shapes, ramps and material letters of the V1-V4 icons)
from materials import hx  # noqa: E402

ASSETS = os.path.join(REPO, "src", "main", "resources", "assets", "skyforce", "textures")
ITEM_OUT = os.path.join(ASSETS, "item")
FX_OUT = os.path.join(ASSETS, "effect", "space")
SHEET = os.path.join(REPO, "docs", "previews", "textures_v5.png")

# ======================================================================================================================
# Icons
# ======================================================================================================================
RAMPS = dict(icons.RAMPS)
RAMPS.update({k: [hx(c) for c in v] for k, v in {
    "jupiter": ["4a230e", "7a3f18", "a85d24", "cf8238", "e8ae66", "f6dcaa"],
    "space": ["04060d", "080d1c", "0e1630", "152043", "1d2c58", "283b70"],
    "rock": ["2f2b28", "433e3a", "5a534d", "726a62", "8c8379", "a89e92"],
    "alien": ["0a3512", "0f5a1c", "16802a", "22aa3c", "52dc62", "b6ffbc"],
    "alien_hull": ["161d19", "1f2823", "29342d", "334139", "3e4f45", "4b5f53"],
    "hot": ["5a1206", "8e2408", "c8460e", "f07c18", "ffc040", "fff3c4"],
    "hazard": ["5e4a0c", "866a12", "b08e18", "d8b022", "f0cc38", "fbe680"],
}.items()})

MATS = dict(icons.MATS)
MATS.update({
    "1": ("jupiter", 3), "2": ("jupiter", 5), "3": ("jupiter", 1), "5": ("space", 1), "4": ("rock", 3),
    "6": ("rock", 1), "7": ("rock", 5), "8": ("alien", 4), "9": ("alien", 2), "0": ("white", 5), "#": ("alien_hull", 3),
    "f": ("alien_hull", 1), "*": ("hot", 4), "+": ("hot", 3), "@": ("void", 0), "%": ("navy", 1), "&": ("plasma", 3),
    "=": ("frame", 2), "~": ("electric", 4), "^": ("red", 5), "$": ("gold", 5), "!": ("hazard", 4), "?": ("hot", 5),
    ":": ("plasma", 5),
})
# letters that keep their tone (screens, glows, lights): the V1-V4 ones plus the V5 pictogram colours
FLAT = set(icons.FLAT) | set("1235467890*+@~^$!?:")


def render_icon(c):
    """Same shading as tools/textures/icons.render (top/left silhouette edge +1 shade, bottom/right -1, dark 1 px
    outline from the darkest shade of the touching material), with the V5 materials."""
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = img.load()

    def solid(x, y):
        return 0 <= x < 16 and 0 <= y < 16 and c[y][x] is not None

    for y in range(16):
        for x in range(16):
            m = c[y][x]
            if m is None:
                continue
            ramp, idx = MATS[m]
            if m not in FLAT:
                if not solid(x, y - 1) or not solid(x - 1, y):
                    idx += 1
                elif not solid(x, y + 1) or not solid(x + 1, y):
                    idx -= 1
            r = RAMPS[ramp]
            px[x, y] = r[max(0, min(len(r) - 1, idx))]
    for y in range(16):
        for x in range(16):
            if c[y][x] is not None:
                continue
            nb = [c[y + dy][x + dx] for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)) if solid(x + dx, y + dy)]
            if nb:
                d = RAMPS[MATS[nb[0]][0]][0]
                px[x, y] = (int(d[0] * 0.55), int(d[1] * 0.55), int(d[2] * 0.55), 255)
    return img


def overlay(c, x0, y0, rows):
    """Paints a sub-grid (e.g. a screen pictogram) at (x0, y0); '.' keeps what is there."""
    for j, row in enumerate(rows):
        for i, ch in enumerate(row):
            if ch != ".":
                c[y0 + j][x0 + i] = ch
    return c


def jupiter_cannon_remote():
    # navy casing with gold trim, plasma emitter on top; screen: Jupiter + ring firing a blue plasma ball
    c = icons.grid([
        "..........~0~...",
        "...........~....",
        "..........DSD...",
        "..QQQQQQQQDSDQ..",
        "..QXXXXXXXXXXQ..",
        "..X5555555555X..",
        "..X5555555555X..",
        "..X5555555555X..",
        "..X5555555555X..",
        "..X5555555555X..",
        "..X5555555555X..",
        "..XXXXXXXXXXXX..",
        "..XdXeXdXX^^XX..",
        "..XXXXXXXXXXXX..",
        "..XQQXXXXXXQQX..",
        "...%%%%%%%%%%...",
    ])
    return overlay(c, 3, 5, [
        "55555555~5",
        "5225555~0~",
        "111155E5~5",
        "$$$$$E5555",
        "1331555555",
        "5115555555",
    ])


def meteor_remote():
    # gunmetal casing with orange hazard trim and whip antenna; screen: rock fragment falling with a fire trail
    c = icons.grid([
        "...?............",
        "...S............",
        "...S............",
        "..dDd...........",
        ".DDDDDDDDDDDDD..",
        ".D55555555555D..",
        ".D55555555555D..",
        ".D55555555555D..",
        ".D55555555555D..",
        ".D55555555555D..",
        ".D55555555555D..",
        ".DDDDDDDDDDDDD..",
        ".DttDdDdDDRRDD..",
        ".DDDDDDDDDDDDD..",
        ".DtDtDtDtDtDtD..",
        "..ddddddddddd...",
    ])
    return overlay(c, 2, 5, [
        "55555555*?5",
        "555555*?*55",
        "55556*+*555",
        "557446+5555",
        "5747446.555",
        "5644665.555",
    ])


def black_hole_remote():
    # round dark-violet casing with a porthole: black core, orange accretion disc, violet halo
    c = icons.grid([
        "........:.......",
        "........&.......",
        ".....======.....",
        "...==========...",
        "..===&&&&&&===..",
        "..==&@@@@@@&==..",
        ".==&@@@@@@@@&==.",
        ".==&@@@@@@@@&==.",
        ".==&@@@@@@@@&==.",
        ".==&@@@@@@@@&==.",
        "..==&@@@@@@&==..",
        "..===&&&&&&===..",
        "...==^=====~==..",
        "....========....",
        ".....======.....",
        "................",
    ])
    return overlay(c, 4, 5, [
        "..::::..",
        ".:?@@?:.",
        "*+@@@@+*",
        "?*@@@@*?",
        ".:+**+:.",
        "..::::..",
    ])


def mothership_remote():
    # organic alien casing with two green-tipped prongs; lens screen: saucer firing a green beam
    c = icons.grid([
        "...8........8...",
        "...#........#...",
        "...##......##...",
        "....########....",
        "..############..",
        ".##5555555555##.",
        ".#555555555555#.",
        ".#555555555555#.",
        ".#555555555555#.",
        ".#555555555555#.",
        ".##5555555555##.",
        "..############..",
        "..#8#9#88#9#8#..",
        "...##########...",
        "....ff....ff....",
        "................",
    ])
    return overlay(c, 2, 5, [
        "...4774...",
        ".64444446.",
        "6486868486",
        "....88....",
        "...9889...",
        "..988889..",
    ])


def cruise_missile_remote():
    # two-grip flight controller with a stick and a nose-camera screen (horizon + crosshair + target)
    c = icons.grid([
        "................",
        "......RR........",
        "......kk........",
        ".......m........",
        "..DDDDDDDDDDDD..",
        ".DDLLLLLLLLLLDD.",
        ".DDLLLLLLLLLLDD.",
        ".DDLLLLLLLLLLDD.",
        ".DDLLLLLLLLLLDD.",
        ".DDLLLLLLLLLLDD.",
        ".DDDDDDDDDDDDDD.",
        "DDYdDDDDDDDdRDDD",
        "DDDDDDdddDDDDDDD",
        "DDDDD......DDDDD",
        ".DDD........DDD.",
        "..d..........d..",
    ])
    return overlay(c, 3, 5, [
        "00llllll00",
        "0lllllllL0",
        "lllL^^LLLL",
        "0LLLLLLLL0",
        "00LLLLLL00",
    ])


def mirv_remote():
    # launch console: raised red safety cover on top, hazard band; screen: the bus splitting into a fan of warheads
    c = icons.grid([
        "......^^^^......",
        "......^RR^......",
        "......^^^^......",
        ".......==.......",
        "..DDDDDDDDDDDD..",
        "..D5555555555D..",
        "..D5555555555D..",
        "..D5555555555D..",
        "..D5555555555D..",
        "..D5555555555D..",
        "..DDDDDDDDDDDD..",
        "..DSdRRdDDLdYD..",
        "..DDDDDDDDDDDD..",
        "..!b!b!b!b!b!b..",
        "..b!b!b!b!b!b!..",
        "...dddddddddd...",
    ])
    return overlay(c, 3, 5, [
        "....00....",
        "...*++*...",
        "..*.++.*..",
        ".*.+..+.*.",
        "?..?..?..?",
    ])


ICONS = {
    "jupiter_cannon_remote": jupiter_cannon_remote,
    "meteor_remote": meteor_remote,
    "black_hole_remote": black_hole_remote,
    "mothership_remote": mothership_remote,
    "cruise_missile_remote": cruise_missile_remote,
    "mirv_remote": mirv_remote,
}

# ======================================================================================================================
# Effect textures
# ======================================================================================================================


def _lattice(px, py, seed):
    return np.random.default_rng(seed).random((py, px))


def vnoise(x, y, px, py, seed):
    """Smooth value noise at float lattice coords (x, y), periodic with px x py lattice cells."""
    t = _lattice(px, py, seed)
    x0 = np.floor(x).astype(int)
    y0 = np.floor(y).astype(int)
    fx, fy = x - x0, y - y0
    fx = fx * fx * (3 - 2 * fx)
    fy = fy * fy * (3 - 2 * fy)
    xa, xb = x0 % px, (x0 + 1) % px
    ya, yb = y0 % py, (y0 + 1) % py
    a = t[ya, xa] * (1 - fx) + t[ya, xb] * fx
    b = t[yb, xa] * (1 - fx) + t[yb, xb] * fx
    return a * (1 - fy) + b * fy


def fbm(x, y, px, py, seed, octaves=4, gain=0.5):
    """Fractal value noise in [0, 1], periodic with px x py cells at the first octave."""
    total, amp, norm = 0.0, 1.0, 0.0
    for k in range(octaves):
        f = 2 ** k
        total = total + amp * vnoise(x * f, y * f, px * f, py * f, seed + 101 * k)
        norm += amp
        amp *= gain
    return total / norm


def smoothstep(e0, e1, x):
    t = np.clip((x - e0) / (e1 - e0), 0.0, 1.0)
    return t * t * (3 - 2 * t)


def gauss(x, mu, sigma):
    return np.exp(-0.5 * ((x - mu) / sigma) ** 2)


def ramp(t, stops):
    """Piecewise-linear colour ramp. stops = [(t, (r, g, b)), ...] with increasing t; returns (..., 3)."""
    t = np.asarray(t, dtype=float)
    ts = np.array([s[0] for s in stops])
    cols = np.array([s[1] for s in stops], dtype=float)
    out = np.empty(t.shape + (3,))
    for ch in range(3):
        out[..., ch] = np.interp(t, ts, cols[:, ch])
    return out


def to_image(hue, alpha):
    """hue (H, W, 3) in 0..1 (un-premultiplied), alpha (H, W) in 0..1 -> RGBA image."""
    a = np.clip(alpha, 0.0, 1.0)
    rgb = np.clip(hue, 0.0, 1.0)
    arr = np.dstack([rgb, a[..., None]])
    return Image.fromarray(np.round(arr * 255).astype(np.uint8), "RGBA")


def emission_to_image(e, floor_hue):
    """Additive emission e (H, W, 3, may exceed 1) -> hue + alpha: alpha = brightest channel, hue = e / alpha.
    Where the emission is ~0 the hue falls back to floor_hue (H, W, 3) so filtered edges keep their colour."""
    a = np.clip(e.max(axis=2), 0.0, 1.0)
    safe = np.maximum(a, 1e-4)[..., None]
    hue = np.where(a[..., None] > 2e-3, np.clip(e / safe, 0.0, 1.0), floor_hue)
    # quantisation: alpha below half a step would become 0 anyway; keep it exact
    return to_image(hue, a)


def centred(size):
    """Pixel-centre coordinates in units of the half size: x, y in (-1, 1), r, theta (0..1 turn, +x = 0, ccw up)."""
    c = (np.arange(size) + 0.5) / (size / 2) - 1.0
    x, y = np.meshgrid(c, c)
    r = np.hypot(x, y)
    th = (np.arctan2(-y, x) / (2 * np.pi)) % 1.0
    return x, y, r, th


def strip_coords(w, h):
    """u across in (0, 1), v along in (0, 1) at pixel centres."""
    u = (np.arange(w) + 0.5) / w
    v = (np.arange(h) + 0.5) / h
    return np.meshgrid(u, v)


def border_clear(img):
    """Forces alpha 0 on the 1 px border (clamped sampling never smears a glow onto the quad edge)."""
    arr = np.array(img)
    arr[0, :, 3] = arr[-1, :, 3] = 0
    arr[:, 0, 3] = arr[:, -1, 3] = 0
    return Image.fromarray(arr, "RGBA")


# ---- plasma ball ---------------------------------------------------------------------------------------------------
def plasma():
    s = 128
    x, y, r, th = centred(s)
    R = 0.55
    inside = r < R
    # sphere surface coordinates -> convection cells drift around the limb (foreshortened)
    zz = np.sqrt(np.clip(R * R - r * r, 0, None)) / R
    lon = np.arctan2(x, zz) / np.pi
    lat = np.arcsin(np.clip(-y / R, -1, 1)) / np.pi
    cells = fbm((lon + 1) * 9, (lat + 1) * 9, 18, 18, 7, octaves=4)
    fil = np.abs(fbm((lon + 1) * 7, (lat + 1) * 7, 14, 14, 19, octaves=4) - 0.5) * 2  # 0 on ridges
    ridges = np.clip(1 - fil * 5, 0, 1) ** 2 * 0.8
    rr = r / R
    body = 0.78 + 0.32 * cells + 0.35 * ridges
    limb = gauss(r, R - 0.015, 0.03) * 0.9
    hot = np.clip(1 - rr / 0.45, 0, 1) ** 1.5
    hue_in = ramp(rr - 0.25 * ridges, [(0.0, (1.0, 1.0, 1.0)), (0.35, (0.85, 0.97, 1.0)), (0.75, (0.45, 0.78, 1.0)),
                                       (1.0, (0.35, 0.62, 1.0))])
    e_in = hue_in * (body[..., None] + 0.6 * hot[..., None]) + limb[..., None] * np.array([0.7, 0.92, 1.0])
    # corona with faint streamers
    streak = fbm(th * 24, r * 3, 24, 64, 31, octaves=3)
    out = np.clip(r - R, 0, None)
    cor = (0.85 * np.exp(-out / 0.07) + 0.35 * np.exp(-out / 0.2)) * (0.75 + 0.5 * streak)
    cor = cor * smoothstep(1.0, 0.82, r)
    hue_out = ramp(out / (1 - R), [(0.0, (0.55, 0.85, 1.0)), (0.3, (0.3, 0.6, 1.0)), (1.0, (0.18, 0.35, 1.0))])
    e_out = hue_out * cor[..., None]
    edge = smoothstep(R - 0.01, R + 0.01, r)[..., None]
    e = e_in * (1 - edge) + e_out * edge
    e = np.where(inside[..., None], np.maximum(e, e_out), e)
    return border_clear(emission_to_image(e, hue_out))


# ---- trails ----------------------------------------------------------------------------------------------------------
def streaks(u, v, seed, nu=8, nv=4, octaves=3):
    """Noise stretched along V (long streaks), periodic in V over the texture length."""
    return fbm(u * nu, v * nv, 64, nv, seed, octaves=octaves)


def plasma_trail():
    w, h = 32, 128
    u, v = strip_coords(w, h)
    d = np.abs(u - 0.5) * 2  # 0 centre .. 1 edge
    n = streaks(u, v, 41, nu=10, nv=4)
    n2 = streaks(u, v, 43, nu=24, nv=8)
    wob = (fbm(v * 4, np.zeros_like(v), 4, 1, 47, octaves=2) - 0.5) * 0.12
    dd = np.abs(u - 0.5 + wob) * 2
    core = gauss(dd, 0, 0.09)
    mid = gauss(dd, 0, 0.3) * (0.6 + 0.6 * n)
    out = gauss(dd, 0, 0.55) * 0.45 * (0.5 + n2)
    i = (core * 1.3 + mid * 0.8 + out) * smoothstep(1.0, 0.8, d)
    hue = ramp(dd, [(0.0, (1, 1, 1)), (0.12, (0.8, 0.95, 1)), (0.35, (0.4, 0.75, 1)), (1.0, (0.2, 0.4, 1))])
    e = hue * i[..., None]
    return clear_sides(emission_to_image(e, hue))


def clear_sides(img):
    arr = np.array(img)
    arr[:, 0, 3] = arr[:, -1, 3] = 0
    return Image.fromarray(arr, "RGBA")


def meteor_fire():
    w, h = 64, 128
    u, v = strip_coords(w, h)
    # turbulent centre line and width, periodic in v
    wob = (fbm(v * 3, np.full_like(v, 0.3), 3, 2, 51, octaves=3) - 0.5) * 0.18
    width = 0.75 + 0.5 * fbm(v * 4, np.full_like(v, 1.7), 4, 2, 53, octaves=2)
    dd = np.abs(u - 0.5 + wob) * 2 / width
    turb = fbm(u * 6, v * 6, 6, 6, 57, octaves=5)
    tongues = streaks(u, v, 59, nu=12, nv=3, octaves=4)
    heat = np.clip(1.05 - dd * 1.15 + (turb - 0.5) * 0.7 + (tongues - 0.5) * 0.5, 0, 1.25)
    i = smoothstep(0.0, 0.55, heat) * smoothstep(1.0, 0.85, np.abs(u - 0.5) * 2)
    hue = ramp(heat, [(0.0, (0.55, 0.06, 0.02)), (0.35, (0.9, 0.25, 0.04)), (0.6, (1.0, 0.55, 0.1)),
                      (0.85, (1.0, 0.85, 0.35)), (1.05, (1.0, 0.98, 0.85)), (1.25, (1, 1, 1))])
    e = hue * (i * (0.55 + 0.6 * np.clip(heat, 0, 1)))[..., None]
    return clear_sides(emission_to_image(e, hue))


def warhead_trail():
    w, h = 32, 128
    u, v = strip_coords(w, h)
    n = streaks(u, v, 61, nu=14, nv=6, octaves=3)
    n2 = streaks(u, v, 63, nu=30, nv=12, octaves=2)
    dd = np.abs(u - 0.5) * 2
    core = gauss(dd, 0, 0.07)
    mid = gauss(dd, 0, 0.2) * (0.55 + 0.7 * n)
    out = gauss(dd, 0, 0.42) * 0.4 * (0.4 + n2)
    i = (core * 1.4 + mid * 0.85 + out) * smoothstep(1.0, 0.8, dd)
    hue = ramp(dd - 0.15 * (n - 0.5), [(0.0, (1, 0.98, 0.9)), (0.1, (1, 0.85, 0.5)), (0.3, (1, 0.5, 0.12)),
                                        (0.6, (0.85, 0.22, 0.05)), (1.0, (0.5, 0.08, 0.03))])
    e = hue * i[..., None]
    return clear_sides(emission_to_image(e, hue))


def alien_beam():
    w, h = 32, 128
    u, v = strip_coords(w, h)
    dd = np.abs(u - 0.5) * 2
    pulse = 0.8 + 0.2 * np.cos(2 * np.pi * v * 4)  # 4 pulses per tile (every 32 px)
    helix = np.clip(1 - np.abs(((u * 1.0 + v * 4) % 1.0) - 0.5) * 6, 0, 1) ** 2
    helix2 = np.clip(1 - np.abs(((u * 1.0 - v * 4) % 1.0) - 0.5) * 8, 0, 1) ** 2
    n = streaks(u, v, 71, nu=12, nv=8, octaves=2)
    core = gauss(dd, 0, 0.1)
    mid = gauss(dd, 0, 0.3) * (0.7 + 0.3 * pulse) * (0.75 + 0.4 * n)
    halo = gauss(dd, 0, 0.6) * 0.3
    swirl = (helix + 0.7 * helix2) * gauss(dd, 0.45, 0.25) * 0.55
    i = (core * 1.4 * pulse + mid + halo + swirl) * smoothstep(1.0, 0.8, dd)
    hue = ramp(dd, [(0.0, (0.92, 1.0, 0.92)), (0.15, (0.6, 1.0, 0.6)), (0.4, (0.3, 1.0, 0.42)), (1.0, (0.1, 0.7, 0.35))])
    e = hue * i[..., None]
    return clear_sides(emission_to_image(e, hue))


# ---- discs and rings -------------------------------------------------------------------------------------------------
def accretion_disk():
    s = 128
    x, y, r, th = centred(s)
    rin = 0.22
    t = np.clip((r - rin) / (0.98 - rin), 0, 1)  # 0 inner edge .. 1 outer edge
    # spiral streaks: noise along a logarithmic spiral, periodic around the disc
    sp = th + 0.35 * np.log(np.maximum(r, 0.05))
    n1 = fbm(sp * 12, r * 10, 12, 64, 81, octaves=4)
    n2 = fbm(sp * 40, r * 30, 40, 128, 83, octaves=2)
    lanes = 0.45 + 0.9 * n1 ** 1.5 + 0.45 * (n2 - 0.5)
    gaps = 1 - 0.45 * gauss(r, 0.5, 0.012) - 0.3 * gauss(r, 0.71, 0.01)
    prof = smoothstep(0.195, 0.235, r) * (0.25 + 0.95 * np.exp(-t / 0.22) + 0.35 * np.exp(-t / 0.6))
    prof = prof * smoothstep(0.98, 0.82, r)
    i = prof * lanes * gaps
    hue = ramp(t - 0.1 * (n1 - 0.5), [(0.0, (1.0, 0.98, 0.92)), (0.12, (1.0, 0.9, 0.62)), (0.35, (1.0, 0.68, 0.25)),
                                      (0.6, (0.98, 0.42, 0.1)), (1.0, (0.7, 0.14, 0.05))])
    e = hue * i[..., None]
    inner_rim = gauss(r, 0.225, 0.008)[..., None] * np.array([0.6, 0.6, 0.55])
    return border_clear(emission_to_image(e + inner_rim, hue))


def lensing_ring():
    s = 128
    x, y, r, th = centred(s)
    doppler = 0.8 + 0.2 * np.cos(2 * np.pi * (th - 0.5))  # left side brighter
    photon = gauss(r, 0.38, 0.011) * 1.2 + gauss(r, 0.415, 0.007) * 0.45
    out = np.clip(r - 0.38, 0, None)
    halo = (0.5 * np.exp(-out / 0.05) + 0.22 * np.exp(-out / 0.22)) * smoothstep(0.37, 0.39, r)
    # smeared star arcs: short tangential streaks at random radii
    rng = np.random.default_rng(91)
    arcs = np.zeros_like(r)
    for _ in range(26):
        rr = rng.uniform(0.44, 0.92)
        t0 = rng.uniform(0, 1)
        span = rng.uniform(0.02, 0.07) * (0.5 / rr)
        dth = np.abs(((th - t0 + 0.5) % 1.0) - 0.5)
        arcs += gauss(r, rr, 0.006) * smoothstep(span, span * 0.3, dth) * rng.uniform(0.25, 0.6)
    fade = smoothstep(1.0, 0.8, r)
    i = (photon * doppler + halo * (0.85 + 0.15 * doppler) + arcs) * fade
    hue = ramp(out, [(0.0, (1.0, 0.95, 0.82)), (0.04, (0.95, 0.95, 1.0)), (0.2, (0.7, 0.82, 1.0)),
                     (0.6, (0.5, 0.65, 1.0))])
    e = hue * i[..., None]
    e = e * smoothstep(0.355, 0.365, r)[..., None]  # nothing inside the shadow
    return border_clear(emission_to_image(e, hue))


def portal_vortex():
    s = 128
    x, y, r, th = centred(s)
    sp = th * 3 + 2.2 * np.log(np.maximum(r, 0.03))  # 3 arms, strong twist
    arms = 0.5 + 0.5 * np.cos(2 * np.pi * sp)
    n = fbm(th * 16 + r * 6, r * 12, 16, 64, 101, octaves=4)
    arms = np.clip(arms * 0.8 + (n - 0.5) * 0.7, 0, 1)
    depth = smoothstep(0.08, 0.75, r)  # 0 = deep centre
    base = ramp(depth, [(0.0, (0.01, 0.0, 0.02)), (0.5, (0.07, 0.01, 0.12)), (1.0, (0.16, 0.04, 0.26))])
    arm_col = ramp(depth, [(0.0, (0.05, 0.0, 0.1)), (0.5, (0.3, 0.08, 0.5)), (1.0, (0.62, 0.25, 0.95))])
    hue = base + (arm_col - base) * (arms ** 1.5)[..., None]
    rim_v = gauss(r, 0.80, 0.03)
    rim_g = gauss(r, 0.87, 0.018)
    sparks = (fbm(th * 48, r * 20, 48, 64, 103, octaves=2) > 0.68) * gauss(r, 0.87, 0.05)
    rv = np.clip(rim_v * 1.1, 0, 1)[..., None]
    hue = hue * (1 - rv) + np.array([0.58, 0.3, 1.0]) * rv
    rg = np.clip(rim_g * 1.1 + 0.8 * sparks, 0, 1)[..., None]
    hue = hue * (1 - rg) + np.array([0.4, 1.0, 0.5]) * rg
    alpha = np.where(r < 0.8, 0.97 - 0.12 * depth * (1 - arms), 0.0)
    alpha = np.maximum(alpha, np.clip(rim_v * 1.2 + rim_g * 1.1 + sparks * 0.6, 0, 1))
    alpha = alpha * smoothstep(0.98, 0.9, r)
    return border_clear(to_image(hue, alpha))


def jupiter_ring():
    w, h = 128, 64
    u, v = strip_coords(w, h)
    # radial structure: faint inner dust, bright main ring, dark gap, outer pale ring, thin ringlet
    prof = (0.18 * smoothstep(0.02, 0.14, v) * smoothstep(0.3, 0.18, v)
            + 0.95 * smoothstep(0.22, 0.3, v) * smoothstep(0.62, 0.55, v)
            + 0.6 * smoothstep(0.66, 0.7, v) * smoothstep(0.88, 0.82, v)
            + 0.55 * gauss(v, 0.92, 0.012))
    fine = fbm(np.zeros_like(v) + 0.5, v * 48, 1, 48, 111, octaves=3)  # ringlets (radial only)
    clumps = fbm(u * 16, v * 8, 16, 8, 113, octaves=3)  # slow variation around the ring
    a = prof * (0.6 + 0.6 * fine) * (0.85 + 0.25 * clumps)
    a = a * smoothstep(0.0, 0.04, v) * smoothstep(1.0, 0.96, v)
    hue = ramp(v + 0.08 * (fine - 0.5), [(0.0, (0.55, 0.45, 0.36)), (0.25, (0.82, 0.7, 0.54)), (0.4, (0.98, 0.92, 0.78)),
                                         (0.55, (0.9, 0.74, 0.5)), (0.7, (0.78, 0.7, 0.6)), (0.9, (0.85, 0.82, 0.76)),
                                         (1.0, (0.7, 0.68, 0.64))])
    hue = hue * (0.9 + 0.2 * clumps)[..., None]
    return to_image(hue, np.clip(a, 0, 1))


# ---- glows -----------------------------------------------------------------------------------------------------------
def alien_glow():
    s = 128
    x, y, r, th = centred(s)
    rays = np.clip(np.cos(2 * np.pi * th * 6), 0, 1) ** 12 * np.exp(-r / 0.35) * 0.5
    hexd = np.maximum.reduce([np.abs(x * np.cos(a) + y * np.sin(a)) for a in np.arange(6) * np.pi / 3])
    hexring = gauss(hexd, 0.5, 0.012) * 0.35 * (0.6 + 0.4 * np.cos(2 * np.pi * th * 12) ** 2)
    i = 1.3 * np.exp(-r / 0.07) + 0.75 * np.exp(-r / 0.2) + 0.25 * np.exp(-r / 0.45) + rays + hexring
    i = i * smoothstep(1.0, 0.75, r)
    hue = ramp(r, [(0.0, (0.88, 1.0, 0.92)), (0.12, (0.55, 1.0, 0.6)), (0.4, (0.3, 1.0, 0.42)), (1.0, (0.12, 0.8, 0.35))])
    e = hue * i[..., None]
    return border_clear(emission_to_image(e, hue))


def energy_core():
    s = 128
    x, y, r, th = centred(s)
    rng = np.random.default_rng(121)
    bolts = np.zeros_like(r)
    # crackling arcs: jagged random walks out of the core, drawn as soft lines
    for k in range(7):
        a = 2 * np.pi * (k + rng.uniform(-0.3, 0.3)) / 7
        a0 = a
        px, py = 0.0, 0.0
        length = rng.uniform(0.55, 0.8)
        steps = 14
        for st in range(steps):
            a += rng.uniform(-0.45, 0.45) - 0.15 * (a - a0)
            nx, ny = px + np.cos(a) * length / steps, py + np.sin(a) * length / steps
            # distance from each pixel to the segment
            sx, sy = nx - px, ny - py
            l2 = sx * sx + sy * sy
            tt = np.clip(((x - px) * sx + (y - py) * sy) / l2, 0, 1)
            dist = np.hypot(x - (px + tt * sx), y - (py + tt * sy))
            fade = 1 - st / steps
            bolts = np.maximum(bolts, (gauss(dist, 0, 0.008) + 0.35 * gauss(dist, 0, 0.025)) * fade)
            if rng.random() < 0.25:  # small fork
                fa = a + rng.choice([-1, 1]) * rng.uniform(0.6, 1.1)
                fx, fy = nx + np.cos(fa) * 0.06, ny + np.sin(fa) * 0.06
                sx2, sy2 = fx - nx, fy - ny
                tt2 = np.clip(((x - nx) * sx2 + (y - ny) * sy2) / (sx2 * sx2 + sy2 * sy2), 0, 1)
                d2 = np.hypot(x - (nx + tt2 * sx2), y - (ny + tt2 * sy2))
                bolts = np.maximum(bolts, gauss(d2, 0, 0.007) * fade * 0.7)
            px, py = nx, ny
    flare = (np.exp(-np.abs(y) / 0.012) * np.exp(-np.abs(x) / 0.45)
             + np.exp(-np.abs(x) / 0.012) * np.exp(-np.abs(y) / 0.45)) * 0.45
    i = 1.6 * np.exp(-r / 0.08) + 0.8 * np.exp(-r / 0.18) + 0.3 * np.exp(-r / 0.4) + bolts * 0.9 + flare
    i = i * smoothstep(1.0, 0.78, r)
    hue = ramp(r - 0.3 * bolts * r, [(0.0, (1, 1, 1)), (0.1, (0.75, 0.98, 1.0)), (0.3, (0.4, 0.88, 1.0)),
                                     (0.6, (0.5, 0.55, 1.0)), (1.0, (0.65, 0.35, 1.0))])
    e = hue * i[..., None]
    return border_clear(emission_to_image(e, hue))


def rock_dust():
    s = 128
    x, y, r, th = centred(s)
    n = fbm(x * 3 + 3, y * 3 + 3, 64, 64, 131, octaves=5)
    edge = 0.62 + 0.3 * (fbm(th * 10, np.full_like(th, 0.5), 10, 2, 133, octaves=3) - 0.5) * 2
    lumps = fbm(x * 5 + 7, y * 5 + 7, 64, 64, 137, octaves=3)
    dens = smoothstep(edge + 0.18, edge - 0.25, r + (lumps - 0.5) * 0.35)
    dens = dens * (0.55 + 0.6 * n)
    alpha = np.clip(dens, 0, 0.92) * smoothstep(0.98, 0.85, r)
    light = np.clip(0.5 - (x + y) * 0.35 + (n - 0.5) * 0.8, 0, 1)  # lit from the top-left
    hue = ramp(light, [(0.0, (0.3, 0.27, 0.24)), (0.5, (0.5, 0.45, 0.39)), (1.0, (0.7, 0.64, 0.56))])
    return border_clear(to_image(hue, alpha))


EFFECTS = {
    "plasma": plasma, "plasma_trail": plasma_trail, "accretion_disk": accretion_disk, "lensing_ring": lensing_ring,
    "portal_vortex": portal_vortex, "alien_glow": alien_glow, "alien_beam": alien_beam, "meteor_fire": meteor_fire,
    "rock_dust": rock_dust, "warhead_trail": warhead_trail, "jupiter_ring": jupiter_ring, "energy_core": energy_core,
}
ALPHA_BLENDED = {"portal_vortex", "rock_dust", "jupiter_ring"}
TILES_V = {"plasma_trail", "alien_beam", "meteor_fire", "warhead_trail"}
TILES_U = {"jupiter_ring"}


# ======================================================================================================================
# Previews
# ======================================================================================================================
def additive_on(img, bg):
    """Composite like BombRenderTypes.glow: dst + rgb * alpha."""
    a = np.asarray(img, dtype=float) / 255.0
    b = np.asarray(bg.convert("RGB"), dtype=float) / 255.0
    out = np.clip(b + a[..., :3] * a[..., 3:4], 0, 1)
    return Image.fromarray(np.round(out * 255).astype(np.uint8), "RGB")


def blended_on(img, bg):
    a = np.asarray(img, dtype=float) / 255.0
    b = np.asarray(bg.convert("RGB"), dtype=float) / 255.0
    out = b * (1 - a[..., 3:4]) + a[..., :3] * a[..., 3:4]
    return Image.fromarray(np.round(out * 255).astype(np.uint8), "RGB")


def sky_bg(w, h):
    """Dusk-sky gradient (alpha-blended effects are judged on it)."""
    t = np.linspace(0, 1, h)[:, None]
    top, bot = np.array([0.16, 0.24, 0.42]), np.array([0.55, 0.62, 0.75])
    col = top + (bot - top) * t
    arr = np.repeat(col[:, None, :], w, axis=1).reshape(h, w, 3)
    return Image.fromarray(np.round(arr * 255).astype(np.uint8), "RGB")


def effect_tile(name, img, scale):
    """Preview tile: tiling textures repeated twice along their tiling axis, on black (additive) or sky (blended)."""
    if name in TILES_V:
        t = Image.new("RGBA", (img.width, img.height * 2))
        t.paste(img, (0, 0))
        t.paste(img, (0, img.height))
        img = t
    elif name in TILES_U:
        t = Image.new("RGBA", (img.width * 2, img.height))
        t.paste(img, (0, 0))
        t.paste(img, (img.width, 0))
        img = t
    img = img.resize((img.width * scale, img.height * scale), Image.BILINEAR)
    if name == "jupiter_ring":
        return blended_on(img, Image.new("RGB", img.size, (2, 3, 8)))
    if name in ALPHA_BLENDED:
        return blended_on(img, sky_bg(img.width, img.height))
    return additive_on(img, Image.new("RGB", img.size, (0, 0, 0)))


def build_sheet(icons_imgs, fx_imgs):
    from PIL import ImageDraw
    pad, label_h = 12, 14
    # row 1: icons x8 on the inventory grey, row 2: icons x2 on a dark slot (hotbar size check)
    icon_tiles = [im.resize((128, 128), Image.NEAREST) for im in icons_imgs.values()]
    fx_tiles = [(n, effect_tile(n, im, 2 if max(im.size) >= 128 else 4)) for n, im in fx_imgs.items()]
    col_w = 128 + pad
    width = max(pad + len(icon_tiles) * col_w, 1400)
    rows, cur, x = [], [], pad
    for n, t in fx_tiles:
        if x + t.width + pad > width:
            rows.append(cur)
            cur, x = [], pad
        cur.append((n, t))
        x += t.width + pad
    rows.append(cur)
    fx_h = sum(max(t.height for _, t in row) + label_h + pad for row in rows)
    height = pad + 128 + label_h + pad + 40 + pad + fx_h + pad
    sheet = Image.new("RGB", (width, height), (40, 42, 48))
    d = ImageDraw.Draw(sheet)
    x = pad
    for (name, im), t in zip(icons_imgs.items(), icon_tiles):
        sheet.paste((139, 139, 139), (x, pad, x + 128, pad + 128))
        sheet.paste(t, (x, pad), t)
        d.text((x, pad + 128 + 2), name, fill=(230, 230, 230))
        x += col_w
    y = pad + 128 + label_h + pad
    x = pad
    for im in icons_imgs.values():  # 2x on hotbar-like dark slots
        sheet.paste((60, 60, 60), (x, y, x + 40, y + 40))
        small = im.resize((32, 32), Image.NEAREST)
        sheet.paste(small, (x + 4, y + 4), small)
        x += 48
    y += 40 + pad
    for row in rows:
        x = pad
        rh = max(t.height for _, t in row)
        for n, t in row:
            sheet.paste(t, (x, y))
            d.text((x, y + t.height + 1), n + (" (blend)" if n in ALPHA_BLENDED else ""), fill=(230, 230, 230))
            x += t.width + pad
        y += rh + label_h + pad
    return sheet


def main(argv):
    prev_dir = None
    if "--previews" in argv:
        prev_dir = argv[argv.index("--previews") + 1]
        os.makedirs(prev_dir, exist_ok=True)
    os.makedirs(ITEM_OUT, exist_ok=True)
    os.makedirs(FX_OUT, exist_ok=True)
    icon_imgs = {}
    for name, fn in ICONS.items():
        img = render_icon(fn())
        img.save(os.path.join(ITEM_OUT, name + ".png"))
        icon_imgs[name] = img
    fx_imgs = {}
    for name, fn in EFFECTS.items():
        img = fn()
        w, h = img.size
        assert w & (w - 1) == 0 and h & (h - 1) == 0, (name, img.size)
        img.save(os.path.join(FX_OUT, name + ".png"))
        fx_imgs[name] = img
    os.makedirs(os.path.dirname(SHEET), exist_ok=True)
    sheet = build_sheet(icon_imgs, fx_imgs)
    sheet.save(SHEET)
    if prev_dir:
        for name, img in icon_imgs.items():
            big = Image.new("RGBA", (128, 128), (139, 139, 139, 255))
            up = img.resize((128, 128), Image.NEAREST)
            big.alpha_composite(up)
            big.save(os.path.join(prev_dir, "icon_" + name + ".png"))
        for name, img in fx_imgs.items():
            effect_tile(name, img, 4 if max(img.size) <= 64 else 2).save(os.path.join(prev_dir, "fx_" + name + ".png"))
    print(f"V5 textures: {len(icon_imgs)} icons -> {ITEM_OUT}, {len(fx_imgs)} effects -> {FX_OUT}, sheet -> {SHEET}")


if __name__ == "__main__":
    main(sys.argv[1:])
