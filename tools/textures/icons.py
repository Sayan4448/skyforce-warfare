"""16x16 item icons in Minecraft pixel style.

Each icon is a material canvas (letters -> ramp/tone) drawn from char grids or procedural
shapes (diagonals, circles). Rendering adds top-left highlights, bottom-right shade and a dark
1 px outline, like vanilla / Immersive Aircraft items.

Usage: python tools/textures/icons.py  -> src/main/resources/assets/skyforce/textures/item/<id>.png
"""
import math
import os
import sys

from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
from materials import RAMPS, hx  # noqa: E402

REPO = os.path.dirname(os.path.dirname(HERE))
OUT = os.path.join(REPO, "src", "main", "resources", "assets", "skyforce", "textures", "item")

RAMPS = dict(RAMPS)
RAMPS["glassi"] = [hx(c) for c in ("0b3550", "12557a", "1d7ea6", "3aa8cc", "7fd6ee", "c8f3fb")]
RAMPS["violet"] = [hx(c) for c in ("2a0f45", "421a6b", "5e2a94", "7d3fbd", "a066e0", "c99bff")]
RAMPS["energy"] = [hx(c) for c in ("0e4a5c", "137a8f", "1fb0c4", "4fdcea", "a3f4fa", "f0feff")]
RAMPS["flame"] = [hx(c) for c in ("8a2a0a", "c2400f", "e8631a", "ff9a2a", "ffd04a", "fff4b0")]

MATS = {
    "G": ("jet_light", 3), "g": ("jet_dark", 2), "C": ("glassi", 3), "O": ("olive", 3), "o": ("olive", 1),
    "B": ("brown", 3), "K": ("rubber", 3), "k": ("rubber", 1), "M": ("metal", 3), "m": ("metal", 1),
    "S": ("steel", 4), "D": ("gunmetal", 3), "d": ("gunmetal", 1), "W": ("white", 4), "R": ("red", 3),
    "Y": ("yellow", 4), "N": ("flame", 3), "A": ("brass", 4), "T": ("teal", 4), "E": ("energy", 3),
    "V": ("violet", 3), "L": ("screen_green", 4), "l": ("screen_green", 2), "Q": ("gold", 4),
    "X": ("navy", 3), "F": ("flame", 5), "H": ("khaki", 3),
    # V2
    "U": ("eagle_light", 3), "u": ("eagle_dark", 2), "J": ("lizard_green2", 3), "j": ("lizard_green", 2),
    "P": ("lizard_grey", 3), "Z": ("stealth", 3), "z": ("stealth", 1), "h": ("sand", 3), "r": ("beacon", 4),
    "c": ("copper", 3), "w": ("white", 2), "q": ("stealth", 5),
    # V3
    "I": ("hornet_light", 3), "i": ("hornet_dark", 2),
    # V4 special bombs
    "y": ("yellow", 3), "b": ("frame", 2), "e": ("electric", 4), "p": ("plasma", 4), "v": ("void", 2),
    "n": ("ice", 3), "s": ("ceramic", 4), "t": ("orange", 4), "a": ("bare", 4), "x": ("bare", 2),
}
# letters that keep their tone (no edge shading): glows, screens, lights
FLAT = set("NFELlYrep")


def blank():
    return [[None] * 16 for _ in range(16)]


def grid(rows):
    assert len(rows) == 16, len(rows)
    c = blank()
    for y, r in enumerate(rows):
        assert len(r) == 16, (y, r, len(r))
        for x, ch in enumerate(r):
            if ch != ".":
                c[y][x] = ch
    return c


def diag(c, profile, start=(2.0, 14.0)):
    """Rasterise a shape along the bottom-left -> top-right diagonal. profile(s, w) -> letter or None,
    s = distance along the diagonal from start, w = signed distance across (positive = below-right)."""
    r2 = math.sqrt(0.5)
    for y in range(16):
        for x in range(16):
            dx, dy = x + 0.5 - start[0], y + 0.5 - start[1]
            s = (dx - dy) * r2
            w = (dx + dy) * r2
            m = profile(s, w)
            if m:
                c[y][x] = m


def circle(c, cx, cy, r, m, r_in=0.0):
    for y in range(16):
        for x in range(16):
            d = math.hypot(x + 0.5 - cx, y + 0.5 - cy)
            if r_in <= d <= r:
                c[y][x] = m


def render(c):
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = img.load()

    def solid(x, y):
        return 0 <= x < 16 and 0 <= y < 16 and c[y][x] is not None

    for y in range(16):
        for x in range(16):
            m = c[y][x]
            if m is None:
                continue
            ramp, base = MATS[m]
            idx = base
            if m not in FLAT:
                if not solid(x, y - 1) or not solid(x - 1, y):
                    idx += 1
                elif not solid(x, y + 1) or not solid(x + 1, y):
                    idx -= 1
            r = RAMPS[ramp]
            px[x, y] = r[max(0, min(len(r) - 1, idx))]
    # dark outline around the silhouette (4-neighbourhood)
    for y in range(16):
        for x in range(16):
            if c[y][x] is not None:
                continue
            nb = [c[y + dy][x + dx] for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)) if solid(x + dx, y + dy)]
            if nb:
                ramp = MATS[nb[0]][0]
                d = RAMPS[ramp][0]
                px[x, y] = (int(d[0] * 0.55), int(d[1] * 0.55), int(d[2] * 0.55), 255)
    return img


