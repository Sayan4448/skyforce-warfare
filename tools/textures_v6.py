"""SkyForce V6 textures: re-paints every entity atlas and every item icon with the V6 look.

Usage:
    python tools/textures_v6.py              -> entity + item textures + docs/previews/textures_v6.png
    python tools/textures_v6.py entity [id]  -> entity atlases only (optionally only these model ids)
    python tools/textures_v6.py items        -> item icons only

Entity atlases keep the exact UV layout of tools/textures/paint.py (same packer, same specs), so the
geometry exported by Blender stays valid. After editing a spec in tools/blender/specs, re-run this script
(not paint.py alone) to get the V6 painters. What V6 adds on top of the V1-V5 painters:
  - per-vehicle palettes: faucon light grey + blue, gerfaut 2-tone splinter grey, marteau green/brown camo,
    corbeau charcoal with a sheen band, frelon olive, rhino/hydre woodland, taureau/mule desert;
  - a baked top light on every skin face (up faces +12 %, down faces -15 %, vertical gradient on the sides,
    1 px highlight on the top rim) and a 1 px panel-line grid with a highlight texel and rivet dots;
  - exhaust soot around the nozzles, nav lights (red left/+x, green right/-x, white tail) on aircraft;
  - cockpit MFDs: bezel with push buttons around dark green screens with green symbology.
Item icons: rebuilt from tools/textures/icons.py and tools/textures_v5.py, then each remote gets its own
screen colour and each special bomb a 2-texel band in its BombType colour.
"""
import colorsys
import math
import os
import sys

import numpy as np
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.dirname(HERE)
sys.path[:0] = [HERE, os.path.join(HERE, "textures"), os.path.join(HERE, "blender")]

import paint  # noqa: E402
import materials as M  # noqa: E402
from materials import hx, pick, grain, bevel, panel, fbm, rnd  # noqa: E402

TEX = os.path.join(REPO, "src", "main", "resources", "assets", "skyforce", "textures")
SHEET = os.path.join(REPO, "docs", "previews", "textures_v6.png")
if "space_v5" not in paint.SPEC_MODULES:
    paint.SPEC_MODULES.append("space_v5")

AIRCRAFT = {"faucon", "gerfaut", "marteau", "corbeau", "frelon"}

# ---------------------------------------------------------------------------------------------------------------
# palettes
# ---------------------------------------------------------------------------------------------------------------
M.RAMPS.update({k: [hx(c) for c in v] for k, v in {
    "falcon_grey": ["5d656d", "7a838c", "979fa8", "aeb6be", "c4cbd2", "d9dfe4"],
    "falcon_blue": ["24364f", "2f4766", "3b587c", "4a6b92", "5c7fa6", "7194b9"],
    "falcon_belly": ["848d96", "9ea7b0", "b4bcc4", "c7ced5", "d7dde2", "e6eaee"],
    "splinter_a": ["4c5560", "636d78", "7b8590", "8f99a4", "a5aeb8", "bbc3cb"],
    "splinter_b": ["2f363e", "3d454e", "4c555f", "5b6570", "6b7581", "7c8692"],
    "woodland_black": ["101210", "171a16", "1f231d", "282d25", "32382e", "3d4438"],
}.items()})

PALETTE = {  # mat -> params merged over the spec's own mat_params
    "faucon": {"jet": {"light": "falcon_grey", "dark": "falcon_blue", "belly": "falcon_belly", "camo_cut": 0.57,
                       "camo_scale": 30.0}},
    "gerfaut": {"jet": {"light": "splinter_a", "dark": "splinter_b", "pattern": "splinter"}},
    "marteau": {"camo3": {"tones": ("lizard_green", "brown", "olive_dark")}},
    "corbeau": {"stealth": {"sheen": True}},
    "frelon": {"jet": {"light": "olive", "dark": "olive_dark", "belly": "khaki"}},
    "rhino": {"army": {"scheme": "woodland"}},
    "hydre": {"army": {"scheme": "woodland"}},
    "mule": {"army": {"scheme": "desert", "tone": True}},
    "taureau": {"army": {"scheme": "desert"}},
}

# ---------------------------------------------------------------------------------------------------------------
# V6 painters (wrap the V1-V5 ones)
# ---------------------------------------------------------------------------------------------------------------
_orig = dict(M.PAINTERS)


def splinter(P, seed):
    """Angular 2-tone splinter camo: parity of 6 seeded half-planes (mostly across the planform)."""
    bits = 0
    for k in range(6):
        a = rnd(k, 1, 0, seed + 71) * math.pi
        off = (rnd(k, 2, 0, seed + 71) - 0.5) * 50
        bits += (math.cos(a) * P[0] + math.sin(a) * P[2] + 0.35 * (k % 3 - 1) * P[1] > off)
    return bits % 2 == 1


