"""Offline framing check of the V5 orbital cinematic (space part): a small numpy ray tracer that uses the same scene
constants, core path and camera math as orbital/client/SpaceScene.java and OrbitalCinematic.java (keep them in sync).
It draws Jupiter (texture, sun, limb, ring shadow), the tilted ring (texture alpha, sunlit / back-lit side, Jupiter's
shadow), the blue Minecraft planet (flat material colours, no voxels), the core, its trail and the sparks as additive
splats, the CinematicDirector fades (black fade-in of the ring shot, white fade-out of the impact shot) and the letterbox
bars. Not the game renderer: for camera framing and timing only.

Run: python docs/orbital-v5-preview.py [out.png]   (default docs/shots_v5_orbital_preview.png)
"""
import math
import os
import sys

import numpy as np
np.seterr(over='ignore', invalid='ignore')
from PIL import Image, ImageDraw

ROOT = os.path.join(os.path.dirname(__file__), "..")
TEX = os.path.join(ROOT, "src", "main", "resources", "assets", "skyforce", "textures", "effect", "cinema")
W, H = 480, 270


def tex(name):
    return np.asarray(Image.open(os.path.join(TEX, name + ".png")).convert("RGBA")).astype(float) / 255.0


def norm(v):
    v = np.asarray(v, dtype=float)
    return v / np.linalg.norm(v)


def smoothstep(e0, e1, x):
    t = min(max((x - e0) / (e1 - e0), 0.0), 1.0)
    return t * t * (3 - 2 * t)


# ---- scene constants (SpaceScene) ----
R = 1000.0
RING_IN, RING_OUT = 1.30 * R, 2.35 * R
TRACK = RING_IN + (RING_OUT - RING_IN) * 0.585
TILT = math.radians(15.0)
N = np.array([-math.sin(TILT), math.cos(TILT), 0.0])
U1 = np.array([math.cos(TILT), math.sin(TILT), 0.0])
U2 = np.array([0.0, 0.0, 1.0])
SUN = norm([0.5, 0.5, -0.7])
J_SPIN = -0.09
SPARKS_START, CORE_BORN, RACE_START, RELEASE, IMPACT = 0.0, 11.0, 12.0, 54.0, 63.0
SHOCK_TICKS = 7.0
LAPS = 7.25
RACE = RELEASE - RACE_START
K = math.log(3.5) / RACE
STEP = 0.05
CORE_SIZE = 70.0
BLUE_RADIUS = 260.0
BLUE_ROT = (np.array([[math.cos(0.35), -math.sin(0.35), 0], [math.sin(0.35), math.cos(0.35), 0], [0, 0, 1]]) @ np.array([[math.cos(1.2), 0, math.sin(1.2)], [0, 1, 0], [-math.sin(1.2), 0, math.cos(1.2)]]))
IO = np.array([-3600.0, 700.0, 5200.0])
EUROPA = np.array([5200.0, 1900.0, 9800.0])


def f(u):
    x = min(max(u / 5.0, 0.0), 1.0)
    return math.exp(K * u) * x * x * (3 - 2 * x)


TABLE = [0.0]
for i in range(int(round(RACE / STEP))):
    a, b = i * STEP, (i + 1) * STEP
    TABLE.append(TABLE[-1] + (f(a) + 4 * f((a + b) / 2) + f(b)) / 6 * STEP)
TOTAL = TABLE[-1]
THETA_START = -2 * math.pi * LAPS


def raced(u):
    u = min(max(u, 0.0), RACE)
    x = u / STEP
    i = min(int(x), len(TABLE) - 2)
    return TABLE[i] + (TABLE[i + 1] - TABLE[i]) * (x - i)


def theta(age):
    return THETA_START + 2 * math.pi * LAPS * raced(age - RACE_START) / TOTAL