# ---------------------------------------------------------------------------
# icon designs
# ---------------------------------------------------------------------------
def faucon():
    return grid([
        "................",
        "................",
        "................",
        "..GG............",
        "..GGG...........",
        "..GGGG....CC....",
        "..GGGGG..CCCCG..",
        ".NGGGGGGGGGGGGG.",
        "FNGGGGXGGGGGGGGS",
        ".Ngggggggggggg..",
        "...ggggggg......",
        "....gggg........",
        "................",
        "................",
        "................",
        "................",
    ])


def rhino():
    return grid([
        "................",
        "................",
        "......k.........",
        "......k.........",
        "......k.........",
        ".....OOOOO......",
        "....OOOOOOOoooo.",
        "....OOOOOOO.....",
        ".OOOOOOOOOOOOO..",
        "OOOOOOOOOOOOOOO.",
        "kkkkkkkkkkkkkkk.",
        "kOkKOkKOkKOkKOk.",
        ".kkkkkkkkkkkkk..",
        "................",
        "................",
        "................",
    ])


def mule():
    return grid([
        "................",
        "................",
        "................",
        "...DDDDD........",
        "...D...D...C....",
        "...D...D..CC....",
        "..OOOOOOOOOOOO..",
        "..OOOOOOOOOOOOOY",
        "..OOOOOOOOOOOOO.",
        "..OkkkOOOOOkkkO.",
        "..kKKKk...kKKKk.",
        "..kKOKk...kKOKk.",
        "..kKKKk...kKKKk.",
        "...kkk.....kkk..",
        "................",
        "................",
    ])


def jet_gun():
    # side view: breech housing, three-barrel cluster, ammo belt
    return grid([
        "................",
        "................",
        "................",
        "................",
        "...DDDDDD.......",
        "..DDDDDDDSSSSSd.",
        "..DDMDMDDmmmmmd.",
        "..DDDDDDDSSSSSd.",
        "..DDDDDDD.......",
        "...DDDDD........",
        "....mm..........",
        "...AAAA.........",
        "...AmAmA........",
        "................",
        "................",
        "................",
    ])


def missile_profile(rail=False):
    def prof(s, w):
        if rail and 2 <= s < 11.5 and -2.9 <= w < -1.6:
            return "D"
        if 12.4 <= s < 15.2 and abs(w) <= 1.05 * (15.2 - s) / 2.8 + 0.25:
            return "d"
        if 1.4 <= s < 12.4 and abs(w) <= 1.05:
            if 9.2 <= s < 10.2:
                return "N"
            if 4.0 <= s < 4.8:
                return "Y"
            return "W"
        if 1.4 <= s < 4.0 and abs(w) <= 1.05 + (4.0 - s) * 0.85:
            return "W"
        if 0.5 <= s < 1.4 and abs(w) <= 0.7:
            return "F"
        return None
    return prof


def missile_pod():
    c = blank()
    diag(c, missile_profile(rail=True), start=(2.5, 14.0))
    return c


def missile():
    c = blank()
    diag(c, missile_profile())
    return c


def bomb_profile(rack=False):
    def prof(s, w):
        if rack and 5 <= s < 9.5 and -3.6 <= w < -2.4:
            return "M"
        if 13 <= s < 14 and abs(w) <= 0.6:
            return "A"  # fuze
        if 10 <= s < 13 and abs(w) <= 2.3 * (13.6 - s) / 3.6:
            return "O"
        if 4 <= s < 10 and abs(w) <= 2.3:
            return "Y" if 8.2 <= s < 9.0 else "O"
        if 2 <= s < 4 and abs(w) <= 1.2 + (s - 2) * 0.55:
            return "o"
        if 0.5 <= s < 3 and abs(w) <= 2.9 and (abs(w) > 2.0 or abs(w) < 0.6):
            return "o"  # tail fins
        return None
    return prof


def bomb_rack():
    c = blank()
    diag(c, bomb_profile(rack=True), start=(1.5, 14.5))
    return c


def bomb():
    c = blank()
    diag(c, bomb_profile(), start=(1.5, 14.5))
    return c


def tank_shell():
    c = blank()

    def prof(s, w):
        if 10.5 <= s < 14.5 and abs(w) <= 1.9 * (14.5 - s) / 4.0 + 0.2:
            return "S"
        if 3 <= s < 10.5 and abs(w) <= 1.9:
            return "A" if not (4.2 <= s < 5.0) else "m"
        if 1.6 <= s < 3 and abs(w) <= 2.2:
            return "A"
        return None
    diag(c, prof, start=(2.0, 14.0))
    return c


def flare_launcher():
    return grid([
        "................",
        "................",
        "................",
        "......MMMM......",
        "......MMMM......",
        "..DDDDDDDDDDDD..",
        "..DdDdDdDdDdDD..",
        "..DDDDDDDDDDDD..",
        "..DdDdDdDdDdDD..",
        "..DDDDDDDDDDDD..",
        "..YdYdYdYdYdYD..",
        "..dYdYdYdYdYdD..",
        "..DDDDDDDDDDDD..",
        "................",
        "................",
        "................",
    ])