def jet6(ctx):
    p = ctx.params
    if p.get("pattern") != "splinter" or ctx.face == "down":
        return _orig["jet"](ctx)
    ramp = p.get("dark", "jet_dark") if splinter(ctx.P, ctx.seed) else p.get("light", "jet_light")
    return pick(ramp, 3 + grain(ctx, 0.16) + bevel(ctx) + panel(ctx, p.get("panels", [])))


def camo3_6(ctx):
    p = ctx.params
    tones = p.get("tones")
    if not tones:
        return _orig["camo3"](ctx)
    z = fbm(ctx.P, p.get("camo_scale", 18.0), ctx.seed + 13, 2)
    ramp = tones[0] if z > 0.56 else (tones[1] if z < 0.42 else tones[2])
    if M.wear(ctx, p.get("wear", 0.12)):
        return pick("bare", 3 + grain(ctx, 0.4, 2))
    return pick(ramp, 3 + grain(ctx, 0.18) + bevel(ctx) + panel(ctx, p.get("panels", [])))


def stealth6(ctx):
    col = _orig["stealth"](ctx)
    if ctx.params.get("sheen") and ctx.face == "up":
        s = (ctx.P[2] + 0.6 * ctx.P[0]) % 36.0
        if s < 4.0:
            return mul(col, 1.18 if 1.0 < s < 3.0 else 1.09)
    return col


def army6(ctx):
    p = ctx.params
    if p.get("scheme") != "woodland":
        return _orig["army"](ctx)
    q = dict(p)
    q.pop("scheme")
    q["camo"] = True
    ctx.params = q
    col = _orig["army"](ctx)
    ctx.params = p
    if fbm(ctx.P, 11.0, ctx.seed + 23, 2) > 0.7 and not M.wear(ctx, p.get("wear", 0.3)):
        return pick("woodland_black", 3 + grain(ctx, 0.2) + bevel(ctx))
    return col


GREEN_BG, GREEN_BG2 = hx("0a2414"), hx("0c2a17")
GREEN_DIM, GREEN, GREEN_HI = hx("1f7a3a"), hx("4fe070"), hx("c2ffd0")


def mfd(kind, x, y, n):
    """n x n monochrome green MFD page (x, y = 0 at the top-left)."""
    c = (n - 1) / 2
    if kind == "radar":
        dx, dy = x - c, (n - 1) - y
        r = math.hypot(dx, dy)
        if x == round(c) and y == n - 1:
            return GREEN_HI
        if abs(r - (n - 1) * 0.55) < 0.5 or abs(r - (n - 1) * 0.95) < 0.5:
            return GREEN_DIM
        if abs(dx - dy * 0.45) < 0.5 and dy > 0:
            return GREEN
        if (x, y) == (max(0, round(c) - 1), max(0, round(n * 0.3))):
            return hx("ffb02e")  # amber contact
    else:  # attitude: horizon, pitch ladder ticks, boresight
        hy = round(c)
        if y == hy and (x <= c - 1.5 or x >= c + 1.5):
            return GREEN
        if abs(x - c) < 1.1 and abs(y - c) < 0.6:
            return GREEN_HI
        if y in (hy - 2, hy + 2) and 1 <= x <= n - 2 and abs(x - c) > 1 and x % 2 == 0:
            return GREEN_DIM
        if y == 0 and x % 3 == 1:
            return GREEN_DIM  # heading scale
    return GREEN_BG if y % 2 else GREEN_BG2


