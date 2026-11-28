"""Montage of every Blender preview and item icon (x8), labelled.

Writes docs/previews/contact_sheet.png and docs/previews/icons_x8.png.
"""
import os

from PIL import Image, ImageDraw, ImageFont

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.dirname(os.path.dirname(HERE))
PREV = os.path.join(REPO, "docs", "previews")
ITEMS = os.path.join(REPO, "src", "main", "resources", "assets", "skyforce", "textures", "item")

VEHICLES = ["faucon", "rhino", "mule"]
SMALL = ["jet_gun", "missile_pod", "bomb_rack", "flare_launcher", "missile_projectile", "bomb_projectile",
         "shell_projectile", "orbital_satellite"]
ICONS = ["faucon", "rhino", "mule", "jet_gun", "missile_pod", "bomb_rack", "flare_launcher", "missile", "bomb",
         "tank_shell", "flare_cartridge", "jet_engine", "armor_plate", "tank_track", "wheel", "targeting_computer",
         "orbital_core", "orbital_remote"]
BG = (34, 38, 46)
FG = (230, 232, 236)
DIM = (150, 156, 168)


def font(size):
    try:
        return ImageFont.load_default(size=size)
    except TypeError:  # Pillow < 10.1
        return ImageFont.load_default()


def thumb(path, w, h):
    im = Image.open(path).convert("RGB")
    im.thumbnail((w, h), Image.LANCZOS)
    return im


def icons_sheet(cols=6, scale=8):
    cell = 16 * scale + 24
    rows = (len(ICONS) + cols - 1) // cols
    img = Image.new("RGB", (cols * cell + 24, rows * (cell + 22) + 24), BG)
    d = ImageDraw.Draw(img)
    f = font(14)
    for k, name in enumerate(ICONS):
        x, y = 12 + (k % cols) * cell, 12 + (k // cols) * (cell + 22)
        d.rectangle([x + 4, y + 4, x + cell - 8, y + cell - 8], fill=(52, 58, 70))
        ic = Image.open(os.path.join(ITEMS, name + ".png")).convert("RGBA").resize((16 * scale, 16 * scale), Image.NEAREST)
        img.paste(ic, (x + 12 - 6, y + 12 - 6), ic)
        d.text((x + 6, y + cell - 4), name, fill=FG, font=f)
    return img


def compress_previews():
    """Blender writes 24-bit PNGs (~500 KB); a 256-colour palette keeps them light for git."""
    for name in os.listdir(PREV):
        p = os.path.join(PREV, name)
        if name.endswith(".png"):
            im = Image.open(p)
            if im.mode != "P":
                im.convert("RGB").quantize(256, dither=Image.Dither.NONE).save(p, optimize=True)


def main():
    compress_previews()
    W = 1600
    title, sub = font(30), font(18)
    vw, vh = 380, 285
    sw, sh = 190, 143
    icons = icons_sheet()
    icons.save(os.path.join(PREV, "icons_x8.png"))
    H = 70 + len(VEHICLES) * (vh + 34) + 2 * (sh + 30) + 50 + icons.height + 20
    img = Image.new("RGB", (W, H), BG)
    d = ImageDraw.Draw(img)
    d.text((20, 18), "SkyForce Warfare V1 - modeles Blender (style cubique) et icones", fill=FG, font=title)
    y = 70
    for v in VEHICLES:
        d.text((20, y), v, fill=FG, font=sub)
        for k, view in enumerate(("front34", "rear34", "side", "top")):
            img.paste(thumb(os.path.join(PREV, f"{v}_{view}.png"), vw, vh), (20 + k * (vw + 10), y + 24))
        y += vh + 34
    for row in (SMALL[:4], SMALL[4:]):
        for k, m in enumerate(row):
            x = 20 + k * 2 * (sw + 5)
            d.text((x, y), m, fill=DIM, font=font(15))
            img.paste(thumb(os.path.join(PREV, f"{m}_front34.png"), sw, sh), (x, y + 20))
            img.paste(thumb(os.path.join(PREV, f"{m}_rear34.png"), sw, sh), (x + sw + 4, y + 20))
        y += sh + 30
    d.text((20, y + 10), "Icones d'objets 16x16 (x8)", fill=FG, font=sub)
    img.paste(icons, (20, y + 40))
    img.quantize(256, dither=Image.Dither.NONE).save(os.path.join(PREV, "contact_sheet.png"), optimize=True)
    print("contact sheet:", os.path.join(PREV, "contact_sheet.png"))


if __name__ == "__main__":
    main()