def flare_cartridge():
    return grid([
        "................",
        "......FF........",
        ".....FNNF.......",
        "......NN........",
        ".....RRRR.......",
        ".....RRRR.......",
        ".....RWWR.......",
        ".....RRRR.......",
        ".....RRRR.......",
        ".....RRRR.......",
        ".....RRRR.......",
        ".....AAAA.......",
        "....AAAAAA......",
        "................",
        "................",
        "................",
    ])


def jet_engine():
    return grid([
        "................",
        "................",
        "................",
        "....SSSSSSSS....",
        "...SMMMMMMMMS...",
        "..SMMMMMMMMMMdD.",
        "NNMMMMMMMMMMdKdD",
        "FNMSMSMSMSMMdKKD",
        "FNMMMMMMMMMMdKdD",
        "NNMMMMMMMMMMdKdD",
        "..SMMMMMMMMMMdD.",
        "...SMMMMMMMMS...",
        "....SSSSSSSS....",
        "................",
        "................",
        "................",
    ])


def armor_plate():
    return grid([
        "................",
        "................",
        "...OOOOOOOOOO...",
        "..OOOOOOOOOOOO..",
        "..OmOOOOOOOOmO..",
        "..OOOOOOOOOOOO..",
        "..OOOOOOOOOOOO..",
        "..OOOOOOOOOOOO..",
        "..OOOOOOOOOOOO..",
        "..OOOOOOOOOOOO..",
        "..OOOOOOOOOOOO..",
        "..OmOOOOOOOOmO..",
        "..OOOOOOOOOOOO..",
        "...oooooooooo...",
        "................",
        "................",
    ])


def tank_track():
    return grid([
        "................",
        "................",
        "................",
        "...kKkKkKkKk....",
        "..kKkKkKkKkKk...",
        ".kK.........kK..",
        ".Kk..MM..MM..k..",
        ".kK.MOOMMOOM.Kk.",
        ".Kk.MOOMMOOM.k..",
        ".kK..MM..MM..kK.",
        "..kKkKkKkKkKk...",
        "...kKkKkKkKk....",
        "................",
        "................",
        "................",
        "................",
    ])


def wheel():
    c = blank()
    circle(c, 8, 8, 6.9, "K")
    circle(c, 8, 8, 6.9, "k", r_in=6.0)
    circle(c, 8, 8, 3.6, "O")
    circle(c, 8, 8, 1.3, "d")
    for ang in range(5):
        a = ang * 2 * math.pi / 5 - math.pi / 2
        x, y = int(8 + 2.5 * math.cos(a)), int(8 + 2.5 * math.sin(a))
        c[y][x] = "m"
    return c


def targeting_computer():
    return grid([
        "................",
        "................",
        "..DDDDDDDDDDDD..",
        "..DllllllllllD..",
        "..DllllLlllllD..",
        "..DllLLLLLlllD..",
        "..DlllLlLllllD..",
        "..DllLLLLLlllD..",
        "..DllllLlllllD..",
        "..DllllllllllD..",
        "..DDDDDDDDDDDD..",
        "..DRdYdTdDDMMD..",
        "..DDDDDDDDDDDD..",
        "...m........m...",
        "................",
        "................",
    ])


def orbital_core():
    return grid([
        "................",
        "......QQQQ......",
        ".....QVEEVQ.....",
        "....QVEEEEVQ....",
        "...QVEEFFEEVQ...",
        "..QVEEFFFFEEVQ..",
        "..QVEFFFFFFEVQ..",
        "..QVEFFFFFFEVQ..",
        "..QVEEFFFFEEVQ..",
        "...QVEEFFEEVQ...",
        "....QVEEEEVQ....",
        ".....QVEEVQ.....",
        "......QQQQ......",
        "................",
        "................",
        "................",
    ])


def orbital_remote():
    return grid([
        "..........S.....",
        "..........S.....",
        ".........SES....",
        "..........S.....",
        ".....DDDDDSD....",
        "....DDDDDDDDD...",
        "....DEEEEEEED...",
        "....DElEElEED...",
        "....DEEEEEEED...",
        "....DDDDDDDDD...",
        "....DdDRRDdDD...",
        "....DdDRFRDdD...",
        "....DDDRRDDDD...",
        "....DdTDdDTdD...",
        "....DDDDDDDDD...",
        ".....ddddddd....",
    ])


# ---------------------------------------------------------------------------
# V2 icons
# ---------------------------------------------------------------------------
def gerfaut():
    # top view, nose up: long nose, big cropped-delta wings, twin fins (dark lines), two burners
    return grid([
        ".......SS.......",
        ".......UU.......",
        "......UUUU......",
        "......UCCU......",
        "......UCCU......",
        ".....dUUUUd.....",
        ".....UUUUUU.....",
        "....UUUUUUUU....",
        "...UUUUUUUUUU...",
        "..UUUUUUUUUUUU..",
        ".UUUXUUUUUUXUUU.",
        ".UUUUuUUUUuUUUU.",
        "...UUuUUUUuUU...",
        "..UUUuUUUUuUUU..",
        "..UU.uNUUNu.UU..",
        "......F..F......",
    ])