EXIT_SPEED = 2 * math.pi * LAPS * f(RACE) / TOTAL * TRACK
P_EXIT = U1 * TRACK
HIT_NORMAL = norm(-0.3 * U2 + 0.9 * U1 + 0.3 * N)
_flight = EXIT_SPEED * (IMPACT - RELEASE)
_c = U2 @ HIT_NORMAL
_along = -BLUE_RADIUS * _c + math.sqrt(BLUE_RADIUS ** 2 * (_c * _c - 1) + _flight ** 2)
BLUE = P_EXIT + U2 * _along
HIT = BLUE + HIT_NORMAL * BLUE_RADIUS
EXIT_DIR = norm(HIT - P_EXIT)
HIT_T1 = norm(np.cross(HIT_NORMAL, N))
HIT_T2 = norm(np.cross(HIT_NORMAL, HIT_T1))
P_START = TRACK * (math.cos(THETA_START) * U1 + math.sin(THETA_START) * U2)


def core_pos(age):
    if age <= RELEASE:
        th = theta(age)
        return TRACK * (math.cos(th) * U1 + math.sin(th) * U2)
    return P_EXIT + EXIT_DIR * EXIT_SPEED * (min(age, IMPACT) - RELEASE)


def core_speed(age):
    if age < RACE_START:
        return 0.0
    if age <= RELEASE:
        return 2 * math.pi * LAPS * f(age - RACE_START) / TOTAL * TRACK
    return EXIT_SPEED


def laps_done(age):
    return LAPS * raced(age - RACE_START) / TOTAL


# ---- blue Minecraft planet terrain (SpaceScene.BluePlanet.surface) ----
M=0xFFFFFFFF
def h32(x,y,z,seed):
    x=np.asarray(x,dtype=np.int64)&M; y=np.asarray(y,dtype=np.int64)&M; z=np.asarray(z,dtype=np.int64)&M
    h=(x*374761393 + y*668265263 + z*2147483647 + (seed*144269504))&M
    h=((h ^ (h>>13))*1274126177)&M
    h ^= h>>16
    return (h & 0xFFFFFF)/float(0x1000000)
def noise(x,y,z,seed):
    x0=np.floor(x).astype(np.int64); y0=np.floor(y).astype(np.int64); z0=np.floor(z).astype(np.int64)
    fx=x-x0; fy=y-y0; fz=z-z0
    fx=fx*fx*(3-2*fx); fy=fy*fy*(3-2*fy); fz=fz*fz*(3-2*fz)
    L=lambda t,a,b:a+(b-a)*t
    c00=L(fx,h32(x0,y0,z0,seed),h32(x0+1,y0,z0,seed)); c10=L(fx,h32(x0,y0+1,z0,seed),h32(x0+1,y0+1,z0,seed))
    c01=L(fx,h32(x0,y0,z0+1,seed),h32(x0+1,y0,z0+1,seed)); c11=L(fx,h32(x0,y0+1,z0+1,seed),h32(x0+1,y0+1,z0+1,seed))
    return L(fz,L(fy,c00,c10),L(fy,c01,c11))
def fbm(d,freq,seed):
    s=0;amp=1;norm=0;f=freq
    for o in range(3):
        s=s+amp*noise(d[...,0]*f+7.1*seed,d[...,1]*f+3.3*seed,d[...,2]*f+5.7*seed,seed*31+o); norm+=amp; amp*=0.5; f*=2
    return s/norm
WATER,GRASS,SAND,SNOW,STONE,FOREST,ICE,CLOUD=range(8)
COL=np.array([[0.20,0.36,0.77],[0.38,0.62,0.24],[0.86,0.81,0.63],[0.94,0.97,0.99],[0.50,0.50,0.50],[0.19,0.40,0.16],[0.59,0.75,0.96],[0.98,0.98,0.98]])
def blue_surface(d):
    h=0.75*fbm(d,2.2,1)+0.25*fbm(d,6.0,2)
    land=h>0.535; lat=np.abs(d[...,1])
    tile=np.where(land, np.where(h<0.55,SAND,np.where(fbm(d,4.0,3)>0.55,FOREST,GRASS)), WATER)
    bump=np.where(land,1,0)
    mt=land&(h>0.655)
    tile=np.where(mt, np.where((h>0.72)|(lat>0.62),SNOW,STONE), tile); bump=np.where(mt,2,bump)
    pol=lat>0.86
    tile=np.where(pol, np.where(land,SNOW,ICE), tile); bump=np.where(pol,1,bump)
    return tile,bump,h


