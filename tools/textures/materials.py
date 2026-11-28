"""Pixel-art material painters. Each painter maps a face pixel context to an RGBA tuple.

Style: Minecraft-like 4-6 tone ramps per material, per-pixel grain, 1 px bevel (light top-left,
shadow bottom-right), world-space camo so patches flow across faces, panel lines and rivets.
"""
import math


def hx(s, a=255):
    s = s.lstrip("#")
    return (int(s[0:2], 16), int(s[2:4], 16), int(s[4:6], 16), a)


# Ramps go dark -> light. "base" index is chosen by each painter.
RAMPS = {k: [hx(c) for c in v] for k, v in {
    # jet two-tone air-superiority grey
    "jet_light": ["4f5862", "6b7580", "86909b", "9ca6b0", "b3bcc5", "c9d0d7"],
    "jet_dark": ["3b434c", "4f5862", "636d78", "76818c", "8a949f", "9ea8b2"],
    "jet_belly": ["7b858f", "959fa9", "aab3bc", "bcc4cc", "ccd3d9", "dde2e7"],
    "gunmetal": ["1d2024", "2a2e33", "383d43", "474d54", "5a6169", "6e7680"],
    "metal": ["4a4f55", "5f656c", "767c84", "8d939a", "a6acb2", "c1c6cb"],
    "steel": ["55595e", "6d7277", "868b90", "9ea3a8", "b8bcc0", "d2d5d8"],
    "frame": ["15181b", "1f2327", "2b3035", "383e44", "464c53", "555c63"],
    # olive drab family (tank / jeep)
    "olive": ["2f3a1c", "3e4b25", "4d5c2e", "5d6e38", "6e8043", "82944f"],
    "olive_dark": ["262e16", "323d1e", "3e4b25", "4a5a2c", "586a35", "687b3f"],
    "brown": ["3a2a17", "4b371f", "5d4628", "6f5532", "82663d", "967848"],
    "khaki": ["5e5638", "746b46", "8a8055", "9f9564", "b3a975", "c6bd88"],
    "bare": ["5c5d5a", "777873", "92938d", "aaaaa4", "c0bfb8", "d4d3cc"],
    "rubber": ["0f1011", "17181a", "1f2023", "27292c", "313337", "3c3f43"],
    "track": ["121314", "1c1d1f", "2a2c2f", "3a3c40", "4d5055", "63666b"],
    "rust": ["3b2318", "53311f", "6b4128", "82522f", "985f36", "ad6e3e"],
    "canvas": ["3c3322", "4d422d", "5f5238", "716244", "837351", "96855e"],
    "white": ["8e918f", "aeb1ae", "c8cac6", "dcded9", "eceee9", "f8f9f5"],
    "red": ["5a1212", "761a18", "92231f", "ad2f26", "c63f2f", "dc5a40"],
    "orange": ["7a300a", "9a420f", "ba5714", "d86f1c", "ef8a2a", "ffa845"],
    "yellow": ["6e5410", "8c6c14", "aa871a", "c8a222", "e0bb33", "f2d45a"],
    "brass": ["5a4214", "76581c", "936f25", "b08a31", "c9a442", "e0c062"],
    "navy": ["0d1a33", "142446", "1c2f59", "263c6e", "334c84", "435e99"],
    "teal": ["0d3b3b", "125050", "176666", "1d7d7d", "269595", "33adad"],
    "gold": ["5a3d08", "7a560c", "9c7212", "bd8f1c", "d9ad2c", "f0cb50"],
    "solar": ["0a1430", "10204a", "172e66", "1f3e82", "2a529e", "3a6abb"],
    "screen_green": ["06200e", "0a3317", "0f4a22", "15652f", "1f8540", "2fa855"],
    # V2: bluish two-tone air superiority grey (Gerfaut)
    "eagle_light": ["56616d", "707c88", "8a96a2", "a0abb6", "b6c0ca", "cbd3db"],
    "eagle_dark": ["38424e", "4a5562", "5c6875", "6e7b88", "818e9b", "95a1ad"],
    # V2: three-tone wraparound ground-attack camo (Marteau)
    "lizard_green": ["1f2e20", "2a3d2b", "354c36", "415b41", "4e6b4d", "5c7b5a"],
    "lizard_green2": ["34452a", "405434", "4c633d", "597347", "668351", "74935c"],
    "lizard_grey": ["2f3337", "3b4045", "484d53", "565c62", "646a71", "737a81"],
    # V2: radar-absorbent charcoal (Corbeau)
    "stealth": ["23272c", "2b3035", "34393f", "3d434a", "474e56", "525a63"],
    # V2: desert scheme (Taureau)
    "sand": ["6b5a3a", "837047", "9b8655", "b19b64", "c5af75", "d6c289"],
    "copper": ["4a2412", "66321a", "824222", "9c5530", "b66a3e", "cc8252"],
    "beacon": ["5a0606", "8a0c0c", "c01414", "ea2a20", "ff6448", "ffb49a"],
    # V3: cockpit interior grey, Frelon two-tone grey-green, rotor blades
    "cockpit": ["1d2125", "262b30", "30363c", "3b4248", "474f56", "555d65"],
    "hornet_light": ["3f4636", "4f5743", "5f6850", "6f795e", "7f8a6c", "909b7b"],
    "hornet_dark": ["262b22", "30362b", "3a4134", "454d3d", "515a47", "5d6752"],
    "hornet_belly": ["4a5048", "5b6258", "6c7369", "7d847a", "8e958b", "a0a69d"],
}.items()}