def marteau():
    # top view: straight full-span wing, engine pods behind it, H tail, gun at the nose
    return grid([
        ".......SS.......",
        ".......JJ.......",
        "......JJJJ......",
        "......JCCJ......",
        "......JCCJ......",
        ".......JJ.......",
        "JJJJJJJJJJJJJJJJ",
        "jJJXJJJJJJJJXJJj",
        ".jjjjjjJJjjjjjj.",
        ".......JJ.......",
        ".....PPJJPP.....",
        ".....PPJJPP.....",
        ".....PPJJPP.....",
        "..jj.NjJJjN.jj..",
        "..jjjjjJJjjjjj..",
        "..j..........j..",
    ])


def corbeau():
    # top view of the flying wing: straight leading edges, double-W saw-tooth trailing edge
    c = blank()
    te = {0: 13, 1: 12, 2: 11, 3: 12, 4: 13, 5: 12, 6: 11, 7: 10}
    for col in range(16):
        x = int(abs(col - 7.5))  # 0..7
        for row in range(3 + x, te[x] + 1):
            c[row][col] = "Z"
    for row, col in ((4, 7), (4, 8), (5, 7), (5, 8)):
        c[row][col] = "C"
    for col in (5, 10):  # engine intakes
        c[7][col] = "z"
    for col in (6, 9):  # nozzle slots on the trailing edge
        c[11][col] = "z"
    return c


def hydre():
    # side view: tracked hull, turret with missile box, radar dish, twin barrels raised
    return grid([
        "..............S.",
        ".............S..",
        "............S..S",
        "..WW.......S..S.",
        "..WW......S..S..",
        "...d.....S..S...",
        "...OOOOOOODD....",
        "..DOOOOOOOO.....",
        "..dOOOOOOOO.....",
        ".OOOOOOOOOOOOOO.",
        "OOOOOOOOOOOOOOOO",
        "kkkkkkkkkkkkkkk.",
        "kOkKOkKOkKOkKOk.",
        ".kkkkkkkkkkkkk..",
        "................",
        "................",
    ])


def taureau():
    # side view: big rear turret, very long barrel with fume extractor and muzzle brake
    return grid([
        "................",
        "................",
        "................",
        "..k.............",
        "..k.............",
        ".hhhhhhh...h..DD",
        ".hhhhhhhhhhhhhDD",
        ".hhhhhhhh..h..DD",
        ".hhhhhhh........",
        "hhhhhhhhhhhhhhh.",
        "hhhhhhhhhhhhhhhh",
        "kkkkkkkkkkkkkkk.",
        "kHkKHkKHkKHkKHk.",
        ".kkkkkkkkkkkkk..",
        "................",
        "................",
    ])


def rocket_pod():
    # front view: olive tube with a yellow rim, six launch tubes around a hub, pylon on top
    c = blank()
    for y in (0, 1):
        for x in range(6, 10):
            c[y][x] = "M"
    circle(c, 8, 8.5, 6.6, "Y")
    circle(c, 8, 8.5, 5.7, "O")
    for k in range(6):
        a = math.radians(30 + 60 * k)
        circle(c, 8 + 3.3 * math.cos(a), 8.5 + 3.3 * math.sin(a), 1.2, "k")
    circle(c, 8, 8.5, 0.8, "D")
    return c


def heavy_gun():
    # side view: drum, seven-barrel cluster held by two clamps, ammo feed
    return grid([
        "................",
        "................",
        "................",
        "................",
        "..DDDDD..D...D..",
        ".DDDDDDSSDSSSDSS",
        ".DDDMDDmmDmmmDmd",
        ".DDDDDDSSDSSSDSS",
        ".DDDMDDmmDmmmDmd",
        ".DDDDDDSSDSSSDSS",
        "..DDDDD..D...D..",
        "...mm...........",
        "..AAAA..........",
        "..AmAmA.........",
        "................",
        "................",
    ])


def cluster_profile(rack=False):
    def prof(s, w):
        if rack and 5 <= s < 9.5 and -3.6 <= w < -2.4:
            return "M"
        if 13 <= s < 14 and abs(w) <= 0.6:
            return "A"  # fuze
        if 10.5 <= s < 13 and abs(w) <= 2.0 * (13.6 - s) / 3.1:
            return "W"
        if 3.5 <= s < 10.5 and abs(w) <= 2.0:
            return "Y" if (4.6 <= s < 5.5 or 6.8 <= s < 7.7 or 9.0 <= s < 9.9) else "W"
        if 2 <= s < 3.5 and abs(w) <= 1.1 + (s - 2) * 0.5:
            return "w"
        if 0.3 <= s < 2.8 and abs(w) <= 2.9 and (abs(w) > 1.9 or abs(w) < 0.6):
            return "w"  # tail fins
        return None
    return prof


def cluster_bomb_rack():
    c = blank()
    diag(c, cluster_profile(rack=True), start=(1.5, 14.5))
    return c


def cluster_bomb():
    c = blank()
    diag(c, cluster_profile(), start=(1.5, 14.5))
    return c


def beacon_profile(rack=False):
    def prof(s, w):
        if rack and 5 <= s < 9.5 and -3.4 <= w < -2.2:
            return "M"
        if 12.6 <= s < 13.8 and abs(w) <= 0.7:
            return "r"  # nose lamp
        if 10.5 <= s < 12.6 and abs(w) <= 1.8 * (13.2 - s) / 2.7:
            return "d"
        if 3.5 <= s < 10.5 and abs(w) <= 1.8:
            if 6.2 <= s < 7.6:
                return "r"
            if 9.0 <= s < 9.7:
                return "Q"
            return "D"
        if 2 <= s < 3.5 and abs(w) <= 1.0 + (s - 2) * 0.5:
            return "d"
        if 0.3 <= s < 2.6 and abs(w) <= 2.7 and (abs(w) > 1.8 or abs(w) < 0.6):
            return "m"
        return None
    return prof


