"""docs/previews/contact_sheet_v6.png: every model's front 3/4 preview (V6 detail pass), 6 per row, labelled.

  python tools/blender/contact_sheet_v6.py      (after build_assets.ps1 / build_v5.py rendered the previews)
"""
import os

from PIL import Image, ImageDraw, ImageFont

REPO = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
PREV = os.path.join(REPO, "docs", "previews")
OBJ = os.path.join(REPO, "src", "main", "resources", "assets", "skyforce", "objects")
CELL, COLS, LABEL = (320, 240), 6, 22


def main():
    ids = sorted(f[:-8] for f in os.listdir(OBJ) if f.endswith(".bbmodel"))
    ids = [i for i in ids if os.path.exists(os.path.join(PREV, i + "_front34.png"))]
    rows = (len(ids) + COLS - 1) // COLS
    sheet = Image.new("RGB", (COLS * CELL[0], rows * (CELL[1] + LABEL)), (24, 26, 30))
    try:
        font = ImageFont.truetype("arial.ttf", 15)
    except OSError:
        font = ImageFont.load_default()
    d = ImageDraw.Draw(sheet)
    for k, mid in enumerate(ids):
        im = Image.open(os.path.join(PREV, mid + "_front34.png")).convert("RGB")
        im.thumbnail(CELL)
        x, y = (k % COLS) * CELL[0], (k // COLS) * (CELL[1] + LABEL)
        sheet.paste(im, (x + (CELL[0] - im.width) // 2, y + LABEL))
        d.text((x + 6, y + 3), mid, fill=(220, 224, 230), font=font)
    out = os.path.join(PREV, "contact_sheet_v6.png")
    sheet.save(out, optimize=True)
    print(f"contact sheet: {len(ids)} models -> {out}")


if __name__ == "__main__":
    main()
