"""docs/previews/contact_sheet_v5.png: the six V5 space-weapon models (renders from build_scene.py and
preview_v5.py) plus their pixel-art textures. python tools/blender/contact_sheet_v5.py"""
import os

from PIL import Image, ImageDraw, ImageFont

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.dirname(os.path.dirname(HERE))
PREV = os.path.join(REPO, "docs", "previews")
TEX = os.path.join(REPO, "src", "main", "resources", "assets", "skyforce", "textures", "entity")
W, PAD, BG, FG, DIM = 1600, 12, (30, 33, 38), (235, 238, 240), (150, 158, 166)

SECTIONS = [
    ("a. Vaisseau-mere alien (mothership) - rendu x7 = ~75 x 80 blocs", [
        ("mothership_belly", "dessous (vu du sol)"), ("mothership_bottom", "dessous"), ("mothership_front34", "3/4 avant"),
        ("mothership_top34", "3/4 arriere"), ("mothership_side", "profil"), ("mothership_top", "dessus")]),
    ("Echelle : vaisseau-mere x7, roche x5, Faucon (jet V1) et joueur 1,8 bloc", [
        ("v5_lineup_scale", "a l'echelle de rendu conseillee"), ("v5_ground_pov", "vue d'un joueur sous le vaisseau")]),
    ("b. Frappe planetaire (meteor_rock) - rendu x5 = ~15 x 19 blocs", [
        ("meteor_rock_front34", "3/4 avant (face d'entree, veines de magma)"), ("meteor_rock_rear34", "3/4 arriere"),
        ("meteor_rock_below", "vue du sol (descente)"), ("meteor_rock_lead", "de face")]),
    ("e./f. Missiles (echelle 1) et station du canon de Jupiter", [
        ("cruise_missile_front34", "missile de croisiere"), ("cruise_missile_rear34", "booster + ailes"),
        ("mirv_missile_front34", "ICBM 3 etages"), ("mirv_missile_rear34", "4 tuyeres, coiffe en 2 moities"),
        ("mirv_warhead_front34", "ogive de rentree"), ("mirv_warhead_rear34", "ogive (arriere)"),
        ("jupiter_station_front34", "station : canon plasma"), ("jupiter_station_rear34", "station (arriere)"),
        ("v5_lineup_small", "tailles reelles a cote du joueur")]),
]
TEXTURES = ["mothership", "meteor_rock", "cruise_missile", "mirv_missile", "mirv_warhead", "jupiter_station"]


def font(size):
    for name in ("segoeui.ttf", "arial.ttf", "DejaVuSans.ttf"):
        try:
            return ImageFont.truetype(name, size)
        except OSError:
            pass
    return ImageFont.load_default()


def compress_previews():
    """Same as tools/textures/contact_sheet.py: Blender's 24-bit PNGs become 256-colour palettes (light in git)."""
    names = [n for _, items in SECTIONS for n, _ in items] + [f"{m}_{v}" for m in TEXTURES for v in ("front34", "rear34")]
    for name in names:
        p = os.path.join(PREV, name + ".png")
        if os.path.exists(p):
            im = Image.open(p)
            if im.mode != "P":
                im.convert("RGB").quantize(256, dither=Image.Dither.NONE).save(p, optimize=True)


def main():
    compress_previews()
    title_f, head_f, lab_f = font(26), font(20), font(15)
    blocks = []  # (kind, payload)
    for head, items in SECTIONS:
        imgs = []
        for name, label in items:
            path = os.path.join(PREV, name + ".png")
            if os.path.exists(path):
                imgs.append((Image.open(path).convert("RGB"), f"{name} - {label}"))
        blocks.append((head, imgs))
    cols_for = {2: 2, 4: 4}
    y = 60
    canvas_parts = []
    for head, imgs in blocks:
        canvas_parts.append(("head", head, y))
        y += 34
        cols = cols_for.get(len(imgs), 3)
        tw = (W - PAD * (cols + 1)) // cols
        for r in range(0, len(imgs), cols):
            row = imgs[r:r + cols]
            th = max(int(im.height * tw / im.width) for im, _ in row)
            for c, (im, lab) in enumerate(row):
                canvas_parts.append(("img", im.resize((tw, int(im.height * tw / im.width)), Image.LANCZOS),
                                     (PAD + c * (tw + PAD), y), lab))
            y += th + 26
        y += 8
    canvas_parts.append(("head", "Textures pixel-art (1 texel = 1 px modele, x8 ici)", y))
    y += 34
    x0, rowh = PAD, 0
    for mid in TEXTURES:
        t = Image.open(os.path.join(TEX, mid + ".png")).convert("RGBA")
        k = max(1, min(8, (W - 2 * PAD) // t.width, 360 // t.height))
        t = t.resize((t.width * k, t.height * k), Image.NEAREST)
        if x0 + t.width > W - PAD:
            x0, y = PAD, y + rowh + 26
            rowh = 0
        canvas_parts.append(("img", t, (x0, y), f"{mid}.png {t.width // k}x{t.height // k}"))
        x0 += t.width + PAD
        rowh = max(rowh, t.height)
    y += rowh + 40
    sheet = Image.new("RGB", (W, y), BG)
    d = ImageDraw.Draw(sheet)
    d.text((PAD, 16), "SkyForce Warfare V5 - armes spatiales : modeles Blender (style cubique, nez +Z) et textures",
           fill=FG, font=title_f)
    for part in canvas_parts:
        if part[0] == "head":
            d.text((PAD, part[2]), part[1], fill=FG, font=head_f)
        else:
            _, im, (px, py), lab = part
            if im.mode == "RGBA":
                checker = Image.new("RGB", im.size, (60, 64, 70))
                checker.paste(im, (0, 0), im)
                im = checker
            sheet.paste(im, (px, py))
            d.text((px, py + im.height + 4), lab, fill=DIM, font=lab_f)
    out = os.path.join(PREV, "contact_sheet_v5.png")
    sheet.save(out, optimize=True)
    print("wrote", out, sheet.size)


if __name__ == "__main__":
    main()