def orbital_beacon_rack():
    c = blank()
    diag(c, beacon_profile(rack=True), start=(1.8, 14.2))
    return c


def orbital_beacon():
    c = blank()
    diag(c, beacon_profile(), start=(1.8, 14.2))
    for x, y in ((12, 1), (14, 3), (11, 0)):  # glow sparks around the lamp
        c[y][x] = "r"
    return c


def rocket():
    c = blank()

    def prof(s, w):
        if 13.2 <= s < 15.0 and abs(w) <= 0.75 * (15.0 - s) / 1.8 + 0.2:
            return "O"
        if 11.4 <= s < 13.2 and abs(w) <= 0.8:
            return "Y" if 12.0 <= s < 12.7 else "O"
        if 2.6 <= s < 11.4 and abs(w) <= 0.7:
            return "o" if 3.4 <= s < 4.2 else "O"
        if 1.6 <= s < 3.6 and abs(w) <= 2.0 and abs(w) > 0.7:
            return "S"  # folding fins
        if 0.6 <= s < 2.6 and abs(w) <= 0.6:
            return "F"
        return None
    diag(c, prof, start=(1.5, 14.5))
    return c


def artillery_shell():
    c = blank()

    def prof(s, w):
        if 14.2 <= s < 15.2 and abs(w) <= 0.5:
            return "S"  # fuze tip
        if 12.8 <= s < 14.2 and abs(w) <= 0.9:
            return "A"  # fuze
        if 9.0 <= s < 12.8 and abs(w) <= 2.2 * (13.6 - s) / 4.6 + 0.3:
            return "Y" if s < 9.9 else "O"
        if 2.6 <= s < 9.0 and abs(w) <= 2.2:
            return "c" if 3.6 <= s < 4.6 else "O"
        if 1.8 <= s < 2.6 and abs(w) <= 2.0:
            return "o"
        return None
    diag(c, prof, start=(1.5, 14.5))
    return c


def stealth_panel():
    # faceted radar-absorbent plate with saw-tooth edges and a diagonal seam
    return grid([
        "................",
        "................",
        "...Z...Z...Z....",
        "..ZZZ.ZZZ.ZZZ...",
        ".ZZZZZZZZZZZZZ..",
        ".qqqqzZZZZZZZZ..",
        ".qqqqqzZZZZZZZ..",
        ".qqqqqqzZZZZZZ..",
        ".qqqqqqqzZZZZZ..",
        ".qqqqqqqqzZZZZ..",
        ".qqqqqqqqqzZZZ..",
        ".ZZZZZZZZZZZZZ..",
        "..ZZZ.ZZZ.ZZZ...",
        "...Z...Z...Z....",
        "................",
        "................",
    ])


def radar_unit():
    # dish antenna with feed on a small pedestal
    c = blank()
    circle(c, 7.5, 6.5, 6.0, "W")
    circle(c, 7.5, 6.5, 4.4, "S", r_in=3.6)
    circle(c, 7.5, 6.5, 1.1, "d")
    for y in range(12, 15):
        for x in range(5, 11):
            c[y][x] = "D"
    c[13][6], c[13][9] = "L", "R"
    c[12][7] = c[12][8] = "d"
    return c


def howitzer_barrel():
    c = blank()

    def prof(s, w):
        if 13.2 <= s < 15.4 and abs(w) <= 1.5:
            return "m" if 13.9 <= s < 14.5 else "D"  # muzzle brake with a vent
        if 7.2 <= s < 9.2 and abs(w) <= 1.2:
            return "M"  # fume extractor
        if 2.8 <= s < 13.2 and abs(w) <= 0.75:
            return "S"
        if 0.4 <= s < 2.8 and abs(w) <= 1.6:
            return "D"  # breech
        return None
    diag(c, prof, start=(1.2, 14.8))
    return c


# ---------------------------------------------------------------------------
# V3 icons
# ---------------------------------------------------------------------------
def frelon():
    # side view, nose right: rotor with yellow tips, stepped canopy, stub wing with a pod, chin gun, skids
    return grid([
        "................",
        "................",
        "YDDDDDDDDDDDDDDY",
        "........D.......",
        ".Yi....IIICC....",
        ".Di...IIIICCCC..",
        ".YiI.IIIIIIICCC.",
        ".IIIIIIIIIIIIIIT",
        "....IIIIIIIIIIII",
        "......iDDDiIIII.",
        ".......IIIIII.DD",
        "........M...M...",
        ".....MMMMMMMMMM.",
        "................",
        "................",
        "................",
    ])


