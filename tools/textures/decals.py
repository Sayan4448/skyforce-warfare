"""Pixel decals projected in world space onto model faces (original SkyForce insignia, numbers).

Bitmaps are lists of strings (palette letters, "." = transparent). V3: a Bitmap also knows how to redraw
itself for a scaled model (Bitmap.at(scale)): roundels switch to a bigger hand-drawn size, numbers to a
5x7 font, so insignia keep their proportions on a model scaled by Model.apply_scale without blurry
nearest-neighbour upscaling.
"""
from materials import hx

PAL = {"W": hx("f2f2ec"), "N": hx("1c2f59"), "Y": hx("f0c23a"), "O": hx("1a1c1f"),
       # V2 low-visibility greys (stealth jet), warning red
       "g": hx("7d858d"), "d": hx("2a2f35"), "m": hx("4c535b"), "R": hx("b0201a"),
       # V3 hornet badge (Frelon): amber body, black stripes and eyes, pale wings
       "A": hx("e8a419"), "B": hx("141414"), "w": hx("cfd8de")}
LOWVIS = {"W": "g", "N": "d", "Y": "m", "O": "d"}


class Bitmap(list):
    """Rows of palette letters. make(scale) -> rows redraws it for a model scaled by `scale`."""

    def __init__(self, rows, make=None):
        super().__init__(rows)
        self.make = make

    def at(self, scale):
        if abs(scale - 1.0) < 1e-6:
            return list(self)
        if self.make is not None:
            return list(self.make(scale))
        return nearest(self, scale)


def nearest(rows, scale):
    """Fallback: nearest-neighbour resample (only for bitmaps without a hand-drawn bigger size)."""
    h, w = len(rows), len(rows[0])
    H, W = max(1, round(h * scale)), max(1, round(w * scale))
    return ["".join(rows[min(h - 1, int(y / scale))][min(w - 1, int(x / scale))] for x in range(W))
            for y in range(H)]


def recolor(bitmap, mapping):
    """Same bitmap with palette letters swapped (e.g. LOWVIS for a low-visibility roundel)."""
    rows = ["".join(mapping.get(ch, ch) for ch in row) for row in bitmap]
    src = bitmap if isinstance(bitmap, Bitmap) else Bitmap(bitmap)
    return Bitmap(rows, lambda s: recolor(src.at(s), mapping))


# SkyForce roundel: navy disc, white ring, yellow falcon chevron. Original design, no national colours.
_ROUNDELS = {}


def _roundel_at(diameter):
    def make(scale):
        want = diameter * scale
        best = min(_ROUNDELS, key=lambda n: (abs(n - want), -n))
        return _ROUNDELS[best]
    return make


def _roundel(rows):
    _ROUNDELS[len(rows)] = list(rows)
    return Bitmap(rows, _roundel_at(len(rows)))


