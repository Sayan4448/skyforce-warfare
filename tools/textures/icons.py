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
}
# letters that keep their tone (no edge shading): glows, screens, lights
FLAT = set("NFELlY")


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


ICONS = {
    "faucon": faucon, "rhino": rhino, "mule": mule,
    "jet_gun": jet_gun, "missile_pod": missile_pod, "bomb_rack": bomb_rack, "flare_launcher": flare_launcher,
    "missile": missile, "bomb": bomb, "tank_shell": tank_shell, "flare_cartridge": flare_cartridge,
    "jet_engine": jet_engine, "armor_plate": armor_plate, "tank_track": tank_track, "wheel": wheel,
    "targeting_computer": targeting_computer, "orbital_core": orbital_core, "orbital_remote": orbital_remote,
}


def main():
    os.makedirs(OUT, exist_ok=True)
    for name, fn in ICONS.items():
        render(fn()).save(os.path.join(OUT, name + ".png"))
    print(f"icons: {len(ICONS)} written to {OUT}")


if __name__ == "__main__":
    main()