def missile_remote():
    # handheld guidance remote: whip antenna, camera screen with crosshair, joystick and buttons
    return grid([
        "................",
        "..............W.",
        ".............S..",
        "............S...",
        "..DDDDDDDDDDSD..",
        ".DDDDDDDDDDDDDD.",
        ".DLLLLLLLLLLLLD.",
        ".DLlLLLELLLlLLD.",
        ".DLLLLEEELLLLLD.",
        ".DLLlLLELLLLlLD.",
        ".DLLLLLLLLLLLLD.",
        ".DDDDDDDDDDDDDD.",
        ".DdKRKdDDdYdRdD.",
        ".DdDKDdDDdDdDdD.",
        "..dddd....dddd..",
        "................",
    ])


def strike_remote():
    # targeting remote: laser emitter on top, small display, big red button inside a hazard ring
    return grid([
        "................",
        ".......rr.......",
        "......DrrD......",
        "......DDDD......",
        "....OOOOOOOO....",
        "...OOOOOOOOOO...",
        "...OLLLLLLLLO...",
        "...OLlLlLLlLO...",
        "...OOOOOOOOOO...",
        "...OYkYkYkYkO...",
        "...OkRRRRRRYO...",
        "...OYRFRRRRkO...",
        "...OkRRRRRRYO...",
        "...OYkYkYkYkO...",
        "...OOOOOOOOOO...",
        "....oooooooo....",
    ])


# ---------------------------------------------------------------------------
# V4: the 12 special bombs (tail bottom-left, nose top-right like `bomb`) and the airstrike remote
# ---------------------------------------------------------------------------
def capsule(s, s0, s1, r, nose=2.0, tail=1.5):
    """Half-width at s of a body from s0 (tail) to s1 (nose) with elliptic ends; -1 outside."""
    if s < s0 or s >= s1:
        return -1.0
    if s > s1 - nose:
        u = (s - (s1 - nose)) / nose
        return r * math.sqrt(max(0.0, 1 - u * u))
    if s < s0 + tail:
        u = ((s0 + tail) - s) / tail
        return r * math.sqrt(max(0.0, 1 - u * u))
    return r


def cross_fins(s, w, s0, s1, span, core=0.55, inner=None):
    """Side view of a cruciform tail: the two fins seen edge-on (|w| beyond `inner`) and the vertical one
    as a thin line in the middle."""
    aw = abs(w)
    inner = span - 0.9 if inner is None else inner
    return s0 <= s < s1 and aw <= span and (aw > inner or aw < core)


def bomb_icon(prof, start=(1.5, 14.5), extra=()):
    c = blank()
    diag(c, prof, start=start)
    for x, y, m in extra:
        c[y][x] = m
    return c


def nuke_bomb():
    # fat yellow casing, black nose cap and joint band, radiation trefoil, striped box tail
    sc = 9.9  # trefoil centre along the casing

    def prof(s, w):
        aw = abs(w)
        if 0.0 <= s < 3.8 and aw <= 3.1:
            if aw > 2.2 or s < 0.9:
                return "Y" if int(s + aw + 0.5) % 2 == 0 else "b"
            return "b" if aw < 0.55 else None
        h = capsule(s, 3.0, 16.4, 4.0, nose=3.6, tail=2.4)
        if h >= 0 and aw <= h:
            if s >= 14.6:
                return "b"
            if 6.2 <= s < 7.0:
                return "b"
            if abs(s - sc) < 0.6 and aw < 0.6:
                return "b"  # trefoil hub
            for bs, bw in ((1.9, 0.0), (-1.0, 1.65), (-1.0, -1.65)):  # three blades
                if 0 < math.hypot(s - sc - bs, w - bw) < 0.95:
                    return "b"
            return "y"
        return None
    return bomb_icon(prof, start=(3.0, 13.0))


def napalm_bomb():
    # aluminium fire canister: rounded ends, red bands, flame pictogram, stub fins, red igniter
    def prof(s, w):
        aw = abs(w)
        if s >= 14.4 and s < 15.4 and aw <= 0.6:
            return "R"
        h = capsule(s, 1.8, 14.4, 2.3, nose=2.4, tail=1.6)
        if h >= 0 and aw <= h:
            if 4.2 <= s < 5.0 or 11.0 <= s < 11.8:
                return "R"
            return "a"
        if cross_fins(s, w, 0.8, 2.6, 3.0, core=0.0, inner=2.2):
            return "M"
        return None
    return bomb_icon(prof, extra=((8, 8, "N"), (7, 8, "F"), (8, 7, "F"), (9, 8, "N")))


def thermobaric_bomb():
    # dark olive fuel-air bomb, orange rings, white vent band, long standoff probe
    def prof(s, w):
        aw = abs(w)
        if 14.6 <= s < 15.8 and aw <= 0.95:
            return "A"
        if 11.0 <= s < 14.6 and aw <= 0.45:
            return "S"
        h = capsule(s, 2.6, 11.6, 2.6, nose=1.8, tail=1.4)
        if h >= 0 and aw <= h:
            if 4.4 <= s < 5.1 or 9.0 <= s < 9.7:
                return "t"
            if 6.5 <= s < 7.6:
                return "d" if aw < 1.4 and int(w + 9) % 2 == 0 else "W"
            return "o" if aw > h - 0.7 else "O"
        if cross_fins(s, w, 0.5, 3.0, 2.9, inner=2.0):
            return "o"
        return None
    return bomb_icon(prof)