ROUNDEL_17 = _roundel([
    "......WWWWW......",
    "....WWNNNNNWW....",
    "...WNNNNNNNNNW...",
    "..WNNNNNNNNNNNW..",
    ".WNNNNNNYNNNNNNW.",
    ".WNNNNNYYYNNNNNW.",
    "WNNNNNYYYYYNNNNNW",
    "WNNNNYYYNYYYNNNNW",
    "WNNNYYYNNNYYYNNNW",
    "WNNYYYNNNNNYYYNNW",
    "WNNYYNNNNNNNYYNNW",
    ".WNYNNNNNNNNNYNW.",
    ".WNNNNNNNNNNNNNW.",
    "..WNNNNNNNNNNNW..",
    "...WNNNNNNNNNW...",
    "....WWNNNNNWW....",
    "......WWWWW......",
])
ROUNDEL_13 = _roundel([
    "....WWWWW....",
    "..WWNNNNNWW..",
    ".WNNNNNNNNNW.",
    ".WNNNNYNNNNW.",
    "WNNNNYYYNNNNW",
    "WNNNYYNYYNNNW",
    "WNNYYNNNYYNNW",
    "WNYYNNNNNYYNW",
    "WNYNNNNNNNYNW",
    ".WNNNNNNNNNW.",
    ".WNNNNNNNNNW.",
    "..WWNNNNNWW..",
    "....WWWWW....",
])
ROUNDEL_11 = _roundel([
    "...WWWWW...",
    "..WNNNNNW..",
    ".WNNNNNNNW.",
    "WNNNNYNNNNW",
    "WNNNYYYNNNW",
    "WNNYYNYYNNW",
    "WNYYNNNYYNW",
    "WNYNNNNNYNW",
    ".WNNNNNNNW.",
    "..WNNNNNW..",
    "...WWWWW...",
])
ROUNDEL_9 = _roundel([
    "..WWWWW..",
    ".WNNNNNW.",
    "WNNNYNNNW",
    "WNNYYYNNW",
    "WNYYNYYNW",
    "WNYNNNYNW",
    "WNNNNNNNW",
    ".WNNNNNW.",
    "..WWWWW..",
])
ROUNDEL_7 = _roundel([
    ".WWWWW.",
    "WNNYNNW",
    "WNYYYNW",
    "WYYNYYW",
    "WYNNNYW",
    "WNNNNNW",
    ".WWWWW.",
])
_BOLT_8 = [
    ".....YYY",
    "....YYY.",
    "...YYY..",
    "..YYYYYY",
    "...YYYY.",
    "...YYY..",
    "..YYY...",
    ".YYY....",
    "YYY.....",
]
BOLT = Bitmap([
    "...YY",
    "..YY.",
    ".YYYY",
    "..YY.",
    ".YY..",
    "YY...",
], lambda s: _BOLT_8 if s > 1.3 else nearest(BOLT, s))

# Frelon badge: a stylised hornet seen from above (amber/black striped abdomen, pale wings), original art.
HORNET_11 = Bitmap([
    "....B.B....",
    ".....B.....",
    "....AAA....",
    "ww.ABABA.ww",
    "wwwAAAAAwww",
    ".wwBBBBBww.",
    "...AAAAA...",
    "...BBBBB...",
    "....AAA....",
    "....BBB....",
    ".....B.....",
])

DIGITS = {
    "0": ["111", "101", "101", "101", "111"], "1": ["010", "110", "010", "010", "111"],
    "2": ["111", "001", "111", "100", "111"], "3": ["111", "001", "111", "001", "111"],
    "4": ["101", "101", "111", "001", "001"], "5": ["111", "100", "111", "001", "111"],
    "6": ["111", "100", "111", "101", "111"], "7": ["111", "001", "001", "010", "010"],
    "8": ["111", "101", "111", "101", "111"], "9": ["111", "101", "111", "001", "111"],
}
# 5x7 stencil-style digits for scaled models (V3) and the Frelon
DIGITS_5X7 = {
    "0": ["01110", "10001", "10001", "10001", "10001", "10001", "01110"],
    "1": ["00100", "01100", "00100", "00100", "00100", "00100", "01110"],
    "2": ["01110", "10001", "00001", "00010", "00100", "01000", "11111"],
    "3": ["11110", "00001", "00001", "01110", "00001", "00001", "11110"],
    "4": ["00010", "00110", "01010", "10010", "11111", "00010", "00010"],
    "5": ["11111", "10000", "11110", "00001", "00001", "10001", "01110"],
    "6": ["01110", "10000", "10000", "11110", "10001", "10001", "01110"],
    "7": ["11111", "00001", "00010", "00100", "01000", "01000", "01000"],
    "8": ["01110", "10001", "10001", "01110", "10001", "10001", "01110"],
    "9": ["01110", "10001", "10001", "01111", "00001", "00001", "01110"],
}


