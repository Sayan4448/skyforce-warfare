"""Pixel decals projected in world space onto model faces (original SkyForce insignia, numbers)."""
from materials import hx

PAL = {"W": hx("f2f2ec"), "N": hx("1c2f59"), "Y": hx("f0c23a"), "O": hx("1a1c1f"),
       # V2 low-visibility greys (stealth jet), warning red
       "g": hx("7d858d"), "d": hx("2a2f35"), "m": hx("4c535b"), "R": hx("b0201a")}
LOWVIS = {"W": "g", "N": "d", "Y": "m", "O": "d"}


def recolor(bitmap, mapping):
    """Same bitmap with palette letters swapped (e.g. LOWVIS for a low-visibility roundel)."""
    return ["".join(mapping.get(ch, ch) for ch in row) for row in bitmap]

# SkyForce roundel: navy disc, white ring, yellow falcon chevron. Original design, no national colours.
ROUNDEL_11 = [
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
]
ROUNDEL_9 = [
    "..WWWWW..",
    ".WNNNNNW.",
    "WNNNYNNNW",
    "WNNYYYNNW",
    "WNYYNYYNW",
    "WNYNNNYNW",
    "WNNNNNNNW",
    ".WNNNNNW.",
    "..WWWWW..",
]
ROUNDEL_7 = [
    ".WWWWW.",
    "WNNYNNW",
    "WNYYYNW",
    "WYYNYYW",
    "WYNNNYW",
    "WNNNNNW",
    ".WWWWW.",
]
BOLT = [
    "...YY",
    "..YY.",
    ".YYYY",
    "..YY.",
    ".YY..",
    "YY...",
]

DIGITS = {
    "0": ["111", "101", "101", "101", "111"], "1": ["010", "110", "010", "010", "111"],
    "2": ["111", "001", "111", "100", "111"], "3": ["111", "001", "111", "001", "111"],
    "4": ["101", "101", "111", "001", "001"], "5": ["111", "100", "111", "001", "111"],
    "6": ["111", "100", "111", "101", "111"], "7": ["111", "001", "001", "010", "010"],
    "8": ["111", "101", "111", "101", "111"], "9": ["111", "101", "111", "001", "111"],
}


def text_bitmap(text, fg="W", outline="O"):
    cols = []
    for n, ch in enumerate(text):
        if n:
            cols.append("." * 5)
        g = DIGITS[ch]
        for c in range(3):
            cols.append("".join(fg if g[r][c] == "1" else "." for r in range(5)))
    w, h = len(cols) + 2, 7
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


def decal(bitmap, center, face, tol=1.6, flipv=False, fliph=False, only=None):
    """Decal spec. `only` optionally restricts to element names containing that substring."""
    rows = list(bitmap)
    if flipv:
        rows = rows[::-1]
    if fliph:
        rows = [r[::-1] for r in rows]
    return {"rows": rows, "center": tuple(center), "face": face, "tol": tol, "only": only}