# ---- cameras (OrbitalCinematic) ----
RING_SHOT_END, IMPACT_SHOT_END = int(RELEASE) + 3, int(IMPACT) + 3
RING_FADE_IN, IMPACT_FADE_OUT = 3, 3
FOLLOW = 0.15


def fade(shot, age):
    """CinematicDirector overlay: (alpha, rgb). The cinematic starts at age 0; the impact shot fades out after its end."""
    if shot == "ring":
        return max(0.0, (RING_FADE_IN - age) / RING_FADE_IN), (0, 0, 0)
    return min(1.0, max(0.0, (age - IMPACT_SHOT_END) / IMPACT_FADE_OUT)), (1, 1, 1)

def look(cam, target):
    d = np.asarray(target) - cam
    h = math.hypot(d[0], d[2])
    yaw = math.degrees(math.atan2(-d[0], d[2]))
    pitch = -math.degrees(math.atan2(d[1], h))
    return yaw, pitch


WIDE_LOOK = np.array([0.0, 120.0, 250.0])
CLOSE_DIR = norm([0.15, 0.30, -0.94])
CLOSE_DIST = 380.0


def wide_dir(age):
    k = smoothstep(6.0, RING_SHOT_END, age)
    az = math.radians(-18.0 + 28.0 * k)
    el = math.radians(22.0 + 5.0 * k)
    return np.array([-math.sin(az) * math.cos(el), math.sin(el), -math.cos(az) * math.cos(el)])


def wide_dist(age):
    return 5000.0 - 600.0 * smoothstep(6.0, RING_SHOT_END, age)


def ring_shot(age):
    b = smoothstep(5.0, 20.0, age)
    bt = smoothstep(8.0, 22.0, age)
    target = core_pos(age) + (WIDE_LOOK - core_pos(age)) * bt
    d = norm(CLOSE_DIR * (1 - b) + wide_dir(age) * b)
    dist = CLOSE_DIST * (wide_dist(age) / CLOSE_DIST) ** b
    cam = target + d * dist
    # once released, the aim leans toward the departing core (the camera itself stays on its arc)
    target = target + (core_pos(age) - target) * FOLLOW * smoothstep(RELEASE, RING_SHOT_END, age)
    yaw, pitch = look(cam, target)
    return cam, yaw, pitch, 0.0, 56.0 + 6.0 * (1 - b)


IMPACT_BEYOND, IMPACT_SIDE, IMPACT_UP = 620.0, 700.0, 120.0


def impact_shot(age):
    k = smoothstep(RING_SHOT_END, IMPACT + 1.0, age)
    cam = BLUE + U2 * (IMPACT_BEYOND - 250.0 * k) + U1 * IMPACT_SIDE + N * IMPACT_UP
    db = norm(BLUE - cam)
    dj = norm(-cam)
    target = cam + norm(db * (0.5 + 0.1 * k) + dj * (0.5 - 0.1 * k)) * 1000.0
    yaw, pitch = look(cam, target)
    return cam, yaw, pitch, 0.0, 64.0


# ---- tracer ----
JUP = tex("jupiter")
RINGT = tex("jupiter_ring")
AXIS = np.array([[math.cos(TILT), -math.sin(TILT), 0], [math.sin(TILT), math.cos(TILT), 0], [0, 0, 1]])  # rotZ(15)


def ring_density(u):
    s = lambda e0, e1, x: np.clip((x - e0) / (e1 - e0), 0, 1) ** 2 * (3 - 2 * np.clip((x - e0) / (e1 - e0), 0, 1))
    d = 0.28 * s(0.00, 0.04, u) * (1 - s(0.16, 0.20, u))
    d = d + 0.92 * s(0.17, 0.21, u) * (1 - s(0.53, 0.555, u))
    d = d + 0.04 * s(0.55, 0.56, u) * (1 - s(0.61, 0.62, u))
    d = d + 0.66 * s(0.615, 0.64, u) * (1 - s(0.86, 0.89, u))
    d = d * (1 - 0.85 * s(0.785, 0.79, u) * (1 - s(0.80, 0.805, u)))
    d = d + 0.50 * s(0.935, 0.945, u) * (1 - s(0.955, 0.965, u))
    return d


