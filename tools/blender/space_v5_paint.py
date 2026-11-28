"""V5 space weapons: extra pixel-art painters and ramps (docs/V5-CONTRACT.md, modeler-3d).

Imported by tools/blender/specs/space_v5.py: it registers its painters into tools/textures/materials.py
(materials.PAINTERS / materials.RAMPS) the same way the V4 bombs did, so the shared painter (paint.py) and every
V1-V4 painter keep working unchanged. Pure Python (CPython + Pillow side only).

Painters (ctx = paint.Ctx: P world px, N normal, face, i/j texel, w/h face size, params, seed, ed/eb rim):
  alien_hull   dark slate alien plating: concentric/radial plate seams on flat faces, plate rows on sides,
               optional painted lights (rings of glowing dots), lit window rows and a glowing strip line
  alien_core   glowing energy core (radial white -> green), concentric rings
  alien_glow   bright light strip / emitter (ramp param: alien_green, alien_violet, electric)
  alien_circuit dark petal plating crossed by glowing traces (inner faces of the iris petals)
  alien_glass  dark teal command dome with a hexagonal frame and green glints
  rock         moon-rock fragment: regolith tones, painted craters (world-space list), mineral specks,
               glowing magma veins mostly on the leading (+Z) side
  heatshield   re-entry vehicle ablative skin: charred carbon with streaks, bronze scorch toward the nose
  rocket       missile casing (materials.casing params) + black/white roll-pattern checker bands
  panelled     generic panelled skin (ramp/base/panels/grain params) for the station
  radiator     ribbed thermal radiator panel
  plasma_lens  glowing blue-white plasma muzzle / lens (radial)
"""
import math
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
_TEX_TOOLS = os.path.join(os.path.dirname(HERE), "textures")
if _TEX_TOOLS not in sys.path:
    sys.path.insert(0, _TEX_TOOLS)

import materials  # noqa: E402  (tools/textures/materials.py: shared registry)
from materials import (hx, pick, grain, bevel, edge_dist, panel, rnd, fbm, noise3, casing,  # noqa: E402
                       RAMPS, PAINTERS)

RAMPS.update({k: [hx(c) for c in v] for k, v in {
    "alien_hull": ["262a33", "323743", "3f4552", "4d5463", "5d6576", "707a8d"],     # dark slate, faint violet
    "alien_plate": ["393e4a", "464c5a", "545b6b", "646c7e", "767f93", "8b95ab"],    # lighter armour plates
    "alien_green": ["0d4a24", "147a39", "1fae52", "3fdc74", "8cf7ad", "e4ffee"],    # alien light (full-bright)
    "alien_violet": ["2b0f44", "471a6e", "682aa0", "8f45cc", "b97cef", "e8ccff"],   # portal / engine light
    "alien_glass": ["05121a", "0a1f29", "0f2f3b", "16444f", "1f5d69", "2c7d8a"],    # command dome
    "rock": ["2e2c29", "403d39", "55514b", "6b665e", "847e74", "a0998d"],           # moon regolith grey
    "magma": ["4a0c04", "7d1806", "b42d08", "e5520e", "ff9426", "ffdd88"],          # glowing veins
    "char": ["0c0b0a", "151311", "1f1c18", "2a2620", "37312a", "463e34"],           # ablative carbon
    "scorch": ["3a2210", "553116", "71431d", "8e5826", "ab6f33", "c78a45"],         # heat-tinted bronze
}.items()})

TAU = 2.0 * math.pi


def world_xz(ctx):
    """(x, z) of the texel in model space for an element turned about the Y axis by params yaw (degrees, the
    IA/JOML right-handed rotation about an origin on the Y axis, as written by specs/space_v5.round_y)."""
    x, z = ctx.P[0], ctx.P[2]
    yaw = ctx.params.get("yaw", 0.0)
    if not yaw:
        return x, z
    c, s = math.cos(math.radians(yaw)), math.sin(math.radians(yaw))
    return x * c + z * s, -x * s + z * c