def bunker_buster():
    # long slim penetrator: dark case, pointed steel nose, yellow band, olive tail kit and canards
    def prof(s, w):
        aw = abs(w)
        if 12.6 <= s < 17.4 and aw <= 1.45 * (17.4 - s) / 4.8 + 0.1:
            return "S"
        if 12.0 <= s < 12.6 and aw <= 1.45:
            return "Y"
        if 2.0 <= s < 12.0 and aw <= 1.45:
            return "O" if s < 4.6 else "D"
        if 0.4 <= s < 2.0 and aw <= 1.0:
            return "O"
        if cross_fins(s, w, 0.3, 3.0, 2.7, core=0.0, inner=1.5):
            return "O"
        if 9.4 <= s < 10.4 and 1.45 < aw <= 2.2:
            return "O"
        return None
    return bomb_icon(prof, start=(1.0, 15.0))


def titan_bomb():
    # huge khaki blast bomb filling the icon: olive nose, yellow and black rings, lattice grid fins
    def prof(s, w):
        aw = abs(w)
        if 0.0 <= s < 2.8 and 1.7 <= aw <= 4.1:  # lattice grid fins
            return "k" if (int(s + 0.5) % 2 and int(aw + 0.5) % 2) else "M"
        h = capsule(s, 1.2, 17.6, 3.0, nose=3.2, tail=2.4)
        if h >= 0 and aw <= h:
            if s >= 15.4:
                return "O"
            if 13.2 <= s < 14.0:
                return "Y"
            if 4.6 <= s < 5.4:
                return "b"
            return "H"
        return None
    return bomb_icon(prof, start=(3.0, 13.0))


def emp_bomb():
    # navy casing with three glowing blue coils and a cyan emitter nose
    def prof(s, w):
        aw = abs(w)
        if 13.8 <= s < 14.8 and aw <= 1.0:
            return "E"
        for c0 in (4.2, 7.0, 9.8):
            if c0 <= s < c0 + 1.1 and aw <= 2.9:
                return "e"
        h = capsule(s, 2.4, 14.0, 2.2, nose=2.2, tail=1.4)
        if h >= 0 and aw <= h:
            return "X"
        if cross_fins(s, w, 0.5, 3.0, 2.8, inner=1.9):
            return "d"
        return None
    return bomb_icon(prof)


def singularity_bomb():
    # black caps joined by a cage around a dark core with a glowing violet rim and accretion disc
    def prof(s, w):
        aw = abs(w)
        if 8.0 <= s < 8.8 and aw <= 4.0:
            return "p"
        if 6.0 <= s < 10.8:
            if aw <= 2.0:
                return "v" if (aw < 1.2 and 6.6 <= s < 10.2) else "p"
            if aw <= 2.6:
                return "z"
            return None
        h = capsule(s, 2.4, 14.4, 2.6, nose=3.2, tail=1.6)
        if h >= 0 and aw <= h:
            if 5.4 <= s < 6.0 or 10.8 <= s < 11.4:
                return "p"
            return "z"
        if cross_fins(s, w, 0.5, 3.0, 3.0, inner=2.0):
            return "p" if aw > 2.6 else "z"
        return None
    return bomb_icon(prof)


def cryo_bomb():
    # frosted light-blue casing, navy rings, white frost, icicles hanging below
    frost = {(7, 6), (10, 5), (9, 8), (6, 9), (11, 3)}

    def prof(s, w):
        aw = abs(w)
        h = capsule(s, 2.4, 14.6, 2.4, nose=2.4, tail=1.5)
        if h >= 0 and aw <= h:
            if 4.4 <= s < 5.1 or 11.0 <= s < 11.7:
                return "X"
            return "n"
        if cross_fins(s, w, 0.5, 3.0, 2.9, inner=2.0):
            return "n"
        return None
    c = bomb_icon(prof)
    for x, y in frost:
        if c[y][x] == "n":
            c[y][x] = "W"
    for x, y in ((8, 11), (11, 8), (12, 7)):  # icicles under the casing (below-right side)
        if c[y][x] is None:
            c[y][x] = "C"
    return c


def tesla_bomb():
    # gunmetal tail, copper coil, ceramic insulators, steel electrode ball with cyan sparks
    def prof(s, w):
        aw = abs(w)
        if math.hypot(s - 13.6, w) <= 2.0:
            return "S"
        if 10.6 <= s < 12.0 and aw <= 1.5:
            return "s" if int(s * 2) % 2 == 0 else "w"
        if 5.6 <= s < 10.6 and aw <= 2.7:
            return "c" if int(s * 2) % 2 == 0 else "B"
        h = capsule(s, 2.4, 5.6, 1.9, nose=0.1, tail=1.2)
        if h >= 0 and aw <= h:
            return "D"
        if cross_fins(s, w, 0.5, 3.0, 2.8, inner=1.9):
            return "D"
        return None
    return bomb_icon(prof, extra=((15, 1, "E"), (13, 0, "E"), (15, 4, "E")))


def seismic_bomb():
    # long heavy dark-steel earthquake bomb: long tail cone, red rings, raised ring, long fins
    def prof(s, w):
        aw = abs(w)
        if s < 6.5:
            h = 0.7 + (s - 1.0) * 0.36 if s >= 1.0 else -1
        else:
            h = capsule(s, 6.5, 17.6, 2.7, nose=3.0, tail=0.1)
        if h >= 0 and aw <= h:
            if 12.4 <= s < 13.1 or 7.6 <= s < 8.2:
                return "R"
            return "D"
        if 9.8 <= s < 10.4 and aw <= 3.1:
            return "M"
        if 0.2 <= s < 5.4 and aw <= 3.2 and aw > h + 0.4 and (aw > 2.4 or s < 1.4):
            return "m"
        return None
    return bomb_icon(prof, start=(0.8, 15.2))