# ---------------------------------------------------------------------------
# deterministic hash / noise
# ---------------------------------------------------------------------------
def ihash(*vals):
    h = 0x811C9DC5
    for v in vals:
        h ^= (int(v) & 0xFFFFFFFF)
        h = (h * 0x01000193) & 0xFFFFFFFF
        h ^= h >> 13
        h = (h * 0x5BD1E995) & 0xFFFFFFFF
        h ^= h >> 15
    return h


def rnd(*vals):
    return ihash(*vals) / 4294967296.0


def _lattice(ix, iy, iz, seed):
    return rnd(ix, iy, iz, seed)


def noise3(x, y, z, seed):
    ix, iy, iz = math.floor(x), math.floor(y), math.floor(z)
    fx, fy, fz = x - ix, y - iy, z - iz
    fx, fy, fz = fx * fx * (3 - 2 * fx), fy * fy * (3 - 2 * fy), fz * fz * (3 - 2 * fz)
    acc = 0.0
    for dx in (0, 1):
        for dy in (0, 1):
            for dz in (0, 1):
                w = (fx if dx else 1 - fx) * (fy if dy else 1 - fy) * (fz if dz else 1 - fz)
                acc += w * _lattice(ix + dx, iy + dy, iz + dz, seed)
    return acc


def fbm(p, scale, seed, octaves=2):
    x, y, z = p
    total, amp, norm = 0.0, 1.0, 0.0
    for o in range(octaves):
        total += amp * noise3(x / scale, y / scale, z / scale, seed + o * 101)
        norm += amp
        amp *= 0.5
        scale *= 0.5
    return total / norm


# ---------------------------------------------------------------------------
# shared helpers
# ---------------------------------------------------------------------------
def pick(ramp, idx, a=255):
    r = RAMPS[ramp]
    c = r[max(0, min(len(r) - 1, idx))]
    return c if a == 255 else (c[0], c[1], c[2], a)


def grain(ctx, amount=0.3, salt=0):
    """-1, 0 or +1 tone step from per-texel noise."""
    h = rnd(math.floor(ctx.P[0] * 1.0), math.floor(ctx.P[1] * 1.0), math.floor(ctx.P[2] * 1.0),
            ctx.seed + salt, ctx.fid)
    if h < amount / 2:
        return -1
    if h > 1 - amount / 2:
        return 1
    return 0


def bevel(ctx):
    """+1 on the top-left rim of the face polygon, -1 on the bottom-right rim, else 0."""
    if ctx.w < 3 or ctx.h < 3:
        return 0
    return ctx.eb if ctx.ed < 1.0 else 0


def edge_dist(ctx):
    """Whole pixels between this texel and the face polygon's border (0 = on the rim)."""
    return int(max(0.0, ctx.ed))


AX = {"x": 0, "y": 1, "z": 2}


def panel(ctx, panels):
    """Returns -2 on a panel seam, -1 on a rivet, else 0. panels: [(axis, spacing, offset), ...]."""
    for ax, spacing, off in panels:
        k = AX[ax]
        if abs(ctx.N[k]) > 0.9:  # seam plane parallel to this face: skip
            continue
        v = ctx.P[k] - off
        if math.floor(v) % spacing == 0:
            return -2
        if math.floor(v) % spacing == 2:
            # rivets one pixel off the seam, every 3 px along the other in-plane axis
            other = [a for a in range(3) if a != k and abs(ctx.N[a]) < 0.9]
            if other and math.floor(ctx.P[other[0]]) % 3 == 0:
                return -1
    return 0


def wear(ctx, amount=0.35):
    """Chipped paint near face edges: returns True where bare metal shows."""
    d = edge_dist(ctx)
    if d > 0 or ctx.w < 6 or ctx.h < 6:
        return False
    return rnd(math.floor(ctx.P[0]), math.floor(ctx.P[1]), math.floor(ctx.P[2]), ctx.seed + 77) < amount


def simple(ramp, base, gr=0.3, bev=True, panels=None):
    def f(ctx):
        idx = base + grain(ctx, gr) + (bevel(ctx) if bev else 0)
        if panels:
            idx += panel(ctx, panels)
        return pick(ramp, idx)
    return f


# ---------------------------------------------------------------------------
# painters
# ---------------------------------------------------------------------------
def jet(ctx):
    p = ctx.params
    if ctx.face == "down":
        ramp, base = p.get("belly", "jet_belly"), 2
    else:
        z = fbm(ctx.P, p.get("camo_scale", 22.0), ctx.seed, 2)
        ramp, base = (p.get("dark", "jet_dark"), 3) if z > p.get("camo_cut", 0.56) else (p.get("light", "jet_light"), 3)
    idx = base + grain(ctx, 0.16) + bevel(ctx) + panel(ctx, p.get("panels", []))
    return pick(ramp, idx)


def army(ctx):
    """Olive paint with optional 3-tone camo, edge wear and dirt near the ground."""
    p = ctx.params
    desert = p.get("scheme") == "desert"
    ramp, base = ("sand", 3) if desert else ("olive", 3)
    if p.get("camo"):
        z = fbm(ctx.P, p.get("camo_scale", 20.0), ctx.seed + 5, 2)
        if z > 0.67:
            ramp, base = ("brown", 3) if desert else ("olive_dark", 2)
        elif z < 0.33:
            ramp, base = ("olive", 3) if desert else ("brown", 3)
    elif p.get("tone"):
        z = fbm(ctx.P, 30.0, ctx.seed + 9, 1)
        base = 3 if z > 0.45 else 2
    idx = base + grain(ctx, 0.22) + bevel(ctx) + panel(ctx, p.get("panels", []))
    if wear(ctx, p.get("wear", 0.3)):
        return pick("bare", 2 + grain(ctx, 0.5, 3))
    y = ctx.P[1]
    if y < p.get("dirt_y", 6.0) and rnd(math.floor(ctx.P[0]), math.floor(y), math.floor(ctx.P[2]), 41) < 0.6:
        return pick("brown", 2 + grain(ctx, 0.5, 4))
    return pick(ramp, idx)