def _ring_sector(x, z, ring, base_sectors=8):
    """(radius, ring index, sector coordinate, sectors) of a point on a flat face about the Y axis."""
    r = math.hypot(x, z)
    k = int(r // ring)
    sectors = base_sectors * (2 ** min(3, k // 2))
    s = (math.atan2(z, x) % TAU) / TAU * sectors
    return r, k, s, sectors


def alien_hull(ctx):
    """Alien plating. params: ramp (alien_hull), base (2), ring (concentric seam spacing, px, 10),
    lights [(radius, count, ramp)] glowing dots on down/up faces, windows (y0, y1, every, ramp) lit window
    rows on side faces, strip (y, ramp) a glowing 1 px line on side faces, plates (0.3) share of lighter plates."""
    p = ctx.params
    P, N = ctx.P, ctx.N
    ramp, base = p.get("ramp", "alien_hull"), p.get("base", 2)
    idx = base + grain(ctx, 0.2) + bevel(ctx)
    if abs(N[1]) > 0.6:  # flat (top / belly) faces: concentric rings + radial seams about the Y axis
        ring = p.get("ring", 10.0)
        wx, wz = world_xz(ctx)
        r, k, s, sectors = _ring_sector(wx, wz, ring)
        arc = (s - math.floor(s)) * TAU * max(r, 1.0) / sectors  # px along the arc from the last seam
        for lr, n, lramp in p.get("lights", ()):
            ls = (math.atan2(wz, wx) % TAU) / TAU * n
            d_arc = abs(ls - round(ls)) * TAU * max(lr, 1.0) / n
            if abs(r - lr) < 1.3 and d_arc < 1.3:
                return pick(lramp, 5 if abs(r - lr) < 0.6 and d_arc < 0.6 else 4)
        if math.floor(r) % int(ring) == 0 or arc < 0.75:
            return pick(ramp, idx - 2)
        plate = rnd(k, math.floor(s), ctx.seed + 3)
        if plate < p.get("plates", 0.3):
            return pick("alien_plate", 2 + grain(ctx, 0.2, 5) + bevel(ctx))
        if plate > 0.93:  # a few vent plates: dark slots
            return pick(ramp, idx - (2 if math.floor(r) % 2 == 0 else 0))
        return pick(ramp, idx)
    # side faces: plate rows every `band` px in y, vertical seams every 8 px along the face
    t = P[2] if ctx.face in ("east", "west") else P[0]
    strip = p.get("strip")
    if strip and abs(P[1] - strip[0]) < 0.5:
        return pick(strip[1], 5 if math.floor(t) % 6 else 4)
    win = p.get("windows")
    if win:
        y0, y1, every, wramp = win
        if y0 <= P[1] < y1 and math.floor(t) % every in (1, 2):
            lit = rnd(math.floor(t / every), math.floor(P[1]), ctx.seed + 11) > 0.25
            return pick(wramp, 4 if lit else 1)
    band = p.get("band", 4)
    if math.floor(P[1]) % band == 0:
        idx -= 1
    if math.floor(t) % 8 == 0:
        idx -= 1
    if rnd(math.floor(t / 8), math.floor(P[1] / band), ctx.seed + 7) < p.get("plates", 0.3):
        return pick("alien_plate", 2 + grain(ctx, 0.2, 5) + bevel(ctx))
    return pick(ramp, idx)


def alien_core(ctx):
    """Energy core: white centre fading to deep green at `radius` (px, about the Y axis), dark ring lines
    every 4 px; side faces brighten toward the bottom (the emitter end)."""
    p = ctx.params
    ramp = p.get("ramp", "alien_green")
    P = ctx.P
    R = max(1.0, p.get("radius", 8.0))
    if abs(ctx.N[1]) > 0.6:
        r = math.hypot(P[0], P[2])
        idx = 5 - min(4, int(r / R * 4.5))
        if math.floor(r) % 4 == 3 and r > 2:
            idx -= 1
        return pick(ramp, idx)
    lo, hi = ctx.elem_bounds
    t = (P[1] - lo[1]) / max(1e-6, hi[1] - lo[1])  # 0 = bottom
    idx = 5 - min(3, int(t * 4))
    if math.floor((P[0] + P[2]) / 2) % 3 == 0:
        idx -= 1
    return pick(ramp, idx)


def alien_glow(ctx):
    """Light strip: bright with a dimmer 1 px rim and a brighter pulse every `every` px along the strip."""
    p = ctx.params
    ramp = p.get("ramp", "alien_green")
    lo, hi = ctx.elem_bounds
    flat = [k for k in range(3) if abs(ctx.N[k]) < 0.5] or [0]
    along = ctx.P[max(flat, key=lambda k: hi[k] - lo[k])]
    idx = p.get("base", 4)
    if edge_dist(ctx) == 0 and ctx.w > 2 and ctx.h > 2:
        idx -= 1
    if math.floor(along) % p.get("every", 5) == 0:
        idx += 1
    return pick(ramp, idx)


def alien_circuit(ctx):
    """Inner face of an iris petal: dark plating crossed by glowing traces (every `every` px along both face
    axes, plus the rim), bright nodes where traces cross."""
    p = ctx.params
    every = p.get("every", 4)
    a = math.floor(ctx.i)
    b = math.floor(ctx.j)
    on_a, on_b = a % every == 1, b % every == 1
    if edge_dist(ctx) == 0:
        return pick("alien_green", 3)
    if on_a and on_b:
        return pick("alien_green", 5)
    if on_a or on_b:
        return pick("alien_green", 4 if rnd(a, b, ctx.seed) > 0.2 else 3)
    return pick("alien_hull", 1 + grain(ctx, 0.25))


def alien_glass(ctx):
    """Command dome: dark teal glass, hexagonal-ish frame lines, sparse green glints."""
    P = ctx.P
    idx = 3 + grain(ctx, 0.25)
    a, b = P[0] + P[1] * 0.5, P[2] + P[1] * 0.5
    if math.floor(a) % 6 == 0 or math.floor(b) % 6 == 0:
        return pick("alien_hull", 4 + bevel(ctx))
    if (ctx.i + ctx.j) % 11 == 0 and rnd(ctx.i, ctx.j, ctx.seed) > 0.5:
        return pick("alien_green", 4)
    return pick("alien_glass", idx + bevel(ctx))


def rock(ctx):
    """Moon rock. params: craters [((x, y, z), r)] world px (dark floor, lit rim), veins (0..1) magma veins
    weight, lead (z of the leading cap, px) and size (rock radius, px) to fade the veins toward the rear."""
    p = ctx.params
    P = ctx.P
    n = fbm(P, 11.0, ctx.seed + 21, 3)
    idx = 1 + int(n * 4.4) + grain(ctx, 0.4) + (bevel(ctx) if ctx.w > 3 and ctx.h > 3 else 0)
    for (c, r) in p.get("craters", ()):
        d = math.dist(P, c)
        if d < r * 0.7:
            idx = 1 - (1 if d < r * 0.35 else 0) + (1 if rnd(*map(math.floor, P), 3) > 0.8 else 0)
        elif d < r:
            idx = 5 if d > r * 0.85 else 4
    if rnd(math.floor(P[0]), math.floor(P[1]), math.floor(P[2]), ctx.seed + 5) > 0.965:
        idx += 2  # bright mineral specks
    veins = p.get("veins", 0.0)
    size = p.get("size", 24.0)
    front = max(0.0, min(1.0, (P[2] - p.get("lead", 0.0) + size * 0.4) / (size * 1.2)))  # 0 rear .. 1 nose
    if veins and front > 0.15:
        v = noise3(P[0] / 9.0, P[1] / 9.0, P[2] / 9.0, ctx.seed + 41)
        w = abs(v - 0.5)
        width = (0.008 + 0.03 * front * front) * veins
        if w < width:
            return pick("magma", 5 if w < width * 0.35 else 4 if w < width * 0.7 else 3)
        if w < width * 1.8:
            return pick("magma", 1) if front > 0.55 else pick("rock", 0)
    if front > 0.85 and ctx.N[2] > 0.6:  # charred leading cap (ablation), slightly darker than the rock
        return pick("char", max(2, min(5, idx)))
    return pick("rock", idx)


def heatshield(ctx):
    """Re-entry skin: charred carbon with streaks along Z (tangential every 3 px), bronze scorch past
    params hot (z, px) toward the nose, random ablation pits."""
    p = ctx.params
    P = ctx.P
    t = P[1] if ctx.face in ("east", "west") else P[0]
    idx = 2 + grain(ctx, 0.35) + bevel(ctx)
    if ctx.face not in ("north", "south") and math.floor(t) % 3 == 0:
        idx -= 1
    if rnd(math.floor(P[0]), math.floor(P[1]), math.floor(P[2]), ctx.seed + 13) > 0.94:
        idx -= 1
    hot = p.get("hot")
    if hot is not None and P[2] > hot and rnd(math.floor(P[2]), math.floor(t), 17) < (P[2] - hot) / 6.0:
        return pick("scorch", 2 + grain(ctx, 0.4) + bevel(ctx))
    return pick("char", idx)


def rocket(ctx):
    """Missile casing (materials.casing params) plus checker [(z0, z1)]: black/white roll-pattern quadrants
    in two halves along Z (the classic rocket marking)."""
    p = ctx.params
    P = ctx.P
    for z0, z1 in p.get("checker", ()):
        if z0 <= P[2] < z1 and ctx.face not in ("north", "south"):
            # quadrants turned 45 degrees so each main face (up/east/down/west) is one colour
            quad = int(((math.atan2(P[1], P[0]) + math.pi / 4) % TAU) // (math.pi / 2))
            half = 0 if P[2] < (z0 + z1) / 2 else 1
            if (quad + half) % 2 == 0:
                return pick("frame", 1 + grain(ctx, 0.2) + bevel(ctx))
            return pick("white", 4 + grain(ctx, 0.2) + bevel(ctx))
    return casing(ctx)


def panelled(ctx):
    """Generic panelled skin: params ramp, base, panels [(axis, spacing, offset)], grain, wear (chips)."""
    p = ctx.params
    idx = p.get("base", 3) + grain(ctx, p.get("grain", 0.22)) + bevel(ctx) + panel(ctx, p.get("panels", ()))
    if p.get("wear") and edge_dist(ctx) == 0 and rnd(*map(math.floor, ctx.P), ctx.seed) < p["wear"]:
        return pick("steel", 2)
    return pick(p.get("ramp", "white"), idx)


def radiator(ctx):
    """Thermal radiator: light ribs every 3 px across the long axis on a dark core, white frame rim."""
    if edge_dist(ctx) == 0:
        return pick("white", 3 + bevel(ctx))
    lo, hi = ctx.elem_bounds
    ext = [hi[k] - lo[k] for k in range(3)]
    flat = [k for k in range(3) if abs(ctx.N[k]) < 0.5]
    long_ax = max(flat, key=lambda k: ext[k]) if flat else 2
    if math.floor(ctx.P[long_ax]) % 3 == 0:
        return pick("steel", 4 + grain(ctx, 0.2))
    return pick("gunmetal", 1 + grain(ctx, 0.3))


def plasma_lens(ctx):
    """Plasma muzzle / emitter: radial white -> electric blue over the face, dark 1 px lip."""
    if edge_dist(ctx) == 0 and ctx.w > 3 and ctx.h > 3:
        return pick("gunmetal", 2)
    cx, cy = (ctx.w - 1) / 2, (ctx.h - 1) / 2
    r = math.hypot(ctx.i - cx, ctx.j - cy) / max(1.0, min(ctx.w, ctx.h) / 2)
    return pick(ctx.params.get("ramp", "electric"), 5 - min(4, int(r * 4.2)))


PAINTERS.update({
    "alien_hull": alien_hull,
    "alien_core": alien_core,
    "alien_glow": alien_glow,
    "alien_circuit": alien_circuit,
    "alien_glass": alien_glass,
    "rock": rock,
    "heatshield": heatshield,
    "rocket": rocket,
    "panelled": panelled,
    "radiator": radiator,
    "plasma_lens": plasma_lens,
})

__all__ = ["materials"]