def smoke_bomb():
    # grey canister with emission holes and a pale band, smoke puffing from the nose nozzle
    def prof(s, w):
        aw = abs(w)
        if 12.4 <= s < 13.4 and aw <= 1.3:
            return "d"
        h = capsule(s, 2.4, 12.6, 2.3, nose=1.4, tail=1.4)
        if h >= 0 and aw <= h:
            if 7.0 <= s < 7.9:
                return "W"
            if (4.6 <= s < 5.4 or 9.6 <= s < 10.4) and int(w + 9) % 2 == 0 and aw < h - 0.4:
                return "k"
            return "x"
        if cross_fins(s, w, 0.5, 3.0, 2.8, inner=1.9):
            return "m"
        return None
    c = bomb_icon(prof)
    for x, y, m in ((11, 3, "w"), (12, 3, "W"), (12, 2, "W"), (13, 2, "W"), (14, 2, "w"), (12, 1, "w"),
                    (13, 1, "W"), (14, 1, "W"), (15, 1, "w"), (14, 0, "w")):  # smoke cloud from the nozzle
        if c[y][x] is None:
            c[y][x] = m
    return c


def shrapnel_bomb():
    # olive scored casing bristling with steel spikes, yellow band, nose spike
    def prof(s, w):
        aw = abs(w)
        if 13.0 <= s < 15.8 and aw <= 0.45 * (15.8 - s) / 2.8 + 0.2:
            return "S"
        for c0 in (5.8, 8.6, 11.4):
            if 1.6 < aw <= 4.6 and abs(s - c0) <= (0.55 if aw < 3.8 else 0.3):
                return "S"
        h = capsule(s, 2.4, 13.4, 2.3, nose=2.2, tail=1.4)
        if h >= 0 and aw <= h:
            if 4.2 <= s < 4.9:
                return "Y"
            return "o" if (int(s + w) + int(s - w)) % 3 == 0 else "O"
        if cross_fins(s, w, 0.5, 3.0, 2.8, inner=1.9):
            return "o"
        return None
    return bomb_icon(prof)


def airstrike_remote():
    # military radio: whip antenna, green screen with a white jet silhouette, buttons and red call key
    return grid([
        "....R...........",
        "....S...........",
        "....S...........",
        "....S...........",
        "...dDd..........",
        "..OOOOOOOOOOO...",
        "..OLLLLWLLLLO...",
        "..OLWWWWWWWLO...",
        "..OLLLLWLLLLO...",
        "..OLLLWWWLLLO...",
        "..OOOOOOOOOOO...",
        "..OkYkORRRROO...",
        "..OYkYORRRROO...",
        "..OdddOdddddO...",
        "..OOOOOOOOOOO...",
        "...ooooooooo....",
    ])


ICONS = {
    "faucon": faucon, "rhino": rhino, "mule": mule,
    "jet_gun": jet_gun, "missile_pod": missile_pod, "bomb_rack": bomb_rack, "flare_launcher": flare_launcher,
    "missile": missile, "bomb": bomb, "tank_shell": tank_shell, "flare_cartridge": flare_cartridge,
    "jet_engine": jet_engine, "armor_plate": armor_plate, "tank_track": tank_track, "wheel": wheel,
    "targeting_computer": targeting_computer, "orbital_core": orbital_core, "orbital_remote": orbital_remote,
    # V2
    "gerfaut": gerfaut, "marteau": marteau, "corbeau": corbeau, "hydre": hydre, "taureau": taureau,
    "rocket_pod": rocket_pod, "heavy_gun": heavy_gun, "cluster_bomb_rack": cluster_bomb_rack,
    "orbital_beacon_rack": orbital_beacon_rack, "rocket": rocket, "cluster_bomb": cluster_bomb,
    "orbital_beacon": orbital_beacon, "artillery_shell": artillery_shell, "stealth_panel": stealth_panel,
    "radar_unit": radar_unit, "howitzer_barrel": howitzer_barrel,
    # V3
    "frelon": frelon, "missile_remote": missile_remote, "strike_remote": strike_remote,
    # V4
    "nuke_bomb": nuke_bomb, "napalm_bomb": napalm_bomb, "thermobaric_bomb": thermobaric_bomb,
    "bunker_buster": bunker_buster, "titan_bomb": titan_bomb, "emp_bomb": emp_bomb,
    "singularity_bomb": singularity_bomb, "cryo_bomb": cryo_bomb, "tesla_bomb": tesla_bomb,
    "seismic_bomb": seismic_bomb, "smoke_bomb": smoke_bomb, "shrapnel_bomb": shrapnel_bomb,
    "airstrike_remote": airstrike_remote,
}


def main():
    os.makedirs(OUT, exist_ok=True)
    for name, fn in ICONS.items():
        render(fn()).save(os.path.join(OUT, name + ".png"))
    print(f"icons: {len(ICONS)} written to {OUT}")


if __name__ == "__main__":
    main()