def sample(t, u, v):
    h, w = t.shape[:2]
    x = (np.mod(u, 1.0) * w).astype(int) % w
    y = np.clip((v * h).astype(int), 0, h - 1)
    return t[y, x]


def sphere_hit(o, d, c, r):
    oc = o - c
    b = d @ oc
    cc = oc @ oc - r * r
    disc = b * b - cc
    t = -b - np.sqrt(np.maximum(disc, 0))
    t = np.where((disc > 0) & (t > 0), t, np.inf)
    return t


def render(cam, yaw, pitch, roll, fov, age, level=5, overlay=(0.0, (0, 0, 0))):
    yr, pr = math.radians(yaw), math.radians(pitch)
    fwd = np.array([-math.sin(yr) * math.cos(pr), -math.sin(pr), math.cos(yr) * math.cos(pr)])
    right = np.array([-math.cos(yr), 0.0, -math.sin(yr)])
    up = np.cross(right, fwd)
    th = math.tan(math.radians(fov) / 2)
    xs = (np.arange(W) + 0.5) / W * 2 - 1
    ys = 1 - (np.arange(H) + 0.5) / H * 2
    X, Y = np.meshgrid(xs * th * W / H, ys * th)
    d = fwd[None, None, :] + X[..., None] * right + Y[..., None] * up
    d /= np.linalg.norm(d, axis=2, keepdims=True)
    o = np.asarray(cam, dtype=float)
    img = np.zeros((H, W, 3))
    rng = np.random.default_rng(3)
    # stars
    sd = d.reshape(-1, 3)
    star = (np.abs(np.sin(sd[:, 0] * 900) * np.sin(sd[:, 1] * 1300) * np.sin(sd[:, 2] * 1100)) > 0.995).reshape(H, W)
    img[star] = 0.8
    depth = np.full((H, W), np.inf)
    # Jupiter
    tj = sphere_hit(o, d, np.zeros(3), R)
    m = np.isfinite(tj)
    p = o + d * tj[..., None]
    n = p / R
    nl = n @ AXIS  # world -> local (AXIS^T n)
    lat = np.arcsin(np.clip(nl[..., 1], -1, 1))
    lon = np.arctan2(nl[..., 2], nl[..., 0])
    u = lon / (2 * math.pi) + J_SPIN + age * 0.0004
    v = 0.5 - lat / math.pi
    col = sample(JUP, u, v)[..., :3]
    lit = np.clip(((n @ SUN) + 0.12) / 0.62, 0, 1)
    lit = lit * lit * (3 - 2 * lit)
    facing = np.clip(-(n * d).sum(-1), 0, 1)
    shade = (0.04 + 0.96 * lit) * (0.55 + 0.45 * np.sqrt(facing))
    # ring shadow on the planet
    denom = SUN @ N
    s = -(p @ N) / denom
    q = p + SUN[None, None, :] * s[..., None]
    rq = np.linalg.norm(q, axis=2)
    uu = (rq - RING_IN) / (RING_OUT - RING_IN)
    sh = np.where((s > 0) & (uu > 0) & (uu < 1), 1 - 0.75 * ring_density(np.clip(uu, 0, 1)), 1.0)
    shade = shade * sh
    img[m] = (col * shade[..., None])[m]
    depth[m] = tj[m]
    # moons
    for c, r, colr in ((IO, 70.0, (0.85, 0.75, 0.35)), (EUROPA, 45.0, (0.85, 0.82, 0.78))):
        t = sphere_hit(o, d, c, r)
        mm = np.isfinite(t) & (t < depth)
        pp = o + d * t[..., None]
        nn = (pp - c) / r
        l = np.clip((nn @ SUN + 0.05) / 0.45, 0, 1)
        img[mm] = (np.array(colr)[None, :] * (0.05 + 0.95 * l[..., None]))[mm]
        depth[mm] = t[mm]
    # blue planet
    t = sphere_hit(o, d, BLUE, BLUE_RADIUS)
    mm = np.isfinite(t) & (t < depth)
    pp = o + d * t[..., None]
    nn = (pp - BLUE) / BLUE_RADIUS
    tile, _, _ = blue_surface(np.where(mm[..., None], nn @ BLUE_ROT, np.array([0.0, 1.0, 0.0])))
    base = COL[tile]
    l = np.clip((nn @ SUN + 0.05) / 0.45, 0, 1)
    img[mm] = (base * (0.07 + 0.93 * np.clip((nn @ SUN + 0.08) / 0.63, 0, 1)[..., None]))[mm]
    depth[mm] = t[mm]
    # ring (alpha over)
    dn = d @ N
    tr = -(o @ N) / np.where(np.abs(dn) < 1e-9, 1e-9, dn)
    pr_ = o + d * tr[..., None]
    rr = np.linalg.norm(pr_, axis=2)
    mr = (tr > 0) & (tr < depth) & (rr > RING_IN) & (rr < RING_OUT)
    ur = (rr - RING_IN) / (RING_OUT - RING_IN)
    ang = np.arctan2(pr_ @ U2, pr_ @ U1)
    rt = sample(RINGT, ur, np.mod(ang / (2 * math.pi) * 16, 1))
    front = np.sign(SUN @ N) == np.sign((o - pr_) @ N)
    light = np.where(front, 1.0, 0.55)
    s2 = -(pr_ @ SUN)
    cl = (pr_ * pr_).sum(-1) - s2 * s2
    shadow = np.where(s2 > 0, 1 - np.clip((cl - R * R * 0.9) / (R * R * 0.15), 0, 1), 0)
    light = light * (1 - 0.92 * shadow)
    a = rt[..., 3] * 0.92
    img = np.where(mr[..., None], img * (1 - a[..., None]) + rt[..., :3] * light[..., None] * a[..., None], img)
    add = np.zeros((H, W, 3))

    def splat(pos, size, color, alpha, occl=True):
        rel = np.asarray(pos) - o
        z = rel @ fwd
        if z <= 1:
            return
        sx = (rel @ right) / z / (th * W / H)
        sy = (rel @ up) / z / th
        px = (sx + 1) / 2 * W
        py = (1 - sy) / 2 * H
        rad = size / z / th * H / 2
        if rad < 0.6:
            rad = 0.6
        x0, x1 = int(max(0, px - 3 * rad)), int(min(W, px + 3 * rad + 1))
        y0, y1 = int(max(0, py - 3 * rad)), int(min(H, py + 3 * rad + 1))
        if x0 >= x1 or y0 >= y1:
            return
        yy, xx = np.mgrid[y0:y1, x0:x1]
        g = np.exp(-(((xx + 0.5 - px) ** 2 + (yy + 0.5 - py) ** 2) / (rad * rad)))
        if occl:
            dist = np.linalg.norm(rel)
            g = g * (depth[y0:y1, x0:x1] > dist)
        add[y0:y1, x0:x1] += g[..., None] * np.array(color) * alpha

    pscale = 0.85 + 0.06 * level
    # track glow
    if RACE_START < age < IMPACT + 4:
        charge = smoothstep(RACE_START, RELEASE, age) * (1 - smoothstep(RELEASE, RELEASE + 4, age))
        for kk in range(64):
            a2 = kk / 64 * 2 * math.pi
            splat(TRACK * (math.cos(a2) * U1 + math.sin(a2) * U2), 70, (0.3, 0.7, 1.0), 0.25 * charge)
    # sparks
    if age < CORE_BORN + 1:
        for i in range(40):
            h1, h2, h3, h4 = [(math.sin(i * 12.9898 + j * 78.233) * 43758.5453) % 1 for j in range(4)]
            s0 = 0.5 + 5.5 * h1
            a1 = min(CORE_BORN, s0 + 4 + 3 * h2)
            if age < s0 or age > a1:
                continue
            q = (age - s0) / (a1 - s0)
            dirv = norm(math.cos(h3 * 6.283) * U1 + math.sin(h3 * 6.283) * U2 + N * (h4 - 0.5) * 0.8)
            off = dirv * (220 + 600 * h2) * (1 - q) ** 1.6
            splat(P_START + off, 9, (0.7, 0.95, 1.0), 1.5)
    # trail + core
    if RACE_START <= age < IMPACT + 0.01:
        sp = core_speed(age) / EXIT_SPEED
        for kk in range(48):
            dd = 2.0 * kk / 48
            aa = age - dd
            if aa < RACE_START:
                break
            fade = (1 - kk / 48) ** 1.5
            splat(core_pos(aa), 28 * pscale * (1 - kk / 48) ** 0.7 + 4, (0.45, 0.85, 1.0), (0.45 + 0.55 * sp) * fade * 0.9)
    grow = smoothstep(4.0, CORE_BORN, age)
    if age < IMPACT and grow > 0:
        cp = core_pos(age)
        splat(cp, CORE_SIZE * pscale * 2.6 * grow, (0.35, 0.75, 1.0), 0.7)
        splat(cp, CORE_SIZE * pscale * 0.9 * grow, (1, 1, 1), 1.6)
    if age >= IMPACT:
        fl = math.exp(-(age - IMPACT) / 3)
        fp = HIT + HIT_NORMAL * 60
        splat(fp, 120 + 380 * (1 - fl), (1, 1, 1), 1.6 * fl + 0.3)
        splat(fp, 400 + 1100 * (1 - fl), (0.4, 0.7, 1), 0.6 * fl)
        p = min((age - IMPACT) / SHOCK_TICKS, 1)
        front = 0.05 + 1.25 * (1 - (1 - p) ** 3)
        for kk in range(48):
            al = kk / 48 * 2 * math.pi
            q = BLUE + BLUE_RADIUS * 1.15 * (HIT_NORMAL * math.cos(front) + (HIT_T1 * math.cos(al) + HIT_T2 * math.sin(al)) * math.sin(front))
            splat(q, 14, (0.6, 0.9, 1.0), 1.2 * (1 - p) ** 2)
    # blue planet halo when far
    dist_b = np.linalg.norm(BLUE - o)
    splat(BLUE, max(BLUE_RADIUS * 1.5, dist_b * 0.012), (0.3, 0.55, 1.0), 0.6 * (1 - smoothstep(0.02, 0.06, BLUE_RADIUS / dist_b)))
    img = img + add
    img = np.clip(img, 0, 1)
    fa, fc = overlay
    img = img * (1 - fa) + np.array(fc, dtype=float) * fa
    bar = int(H * 0.1)
    img[:bar] = 0
    img[H - bar:] = 0
    return (img * 255).astype(np.uint8)