def glass(ctx):
    """Canopy glass: light cyan, darker toward the sill, diagonal glints. V3: mostly transparent (alpha ~0.2-0.4)
    because renderers draw glass_* elements translucent (the seated pilot shows through); with IA's default
    cutout it renders opaque. params frame=True adds a dark 1 px border (V1 style, frames are separate in V3)."""
    lo, hi = ctx.elem_bounds
    t = (ctx.P[1] - lo[1]) / max(1e-6, hi[1] - lo[1])
    if ctx.params.get("frame", False) and edge_dist(ctx) == 0 and ctx.w > 2 and ctx.h > 2:
        return pick("frame", 2 + grain(ctx, 0.2))
    cols = [hx("2a6f8c", 100), hx("3a88a6", 86), hx("57a6c2", 74), hx("7cc3da", 64), hx("a8dcec", 56)]
    idx = int(t * 4.99)
    g = (ctx.P[1] * 1.0 + ctx.P[2] * 0.8 + ctx.P[0] * 0.3) % 13.0
    if g < 1.4:
        return hx("eefcff", 150)
    if 3.0 < g < 3.9:
        return hx("c6eef8", 115)
    return cols[max(0, min(4, idx))]


def hud_glass(ctx):
    """HUD combiner: faint green glass with a bright reticle pixel in the middle."""
    cx, cy = (ctx.w - 1) / 2, (ctx.h - 1) / 2
    if abs(ctx.i - cx) < 0.6 and abs(ctx.j - cy) < 0.6:
        return hx("7dff9a", 230)
    if ctx.face in ("north", "south") and (abs(ctx.i - cx) < 0.6 or abs(ctx.j - cy) < 0.6) and ctx.w > 4:
        return hx("6fe88a", 150)
    return hx("8fe0b0", 70)


def blade(ctx):
    """Rotor blade: dark grey with a lighter leading strip, yellow/black tip bands (radius from the hub).
    params rotor_hub = (x, y, z) px, axis = rotation axis ("x" or "y"), tip = radius where the tip bands start."""
    p = ctx.params
    hx_, hy_, hz_ = p.get("rotor_hub", (0.0, 0.0, 0.0))
    if p.get("axis", "y") == "y":
        r = math.hypot(ctx.P[0] - hx_, ctx.P[2] - hz_)
    else:
        r = math.hypot(ctx.P[1] - hy_, ctx.P[2] - hz_)
    tip = p.get("tip", 1e9)
    if r >= tip:
        return pick("frame", 1) if (r - tip) % 6 < 1.5 else pick("yellow", 4 + grain(ctx, 0.2))
    return pick("gunmetal", 2 + grain(ctx, 0.2) + bevel(ctx))