def _text_rows(text, fg, outline, font):
    cols = []
    gh = len(next(iter(font.values())))
    for n, ch in enumerate(text):
        if n:
            cols.append("." * gh)
        g = font[ch]
        for c in range(len(g[0])):
            cols.append("".join(fg if g[r][c] == "1" else "." for r in range(gh)))
    w, h = len(cols) + 2, gh + 2
    grid = [["." for _ in range(w)] for _ in range(h)]
    for x, col in enumerate(cols):
        for y, ch in enumerate(col):
            if ch != ".":
                grid[y + 1][x + 1] = ch
    if outline:
        for y in range(h):
            for x in range(w):
                if grid[y][x] == "." and any(
                        0 <= y + dy < h and 0 <= x + dx < w and grid[y + dy][x + dx] == fg
                        for dy in (-1, 0, 1) for dx in (-1, 0, 1)):
                    grid[y][x] = outline
    return ["".join(r) for r in grid]


def text_bitmap(text, fg="W", outline="O", big=False):
    """Number decal: 3x5 digits (5x7 when big, or when the model is scaled by 1.4 or more)."""
    small = _text_rows(text, fg, outline, DIGITS_5X7 if big else DIGITS)
    return Bitmap(small, lambda s: _text_rows(text, fg, outline, DIGITS_5X7 if (big or s >= 1.4) else DIGITS))


def _apply_flips(rows, flipv, fliph):
    rows = list(rows)
    if flipv:
        rows = rows[::-1]
    if fliph:
        rows = [r[::-1] for r in rows]
    return rows


def decal(bitmap, center, face, tol=1.6, flipv=False, fliph=False, only=None):
    """Decal spec. `only` optionally restricts to element names containing that substring."""
    src = bitmap if isinstance(bitmap, Bitmap) else Bitmap(bitmap)
    return {"rows": _apply_flips(src, flipv, fliph), "center": tuple(center), "face": face, "tol": tol,
            "only": only, "src": src, "flipv": flipv, "fliph": fliph}


def scaled(d, s):
    """The decal for a model scaled by s: same place on the (bigger) surface, redrawn bitmap."""
    out = dict(d)
    out["center"] = tuple(c * s for c in d["center"])
    out["tol"] = d["tol"] * s
    out["rows"] = _apply_flips(d["src"].at(s), d["flipv"], d["fliph"])
    return out


# ---------------------------------------------------------------------------
# V4 special bomb markings (drawn at their final texel size: the scaled model reuses the same rows)
# ---------------------------------------------------------------------------
def fixed(rows):
    """A bitmap that keeps its texel size whatever the model scale (art drawn for the scaled model)."""
    rows = list(rows)
    return Bitmap(rows, lambda s: rows)


TREFOIL = fixed([  # nuke: radiation trefoil (black blades and hub on a yellow disc), original pixel art
    "....YYYYY....",
    "..YYYYYYYYY..",
    ".YOOYYYYYOOY.",
    ".YOOOYYYOOOY.",
    "YOOOOYYYOOOOY",
    "YOOOOYOYOOOOY",
    "YYYYYOOOYYYYY",
    "YYYYYYOYYYYYY",
    "YYYYYYYYYYYYY",
    ".YYYYOOOYYYY.",
    ".YYYOOOOOYYY.",
    "..YYOOOOOYY..",
    "....YYYYY....",
])

FLAME = fixed([  # napalm: flame pictogram
    "....R....",
    "...RR....",
    "...RAR..R",
    "..RAAR.RR",
    ".RAAYAR.R",
    ".RAYYAAR.",
    "RAYYWYAR.",
    "RAYWWYAR.",
    ".RAYYAR..",
    "..RRRR...",
])

SNOWFLAKE = fixed([  # cryo
    "....N....",
    ".N.NNN.N.",
    "..N.N.N..",
    ".N.NNN.N.",
    "NNNNWNNNN",
    ".N.NNN.N.",
    "..N.N.N..",
    ".N.NNN.N.",
    "....N....",
])

BOLT_FIXED = fixed(_BOLT_8)  # Tesla: yellow lightning bolt

PULSE = fixed([  # EMP: wave pulse in a white ring
    "..WWWWW..",
    ".W.....W.",
    "W.......W",
    "W..Y....W",
    "WYY.Y.YYW",
    "W....Y..W",
    "W.......W",
    ".W.....W.",
    "..WWWWW..",
])