def frames():
    out = []
    for age in (1, 3, 6, 9, 11, 14, 18, 22, 28, 34, 40, 46, 50, 53, 54.5, 55.5, 56.5):
        cam, yaw, pitch, roll, fov = ring_shot(age)
        ov = fade("ring", age)
        out.append((f"ring {age} laps {laps_done(age):.2f} fade {ov[0]:.2f}", render(cam, yaw, pitch, roll, fov, age, overlay=ov)))
    for age in (57, 59, 61, 62.6, 63, 64, 65, 66, 67, 68):
        cam, yaw, pitch, roll, fov = impact_shot(age)
        ov = fade("impact", age)
        out.append((f"impact {age} fade {ov[0]:.2f}", render(cam, yaw, pitch, roll, fov, age, overlay=ov)))
    return out


if __name__ == "__main__":
    dst = sys.argv[1] if len(sys.argv) > 1 else os.path.join(ROOT, "docs", "shots_v5_orbital_preview.png")
    fr = frames()
    cols = 4
    rows = (len(fr) + cols - 1) // cols
    sheet = Image.new("RGB", (cols * (W + 6), rows * (H + 20)), (25, 25, 30))
    dr = ImageDraw.Draw(sheet)
    for i, (label, im) in enumerate(fr):
        x, y = (i % cols) * (W + 6), (i // cols) * (H + 20)
        sheet.paste(Image.fromarray(im), (x, y + 16))
        dr.text((x + 4, y + 2), label, fill=(230, 230, 230))
    sheet.save(dst)
    print("wrote", dst, "exit speed", round(EXIT_SPEED), "hit", HIT.round(), "start", P_START.round())