def instruments6(ctx):
    w, h, i, j = ctx.w, ctx.h, ctx.i, ctx.j
    if 0 < i < w - 1 and 0 < j < h - 1:
        n = max(3, min(h - 4, (w - 5) // 3))
        y0 = 2
        for x0, kind in ((1, ctx.params.get("left", "radar")), (w - 1 - n, ctx.params.get("right", "attitude"))):
            if x0 - 1 <= i <= x0 + n and y0 - 1 <= j <= y0 + n:
                if i in (x0 - 1, x0 + n):  # side bezel: push buttons every other texel
                    return hx("b9c0c7") if y0 <= j < y0 + n and (j - y0) % 2 == 0 else pick("gunmetal", 1)
                if j in (y0 - 1, y0 + n):
                    return pick("gunmetal", 3 if j == y0 - 1 else 0)
                return mfd(kind, i - x0, j - y0, n)
    return _orig["instruments"](ctx)


M.PAINTERS.update({"jet": jet6, "camo3": camo3_6, "stealth": stealth6, "army": army6,
                   "instruments": instruments6})

# ---------------------------------------------------------------------------------------------------------------
# baked lighting / panel lines / soot / nav lights (post-pass on skin materials)
# ---------------------------------------------------------------------------------------------------------------
SKIN = {"jet", "army", "camo3", "stealth", "casing", "olive_plain", "white", "panelled", "alien_hull",
        "heatshield", "metal", "gunmetal", "steel", "metal_dark", "sand_plain", "lizard_plain", "stealth_plain",
        "ceramic", "rock"}
BIG = {"jet", "army", "camo3", "stealth", "panelled", "alien_hull"}
EXHAUST = {"nozzle", "flame"}
G = {}  # per-model context, filled by prepare()


def mul(col, f):
    return (min(255, int(col[0] * f)), min(255, int(col[1] * f)), min(255, int(col[2] * f)), col[3])


def prepare(model):
    model.apply_scale()
    els = model.elems()
    G.clear()
    G["id"] = model.id
    G["nozzles"] = [e.center() for e in els if e.mat in EXHAUST]
    if model.id in AIRCRAFT:
        skin = [e for e in els if e.mat in BIG]
        if skin:
            G["xmax"] = max(e.bounds()[1][0] for e in skin)
            G["xmin"] = min(e.bounds()[0][0] for e in skin)
            fin = max(skin, key=lambda e: e.bounds()[1][1])
            G["fin"] = fin.bounds()


def shade(mat, painter):
    def f(ctx):
        col = painter(ctx)
        if col[3] < 250:
            return col
        P, N = ctx.P, ctx.N
        lo, hi = ctx.elem_bounds
        k = 1.0
        if N[1] > 0.9:
            k = 1.12
        elif N[1] < -0.9:
            k = 0.85
        elif hi[1] - lo[1] >= 3:
            t = (P[1] - lo[1]) / (hi[1] - lo[1])
            k = 0.9 + 0.16 * t + (0.08 if P[1] > hi[1] - 1 else 0.0)
        if mat in BIG and ctx.w >= 6 and ctx.h >= 6 and M.edge_dist(ctx) > 0:
            for ax, sp in ((0, 9), (2, 11), (1, 7)):
                if abs(N[ax]) > 0.9:
                    continue
                v = math.floor(P[ax] + 3) % sp
                if v == 0:
                    k *= 0.78
                elif v == 1:
                    k *= 1.07
                elif v == sp - 2:
                    others = [a for a in range(3) if a != ax and abs(N[a]) < 0.9]
                    if others and math.floor(P[others[0]]) % 3 == 1:
                        k *= 0.86  # rivet
        for c in G.get("nozzles", ()):
            d = math.dist(P, c)
            if d < 8.0:
                k *= 1.0 - 0.5 * (1.0 - d / 8.0) * (0.6 + 0.4 * rnd(math.floor(P[0]), math.floor(P[1]), math.floor(P[2]), 9))
        col = mul(col, k)
        if mat in BIG and "xmax" in G and N[1] > -0.9:
            ex = 0.8
            if P[0] >= G["xmax"] - ex:
                return hx("ff3b30")
            if P[0] <= G["xmin"] + ex:
                return hx("3cff6a")
            flo, fhi = G["fin"]
            if P[1] >= fhi[1] - 1.0 and P[2] <= flo[2] + 1.5:
                return hx("f4f8ff")
        return col
    return f


def build_entities(only=()):
    M.PAINTERS.update({m: shade(m, M.PAINTERS[m]) for m in SKIN if m in M.PAINTERS})
    out = {}
    for model in paint.load_models(set(only)):
        for mat, extra in PALETTE.get(model.id, {}).items():
            model.mat_params[mat] = dict(model.mat_params.get(mat, {}), **extra)
        prepare(model)
        img, layout = paint.build_model(model)
        path = os.path.join(TEX, "entity", model.id + ".png")
        if os.path.exists(path) and Image.open(path).size != img.size:
            print(f"  ! {model.id}: atlas size changed {Image.open(path).size} -> {img.size}"
                  " (spec edited: re-export the model with Blender too)")
        img.save(path)
        out[model.id] = img
    print(f"V6 entity atlases: {len(out)}")
    return out


# ---------------------------------------------------------------------------------------------------------------
# item icons
# ---------------------------------------------------------------------------------------------------------------
SCREEN_HUE = {"airstrike_remote": 0.11, "missile_remote": 0.0, "strike_remote": None, "orbital_remote": None}
BOMB_BAND = {  # BombType colours (bombs/BombType.java)
    "nuke_bomb": "ffd23c", "napalm_bomb": "ff7a1e", "thermobaric_bomb": "ffb050", "bunker_buster": "c8a070",
    "titan_bomb": "ff9040", "emp_bomb": "60c8ff", "singularity_bomb": "c080ff", "cryo_bomb": "a0f0ff",
    "tesla_bomb": "80b0ff", "seismic_bomb": "b08850", "smoke_bomb": "b0b0b0", "shrapnel_bomb": "e0e0e0",
}


def recolor_screen(a, hue):
    """Rotates the saturated bright green screen pixels of a remote icon to `hue` (keeps value/saturation)."""
    for y in range(16):
        for x in range(16):
            r, g, b, al = (int(v) for v in a[y, x])
            if al < 200:
                continue
            h, s, v = colorsys.rgb_to_hsv(r / 255, g / 255, b / 255)
            if 0.22 < h < 0.45 and s > 0.45 and v > 0.3:
                nr, ng, nb = colorsys.hsv_to_rgb(hue, s, v)
                a[y, x, :3] = (int(nr * 255), int(ng * 255), int(nb * 255))


def bomb_band(a, colour):
    """2-texel ring across the diagonal body (axis bottom-left -> top-right) at 40 % from the tail."""
    op = a[:, :, 3] > 200
    inner = op.copy()
    inner[1:-1, 1:-1] &= op[:-2, 1:-1] & op[2:, 1:-1] & op[1:-1, :-2] & op[1:-1, 2:]
    inner[0, :] = inner[-1, :] = inner[:, 0] = inner[:, -1] = False
    ys, xs = np.nonzero(inner)
    if len(xs) == 0:
        return
    p = xs - ys
    k = int(p.min() + 0.42 * (p.max() - p.min()))
    lum = a[ys, xs, :3].mean(axis=1)
    ref = max(1.0, float(np.median(lum)))
    base = np.array(hx(colour)[:3], dtype=float)
    for x, y, l in zip(xs, ys, lum):
        if k <= x - y <= k + 1:
            a[y, x, :3] = np.clip(base * (0.65 + 0.45 * l / ref), 0, 255).astype(np.uint8)


def build_items():
    import icons
    import textures_v5
    imgs = {n: icons.render(fn()) for n, fn in icons.ICONS.items()}
    imgs.update({n: textures_v5.render_icon(fn()) for n, fn in textures_v5.ICONS.items()})
    for name, img in imgs.items():
        a = np.array(img.convert("RGBA"))
        if SCREEN_HUE.get(name) is not None:
            recolor_screen(a, SCREEN_HUE[name])
        if name in BOMB_BAND:
            bomb_band(a, BOMB_BAND[name])
        img = Image.fromarray(a, "RGBA")
        img.save(os.path.join(TEX, "item", name + ".png"))
        imgs[name] = img
    print(f"V6 item icons: {len(imgs)}")
    return imgs


# ---------------------------------------------------------------------------------------------------------------
# preview sheet: icons x8 on top, the 5 aircraft atlases x1 below
# ---------------------------------------------------------------------------------------------------------------
def build_sheet(items, ents):
    names = sorted(items)
    cols, cell = 10, 136
    rows = (len(names) + cols - 1) // cols
    show = [ents[k] for k in ("faucon", "gerfaut", "marteau", "corbeau", "frelon", "rhino") if k in ents]
    h = rows * cell + (sum(i.size[1] for i in show[::2]) + 8 * len(show) if show else 0)
    sheet = Image.new("RGBA", (cols * cell, h), (58, 62, 68, 255))
    for k, n in enumerate(names):
        sheet.alpha_composite(items[n].resize((128, 128), Image.NEAREST), ((k % cols) * cell + 4, (k // cols) * cell + 4))
    y = rows * cell
    for k in range(0, len(show), 2):
        for j, im in enumerate(show[k:k + 2]):
            sheet.alpha_composite(im, (j * 680, y))
        y += show[k].size[1] + 8
    os.makedirs(os.path.dirname(SHEET), exist_ok=True)
    sheet.save(SHEET)
    print("sheet ->", SHEET)


def main(argv):
    what = argv[0] if argv else "all"
    items = build_items() if what in ("all", "items") else {}
    ents = build_entities(argv[1:] if what == "entity" else ()) if what in ("all", "entity") else {}
    if what == "all":
        build_sheet(items, ents)


if __name__ == "__main__":
    main(sys.argv[1:])