def cockpit(ctx):
    """Cockpit interior: dark grey, faint seams every 8 px, 1 px bevel."""
    return pick("cockpit", 2 + grain(ctx, 0.25) + bevel(ctx) + (panel(ctx, [("z", 8, 3)]) // 2))


def console(ctx):
    """Side console / pedestal face: rows of small lit buttons and switches between dark separators."""
    if edge_dist(ctx) == 0:
        return pick("cockpit", 1)
    if ctx.j % 4 == 0:
        return pick("frame", 1)
    if ctx.i % 3 == 1 and ctx.j % 4 == 2:
        h = rnd(ctx.i, ctx.j, ctx.fid, ctx.seed)
        if h < 0.25:
            return hx("e8ecef")
        if h < 0.45:
            return hx("ffb02e")
        if h < 0.6:
            return hx("57e36b")
        return pick("gunmetal", 4)
    return pick("cockpit", 2 + grain(ctx, 0.2))


def _screen(kind, x, y, n):
    """Pixel of an n x n multifunction display (x, y inside, 0 = top-left)."""
    c = (n - 1) / 2
    if kind == "radar":  # green scope: own ship at the bottom, range arcs, a sweep line, one amber contact
        dx, dy = x - c, (n - 1) - y
        r = (dx * dx + dy * dy) ** 0.5
        if x == round(c) and y == n - 1:
            return hx("b8ffc6")
        if abs(r - (n - 1) * 0.55) < 0.5 or abs(r - (n - 1) * 0.95) < 0.5:
            return hx("1f8a3e")
        if abs(dx - dy * 0.45) < 0.5 and dy > 0:
            return hx("57e36b")
        if (x, y) == (max(0, round(c) - 1), max(0, round(n * 0.3))):
            return hx("ffb02e")
        return hx("06210f")
    # attitude: sky over ground, yellow aircraft symbol in the middle
    if abs(x - c) < 1.1 and abs(y - c) < 0.6:
        return hx("ffd447")
    if y < c:
        return hx("2f78c0") if (x + y) % 5 else hx("4b91d4")
    if y == round(c) + (0 if n % 2 else 1) and abs(x - c) >= 1.1:
        return hx("e8ecef")
    return hx("7a4b25") if (x * 3 + y) % 7 else hx("8e5a2f")


def instruments(ctx):
    """Instrument panel face (seen by the pilot): two multifunction displays, round dials between them,
    a warning-light strip on top and switches along the bottom. Adapts to the face size (~16 x 10 texels)."""
    w, h, i, j = ctx.w, ctx.h, ctx.i, ctx.j
    if i == 0 or j == 0 or i == w - 1 or j == h - 1:
        return pick("frame", 1)
    n = max(3, min(h - 4, (w - 5) // 3))  # screen size
    y0 = 2
    for x0, kind in ((1, ctx.params.get("left", "radar")), (w - 1 - n, ctx.params.get("right", "attitude"))):
        if x0 - 1 <= i <= x0 + n and y0 - 1 <= j <= y0 + n:
            if i in (x0 - 1, x0 + n) or j in (y0 - 1, y0 + n):
                return pick("gunmetal", 2)  # bezel
            return _screen(kind, i - x0, j - y0, n)
    if j == 1:  # warning strip
        k = (i * 7 + 3) % 5
        return [hx("ffb02e"), hx("2a2f35"), hx("57e36b"), hx("2a2f35"), hx("ff4a3a")][k]
    # dials: 3x3 gauges stacked between the screens
    gx0, gx1 = n + 2, w - 2 - n
    if gx1 - gx0 >= 2:
        gc = (gx0 + gx1 - 1) / 2
        for gy in range(y0, y0 + n + 1, 4):
            if abs(i - gc) <= 1.01 and gy <= j <= gy + 2:
                ci, cj = i - round(gc - 1), j - gy
                if (ci, cj) == (1, 1):
                    return hx("e8ecef")
                if (ci, cj) == (2, 0):
                    return hx("ff8a2a")  # needle tip
                return pick("frame", 0) if (ci + cj) % 2 else pick("gunmetal", 1)
    if j >= h - 2 and i % 2 == 1:
        return hx("c9ced3") if (i // 2) % 3 else hx("ffb02e")
    return pick("cockpit", 1 + grain(ctx, 0.2))


def intake(ctx):
    """Dark duct opening with a 1 px lip."""
    if edge_dist(ctx) == 0:
        return pick("metal", 3 + grain(ctx, 0.3))
    t = ctx.j / max(1, ctx.h - 1)
    return pick("gunmetal", 1 if t < 0.5 else 0) if (ctx.i + ctx.j) % 5 else pick("gunmetal", 2)


def bore(ctx):
    """Gun bore / tube mouth: dark circle in the middle of the face, steel rim."""
    cx, cy = (ctx.w - 1) / 2, (ctx.h - 1) / 2
    r = math.hypot(ctx.i - cx, ctx.j - cy) / max(1.0, min(ctx.w, ctx.h) / 2)
    if r < 0.62:
        return pick("frame", 0)
    return pick(ctx.params.get("rim", "steel"), 2 + bevel(ctx) + grain(ctx, 0.3))


def nozzle(ctx):
    """Heat-tinted titanium: bluish/bronze bands toward the exhaust end (min z)."""
    lo, hi = ctx.elem_bounds
    t = (hi[2] - ctx.P[2]) / max(1e-6, hi[2] - lo[2])
    if ctx.face == "north":
        return pick("steel", 2 + bevel(ctx) + grain(ctx, 0.3))
    band = int(t * 4)
    ramp = ["steel", "steel", "brass", "navy"][min(3, band)]
    base = {"steel": 3, "brass": 3, "navy": 4}[ramp]
    if math.floor(ctx.P[2]) % 3 == 0:
        base -= 1
    return pick(ramp, base + grain(ctx, 0.3) + bevel(ctx))


def soot(ctx):
    return pick("frame", 0 + (1 if grain(ctx, 0.3) > 0 else 0))


def glow(ctx):
    """Engine glow disc: radial white-yellow -> orange -> red, full alpha (rendered full-bright)."""
    cx, cy = (ctx.w - 1) / 2, (ctx.h - 1) / 2
    r = math.hypot(ctx.i - cx, ctx.j - cy) / max(1.0, min(ctx.w, ctx.h) / 2)
    stops = ["fff8d0", "ffe27a", "ffb23a", "ff7f1f", "e2501a"]
    return hx(stops[max(0, min(4, int(r * 4.2)))])


def flame(ctx):
    """Afterburner plume: blue core at the nozzle, white-yellow, orange, red tips; shock diamonds."""
    lo, hi = ctx.elem_bounds
    t = (hi[2] - ctx.P[2]) / max(1e-6, hi[2] - lo[2])  # 0 at nozzle, 1 at tip
    if ctx.face == "north":
        t = 1.0
    if ctx.face == "south":
        return hx("dff4ff")
    # radial falloff across the face
    if ctx.face in ("east", "west", "up", "down"):
        across = abs((ctx.j if ctx.face in ("east", "west") else ctx.i) - ((ctx.h if ctx.face in ("east", "west") else ctx.w) - 1) / 2)
        span = max(1.0, ((ctx.h if ctx.face in ("east", "west") else ctx.w)) / 2)
        r = across / span
    else:
        r = 0.0
    if t < 0.12:
        col = ["e9f7ff", "b8e2ff", "7cc4ff", "4f9cf5"][min(3, int(r * 4))]
    elif t < 0.45:
        col = ["fffbe0", "fff0a0", "ffd95a", "ffb13a"][min(3, int(r * 4))]
    elif t < 0.75:
        col = ["ffd04a", "ffaa2e", "ff8a22", "f26a1c"][min(3, int(r * 4))]
    else:
        col = ["ff8c26", "f2661c", "d94a16", "b83412"][min(3, int(r * 4))]
    # shock diamonds: brighter rings every 6 px along the plume
    if 0.12 < t < 0.8 and math.floor(hi[2] - ctx.P[2]) % 6 == 3 and r < 0.6:
        col = "fffef0"
    return hx(col)


def wheel(ctx):
    """Tyre with treads on the rolling faces and a rim/hub on the side faces (axis along X).
    Uses element-local coordinates so shared wheels paint identically."""
    p = ctx.params
    k = AX[p.get("axis", "x")]
    o1, o2 = [a for a in range(3) if a != k]
    c = p.get("center", ctx.elem_center)
    R = p.get("radius", 6.0)
    rim_ramp = p.get("rim", "olive")
    d1, d2 = ctx.P[o1] - c[o1], ctx.P[o2] - c[o2]
    if abs(ctx.N[k]) > 0.9:  # side face: hub, rim, bolts, sidewall
        r = math.hypot(d1, d2) / R
        if r < 0.16:
            return pick("frame", 2)
        if r < 0.56:
            sector = (math.atan2(d1, d2) + math.pi) / (2 * math.pi) * 5
            if 0.28 < r < 0.46 and abs(sector - round(sector)) < 0.14:
                return pick("frame", 3)
            lit = 1 if (d1 > 0) else 0
            return pick(rim_ramp, 3 + lit + grain(ctx, 0.2) - (1 if r > 0.5 else 0))
        if r < 0.64:
            return pick("rubber", 1)
        return pick("rubber", 3 + grain(ctx, 0.25) - (1 if r > 0.92 else 0))
    # rolling surface: lugs every 3 px of arc, chevron offset across the tread
    arc = math.atan2(d1, d2) * R
    lug = math.floor(arc + 0.6 * abs(ctx.P[k] - c[k])) % 3
    return pick("rubber", (4 if lug == 0 else 2) + grain(ctx, 0.15))


def track(ctx):
    """Track links along the loop path; frame k shifts the pattern by k px (forward = 0,1,2,3)."""
    p = ctx.params
    k = p.get("frame", 0)
    y0, y1 = p["y"]
    zb0, zb1 = p["zb"]  # bottom run
    zt0, zt1 = p["zt"]  # top run
    sl = math.hypot(y1 - y0, zt1 - zb1)
    top_len = zt1 - zt0
    y, z = ctx.P[1], ctx.P[2]
    face = ctx.face
    if face == "up":
        s = zt1 - z
    elif face == "north":
        s = top_len + (y1 - y) / max(1e-6, y1 - y0) * sl
    elif face == "down":
        s = top_len + sl + (z - zb0)
    elif face == "south":
        s = top_len + sl + (zb1 - zb0) + (y - y0) / max(1e-6, y1 - y0) * sl
    else:
        # side face: link bands near top and bottom, running gear in between
        band = 3
        if y > y1 - band:
            s = zt1 - z
            return _link(ctx, s, k, side=True)
        if y < y0 + band:
            s = top_len + sl + (z - zb0)
            return _link(ctx, s, k, side=True)
        return _running_gear(ctx, p)
    return _link(ctx, s, k)


def _link(ctx, s, k, side=False):
    m = math.floor(s - k) % 4
    if m == 0:
        return pick("track", 0)
    lateral = ctx.P[0] - ctx.elem_center[0]
    if not side and abs(lateral) < 1.0 and m == 2:
        return pick("steel", 2)  # guide horn
    base = {1: 4, 2: 3, 3: 2}[m]
    link = math.floor((s - k) / 4)  # rust and wear travel with their link
    if rnd(link, math.floor(ctx.P[0]), 9) < 0.05 and m != 1:
        return pick("rust", 3)
    return pick("track", base + (1 if rnd(link, 3) < 0.3 and m == 2 else 0))


def _running_gear(ctx, p):
    """Road wheels painted on the track's outer face (static)."""
    y, z = ctx.P[1], ctx.P[2]
    for wz, wy, wr in p.get("wheels", []):
        r = math.hypot(y - wy, z - wz)
        if r < wr:
            if r < wr * 0.22:
                return pick("frame", 3)
            if r < wr * 0.6:
                return pick(p.get("hub", "olive"), 3 + (1 if (y - wy) > 0 else 0) + grain(ctx, 0.2))
            return pick("rubber", 4 + (1 if (y - wy) > 0 and (z - wz) < 0 else 0))
    return pick("track", 0 + (1 if grain(ctx, 0.3) > 0 else 0))


def headlight(ctx):
    cx, cy = (ctx.w - 1) / 2, (ctx.h - 1) / 2
    r = math.hypot(ctx.i - cx, ctx.j - cy) / max(1.0, min(ctx.w, ctx.h) / 2)
    if r > 0.95:
        return pick("frame", 2)
    if ctx.i < cx and ctx.j < cy and r < 0.5:
        return hx("ffffff")
    return hx(["fff6c8", "f5e28c", "d9c25e"][min(2, int(r * 3))])


def taillight(ctx):
    if edge_dist(ctx) == 0:
        return pick("frame", 2)
    return pick("red", 4 + (1 if ctx.i == 1 and ctx.j == 1 else 0))


def grille(ctx):
    """Engine grille: horizontal slats."""
    if edge_dist(ctx) == 0:
        return pick(ctx.params.get("ramp", "olive"), 2)
    axis_v = ctx.j if ctx.params.get("dir", "h") == "h" else ctx.i
    return pick("frame", 3) if axis_v % 2 else pick("frame", 0)


def vent(ctx):
    """Rear deck louvres for the tank: slats across X."""
    if edge_dist(ctx) == 0:
        return army(ctx)
    return pick("olive_dark", 1) if math.floor(ctx.P[2]) % 2 else pick("frame", 1)


def seat(ctx):
    idx = 3 + grain(ctx, 0.3) + bevel(ctx)
    if ctx.face in ("east", "west", "north", "south") and ctx.j % 3 == 1:
        idx -= 1
    return pick("canvas", idx)


def tube(ctx):
    """Missile/bomb body paint chosen by params: ramp + band rings along Z."""
    p = ctx.params
    ramp, base = p.get("ramp", "white"), p.get("base", 3)
    for z0, z1, bramp in p.get("bands", []):
        if z0 <= ctx.P[2] < z1:
            ramp, base = bramp, 3
    idx = base + grain(ctx, 0.25) + bevel(ctx)
    if p.get("seam") and ctx.face in ("up", "down") and abs(ctx.P[0] - p.get("seam_x", 0.0)) < 0.5:
        idx -= 2  # clamshell split line of a dispenser
    return pick(ramp, idx)


def solar(ctx):
    if edge_dist(ctx) == 0:
        return pick("steel", 3)
    cell = (math.floor(ctx.P[0]) % 4 == 0) or (math.floor(ctx.P[2]) % 4 == 0)
    return pick("solar", 1 if cell else 3 + (1 if (ctx.i + ctx.j) % 7 == 0 else 0))


def gold(ctx):
    return pick("gold", 3 + grain(ctx, 0.5) + bevel(ctx) + (1 if rnd(math.floor(ctx.P[0] / 2), math.floor(ctx.P[1] / 2), math.floor(ctx.P[2] / 2), 3) > 0.7 else 0))


def lens(ctx):
    """Glowing sensor lens (satellite / remote)."""
    cx, cy = (ctx.w - 1) / 2, (ctx.h - 1) / 2
    r = math.hypot(ctx.i - cx, ctx.j - cy) / max(1.0, min(ctx.w, ctx.h) / 2)
    return hx(["e8fbff", "7fe6ff", "29b6e6", "136d9a", "1f2327"][min(4, int(r * 4.5))])


def tubes(ctx):
    """Launcher face: grid of 2x2 dark tube mouths."""
    if edge_dist(ctx) == 0:
        return pick("gunmetal", 4)
    if ctx.i % 3 and ctx.j % 3:
        return pick("frame", 0 if (ctx.i % 3 == 2 or ctx.j % 3 == 2) else 1)
    return pick("gunmetal", 3 + grain(ctx, 0.2))


def hazard(ctx):
    return pick("yellow", 4) if ((ctx.i + ctx.j) // 2) % 2 else pick("frame", 1)


# ---------------------------------------------------------------------------
# V2 painters
# ---------------------------------------------------------------------------
def camo3(ctx):
    """Three-tone wraparound camo (dark green / grey / medium green), world-space patches."""
    p = ctx.params
    z = fbm(ctx.P, p.get("camo_scale", 18.0), ctx.seed + 13, 2)
    if z > p.get("cut_hi", 0.56):
        ramp, base = "lizard_green", 3
    elif z < p.get("cut_lo", 0.44):
        ramp, base = "lizard_grey", 3
    else:
        ramp, base = "lizard_green2", 3
    idx = base + grain(ctx, 0.18) + bevel(ctx) + panel(ctx, p.get("panels", []))
    if wear(ctx, p.get("wear", 0.12)):
        return pick("lizard_grey", 4 + grain(ctx, 0.4, 2))
    return pick(ramp, idx)


def stealth(ctx):
    """Charcoal radar-absorbent skin: faint mottling and seams parallel to the planform edges."""
    p = ctx.params
    idx = 2 + grain(ctx, 0.12) + bevel(ctx)
    z = fbm(ctx.P, 14.0, ctx.seed + 3, 2)
    if z > 0.62:
        idx += 1
    elif z < 0.36:
        idx -= 1
    if ctx.face in ("up", "down"):
        s1 = ctx.P[2] + p.get("slope", 0.65) * abs(ctx.P[0])
        s2 = ctx.P[2] - p.get("slope", 0.65) * abs(ctx.P[0])
        if math.floor(s1) % 18 == 0 or math.floor(s2) % 26 == 0:
            idx -= 1
    return pick("stealth", idx)


def cockpit_windows(ctx):
    """Stealth skin with a row of four dark windows near the front end of an upward face."""
    p = ctx.params
    if ctx.face == "up":
        x, z = ctx.P[0], ctx.P[2]
        z1 = p.get("win_z1", 0.0)
        depth = p.get("win_depth", 5.0)
        if z1 - depth <= z < z1:
            for x0, x1 in p.get("win_x", [(-8, -5), (-4, -1), (1, 4), (5, 8)]):
                if x0 <= x < x1:
                    if (x * 0.9 + z * 1.1) % 7.0 < 1.0:
                        return hx("7f9fb4")
                    return hx(["142231", "1b3042", "243e54"][min(2, int((z1 - z) / depth * 3))])
    return stealth(ctx)


def dish(ctx):
    """Radar antenna: light grey mesh on the emitting face (params front), ribbed steel back."""
    if ctx.face == ctx.params.get("front", "south"):
        if edge_dist(ctx) == 0:
            return pick("steel", 2)
        cx, cy = (ctx.w - 1) / 2, (ctx.h - 1) / 2
        if abs(ctx.i - cx) < 0.6 and abs(ctx.j - cy) < 0.6:
            return pick("frame", 1)  # feed
        if ctx.i % 3 == 0 or ctx.j % 3 == 0:
            return pick("white", 2)
        return pick("white", 4 + grain(ctx, 0.2))
    rib = 1 if ctx.i % 4 == 0 else 0
    return pick("steel", 2 + bevel(ctx) + grain(ctx, 0.3) - rib)


def cells(ctx):
    """Rocket pod face: six launch tubes in a ring (rocket tips glinting inside), olive rim."""
    p = ctx.params
    cx, cy = (ctx.w - 1) / 2, (ctx.h - 1) / 2
    R, r = p.get("ring", 2.6), p.get("hole", 1.25)
    best = 9.0
    for k in range(6):
        a = math.radians(30 + 60 * k)
        best = min(best, math.hypot(ctx.i - cx - R * math.cos(a), ctx.j - cy - R * math.sin(a)))
    if best < r * 0.45:
        return pick("white", 3)  # rocket nose
    if best < r:
        return pick("frame", 0)
    if best < r + 0.6:
        return pick("frame", 3)
    if math.hypot(ctx.i - cx, ctx.j - cy) < 0.8:
        return pick("gunmetal", 2)
    return pick(p.get("rim", "olive"), 3 + bevel(ctx) + grain(ctx, 0.25))


def brake(ctx):
    """Muzzle brake side: dark vent slots across the length."""
    if edge_dist(ctx) == 0:
        return pick("metal", 1 + bevel(ctx))
    if ctx.i % 3 == 1:
        return pick("frame", 0)
    return pick("metal", 2 + grain(ctx, 0.3))


def fan(ctx):
    """Turbofan face seen through the intake: lip, dark duct, spinner and blades."""
    cx, cy = (ctx.w - 1) / 2, (ctx.h - 1) / 2
    dx, dy = ctx.i - cx, ctx.j - cy
    r = math.hypot(dx, dy) / max(1.0, min(ctx.w, ctx.h) / 2)
    if r > 0.92 or edge_dist(ctx) == 0:
        return pick("metal", 3 + bevel(ctx))
    if r < 0.24:
        return pick("steel", 4 if dx + dy < 0 else 2)
    blade = (math.atan2(dy, dx) / (2 * math.pi) * 9 + r * 1.2) % 1.0
    return pick("gunmetal", 3 if blade < 0.45 else 1)


def beacon_light(ctx):
    """Glowing red beacon lamp: hot centre, red rim (flat tones, rendered bright)."""
    cx, cy = (ctx.w - 1) / 2, (ctx.h - 1) / 2
    r = math.hypot(ctx.i - cx, ctx.j - cy) / max(1.0, min(ctx.w, ctx.h) / 2)
    if ctx.params.get("band"):
        r = abs(ctx.j - cy) / max(1.0, ctx.h / 2)
    return pick("beacon", 5 - min(3, int(r * 3.2)))


PAINTERS = {
    "tubes": tubes,
    "hazard": hazard,
    "jet": jet,
    "army": army,
    "glass": glass,
    # V3 cockpits
    "hud_glass": hud_glass,
    "cockpit": cockpit,
    "blade": blade,
    "console": console,
    "instruments": instruments,
    "intake": intake,
    "bore": bore,
    "nozzle": nozzle,
    "soot": soot,
    "glow": glow,
    "flame": flame,
    "wheel": wheel,
    "track": track,
    "headlight": headlight,
    "taillight": taillight,
    "grille": grille,
    "vent": vent,
    "seat": seat,
    "tube": tube,
    "solar": solar,
    "gold": gold,
    "lens": lens,
    "gunmetal": simple("gunmetal", 3),
    "metal": simple("metal", 3),
    "metal_dark": simple("metal", 1),
    "steel": simple("steel", 3),
    "frame": simple("frame", 2),
    "white": simple("white", 3),
    "red": simple("red", 3),
    "teal": simple("teal", 4),
    "brass": simple("brass", 3),
    "olive_plain": simple("olive", 3, gr=0.35),
    # V2
    "camo3": camo3,
    "stealth": stealth,
    "cockpit_windows": cockpit_windows,
    "dish": dish,
    "cells": cells,
    "brake": brake,
    "fan": fan,
    "beacon_light": beacon_light,
    "copper": simple("copper", 3),
    "yellow": simple("yellow", 4),
    "black": simple("frame", 1, gr=0.25),
    "sand_plain": simple("sand", 3, gr=0.35),
    "lizard_plain": simple("lizard_grey", 3),
    "stealth_plain": simple("stealth", 2, gr=0.15),
}


# ---------------------------------------------------------------------------
# V4 special bombs (docs/V4-CONTRACT.md section 2): 12 projectile casings
# ---------------------------------------------------------------------------
RAMPS.update({k: [hx(c) for c in v] for k, v in {
    "ice": ["3f7290", "5d93b2", "7fb4d0", "a2d1e6", "c6e9f6", "eafaff"],        # cryo casing, light blue
    "electric": ["0b1d57", "123a9c", "1d5fdb", "3a8cff", "7cbcff", "d2ebff"],   # EMP coils (rendered bright)
    "plasma": ["2a0a4a", "4a137e", "7020b4", "9a3fe0", "c27cf5", "ead0ff"],     # singularity accretion ring
    "void": ["040207", "0a0510", "120a1c", "1b1029", "251737", "301f47"],       # singularity core
    "ceramic": ["6d6a60", "8e8a7e", "aca898", "c7c3b2", "dedacb", "f2efe2"],    # Tesla insulators
}.items()})


def casing(ctx):
    """Special bomb casing: `ramp`/`base` plus world-space markings, all optional params:
    bands [(z0, z1, ramp)] colour rings (band_base tone), hazard [(z0, z1)] yellow/black diagonal stripes
    (hazard_w px wide), seams [z] dark 1 px rings with rivets, holes [(z0, z1)] rows of dark vent holes,
    frag n = pre-scored diamond grid every n px (fragmentation sleeve), frost p = white ice crystals."""
    p = ctx.params
    P = ctx.P
    z = P[2]
    side = ctx.face not in ("north", "south")
    t = P[1] if ctx.face in ("east", "west") else P[0]  # coordinate across the face, around the axis
    for z0, z1 in p.get("hazard", ()):
        if z0 <= z < z1:
            on = math.floor((z + P[0] + P[1]) / p.get("hazard_w", 2.0)) % 2 == 0
            ramp, idx = ("yellow", 4) if on else ("frame", 1)
            return pick(ramp, idx + grain(ctx, 0.12) + bevel(ctx))
    ramp, base = p.get("ramp", "white"), p.get("base", 3)
    for z0, z1, bramp in p.get("bands", ()):
        if z0 <= z < z1:
            ramp, base = bramp, p.get("band_base", 3)
    idx = base + grain(ctx, p.get("grain", 0.25)) + bevel(ctx)
    for s in p.get("seams", ()):
        if side and math.floor(z) == math.floor(s):
            return pick(ramp, idx - (3 if math.floor(t) % 4 == 1 else 2))  # seam line, rivet every 4 px
    for z0, z1 in p.get("holes", ()):
        if side and z0 <= z < z1 and edge_dist(ctx) > 0:
            if math.floor(z - z0) % 3 == 1 and math.floor(t) % 3 == 1:
                return pick("frame", 0)
    fr = p.get("frag")
    if fr and side and (math.floor(z + t) % fr == 0 or math.floor(z - t) % fr == 0):
        idx -= 1
    fz = p.get("frost", 0.0)
    if fz and rnd(math.floor(P[0]), math.floor(P[1]), math.floor(P[2]), ctx.seed + 31) < fz:
        return pick("ice", 5 if rnd(math.floor(P[2]), math.floor(t), 7) > 0.4 else 4)
    return pick(ramp, idx)


def coil(ctx):
    """Wire coil wound around the bomb axis: alternating bright/dark 1 px turns along Z with a highlight
    stripe in the middle of each face; end faces show concentric turns. params ramp (electric = glowing EMP
    coil, copper = Tesla winding), base."""
    p = ctx.params
    ramp, base = p.get("ramp", "copper"), p.get("base", 3)
    if ctx.face in ("north", "south"):
        return pick(ramp, base + (1 if edge_dist(ctx) % 2 == 0 else -1))
    turn = math.floor(ctx.P[2]) % 2
    if ctx.face in ("up", "down"):
        mid = abs(ctx.i + 0.5 - ctx.w / 2) < max(1.0, ctx.w / 5)
    else:
        mid = abs(ctx.j + 0.5 - ctx.h / 2) < max(1.0, ctx.h / 5)
    return pick(ramp, base + (1 if turn else -1) + (1 if mid else 0))


def void(ctx):
    """Singularity core: near-black violet faces with a glowing violet rim on every face edge (so the core
    reads as a dark mass outlined in light) and sparse white-violet sparks."""
    P = ctx.P
    h = rnd(math.floor(P[0]), math.floor(P[1]), math.floor(P[2]), ctx.seed + 9)
    d = edge_dist(ctx)
    if h > 0.96:
        return pick("plasma", 5)
    if d == 0:
        return pick("plasma", 3 + (1 if h > 0.6 else 0))
    if d == 1:
        return pick("plasma", 1) if h > 0.45 else pick("void", 5)
    return pick("void", 1 + (1 if h > 0.7 else 0))


def accretion(ctx):
    """Accretion disc around the singularity: hot white-violet inside, darker outside, swirling arms
    (world-space radius and angle about the bomb axis; params radius = outer radius in px)."""
    x, y = ctx.P[0], ctx.P[1]
    r = math.hypot(x, y) / max(1.0, ctx.params.get("radius", 7.0))
    arm = math.floor(math.atan2(y, x) / (2 * math.pi) * 8 + r * 4) % 2
    return pick("plasma", 5 - min(4, int(r * 4.2)) + (0 if arm else -1))


def grid_fin(ctx):
    """Lattice (grid) fin: steel frame, 1 px lattice every 3 px with dark cells (world-space, both sides match)."""
    if edge_dist(ctx) == 0:
        return pick("steel", 3 + bevel(ctx))
    axes = [k for k in range(3) if abs(ctx.N[k]) < 0.5]
    if any(math.floor(ctx.P[a]) % 3 == 0 for a in axes):
        return pick("steel", 2 + grain(ctx, 0.2))
    return pick("frame", 0)


PAINTERS.update({
    "casing": casing,
    "coil": coil,
    "void": void,
    "accretion": accretion,
    "grid_fin": grid_fin,
    "ice_plain": simple("ice", 3, gr=0.3),
    "icicle": simple("ice", 4, gr=0.25),
    "orange": simple("orange", 4, gr=0.2),
    "ceramic": simple("ceramic", 3, gr=0.2),
    "plasma": simple("plasma", 4, gr=0.2, bev=False),
    "spike": simple("steel", 4, gr=0.3),
})
