"""Montage of every Blender preview (V1 to V4) and item icon (x8), labelled.

Writes docs/previews/contact_sheet.png and docs/previews/icons_x8.png.
"""
import os

from PIL import Image, ImageDraw, ImageFont

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.dirname(os.path.dirname(HERE))
PREV = os.path.join(REPO, "docs", "previews")
ITEMS = os.path.join(REPO, "src", "main", "resources", "assets", "skyforce", "textures", "item")

VEHICLES = [("V1", ["faucon", "rhino", "mule"]), ("V2", ["gerfaut", "marteau", "corbeau", "hydre", "taureau"]),
            ("V3", ["frelon"])]
ARMED = ["faucon", "gerfaut", "marteau", "corbeau", "frelon"]
# V3 crew check: stand-in seated player at the JSON seats (close-up, side, first-person view)
CREW = ["faucon", "gerfaut", "marteau", "corbeau", "frelon"]
SMALL = ["jet_gun", "missile_pod", "bomb_rack", "flare_launcher", "missile_projectile", "bomb_projectile",
         "shell_projectile", "orbital_satellite",
         # V2
         "rocket_pod", "heavy_gun", "cluster_bomb_rack", "orbital_beacon_rack", "rocket_projectile",
         "bomblet_projectile", "beacon_projectile", "artillery_shell_projectile", "cluster_bomb_projectile"]
ICONS = ["faucon", "rhino", "mule", "jet_gun", "missile_pod", "bomb_rack", "flare_launcher", "missile", "bomb",
         "tank_shell", "flare_cartridge", "jet_engine", "armor_plate", "tank_track", "wheel", "targeting_computer",
         "orbital_core", "orbital_remote",
         # V2
         "gerfaut", "marteau", "corbeau", "hydre", "taureau", "rocket_pod", "heavy_gun", "cluster_bomb_rack",
         "orbital_beacon_rack", "rocket", "cluster_bomb", "orbital_beacon", "artillery_shell", "stealth_panel",
         "radar_unit", "howitzer_barrel",
         # V3
         "frelon", "missile_remote", "strike_remote",
         # V4
         "nuke_bomb", "napalm_bomb", "thermobaric_bomb", "bunker_buster", "titan_bomb", "emp_bomb",
         "singularity_bomb", "cryo_bomb", "tesla_bomb", "seismic_bomb", "smoke_bomb", "shrapnel_bomb",
         "airstrike_remote"]
# V4 special bombs (specs/bombs_v4.py) and their size lineup (preview_bombs.py)
BOMBS_V4 = [f"{b}_projectile" for b in (
    "nuke_bomb", "napalm_bomb", "thermobaric_bomb", "bunker_buster", "titan_bomb", "emp_bomb",
    "singularity_bomb", "cryo_bomb", "tesla_bomb", "seismic_bomb", "smoke_bomb", "shrapnel_bomb")]
LINEUP = ["bombs_v4_lineup_top", "bombs_v4_lineup_front34"]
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


def icons_sheet(cols=9, scale=8):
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
        # the two showcase sheets stay full colour: a palette drops rare icon colours
        if name.endswith(".png") and name not in ("contact_sheet.png", "icons_x8.png"):
            im = Image.open(p)
            if im.mode != "P":
                im.convert("RGB").quantize(256, dither=Image.Dither.NONE).save(p, optimize=True)


def main():
    compress_previews()
    W = 1600
    title, sub = font(30), font(18)
    vw, vh = 380, 285
    aw, ah = 380, 285
    sw, sh = 190, 143
    icons = icons_sheet()
    icons.save(os.path.join(PREV, "icons_x8.png"))
    armed = [j for j in ARMED if os.path.exists(os.path.join(PREV, f"{j}_armed_front34.png"))]
    n_veh = sum(len(v) for _, v in VEHICLES)
    crew = [c for c in CREW if os.path.exists(os.path.join(PREV, f"{c}_pov.png"))]
    bombs = [b for b in BOMBS_V4 if os.path.exists(os.path.join(PREV, f"{b}_front34.png"))]
    lineup = [v for v in LINEUP if os.path.exists(os.path.join(PREV, v + ".png"))]
    lw, lh = 775, 581
    H = (70 + len(VEHICLES) * 40 + n_veh * (vh + 34) + 40 + len(crew) * (vh + 34)
         + 40 + ((len(armed) + 1) // 2) * (ah + 34)
         + 40 + ((len(SMALL) + 3) // 4) * (sh + 30)
         + 40 + ((len(bombs) + 3) // 4) * (sh + 30) + (lh + 34 if lineup else 0)
         + 50 + icons.height + 20)
    img = Image.new("RGB", (W, H), BG)
    d = ImageDraw.Draw(img)
    d.text((20, 18), "SkyForce Warfare V1 a V4 - modeles Blender (style cubique, echelle V3) et icones",
           fill=FG, font=title)
    y = 70
    for version, vehicles in VEHICLES:
        d.text((20, y + 6), f"Vehicules {version}", fill=FG, font=font(24))
        y += 40
        for v in vehicles:
            d.text((20, y), v, fill=FG, font=sub)
            for k, view in enumerate(("front34", "rear34", "side", "top")):
                img.paste(thumb(os.path.join(PREV, f"{v}_{view}.png"), vw, vh), (20 + k * (vw + 10), y + 24))
            y += vh + 34
    d.text((20, y + 6), "V3 : joueur assis (silhouette vanilla) dans les cockpits - pres, cote, vue 1re personne",
           fill=FG, font=font(24))
    y += 40
    for c in crew:
        d.text((20, y), c, fill=FG, font=sub)
        views = [f"{c}_pilot_close", f"{c}_pilot_side", f"{c}_pov"]
        if os.path.exists(os.path.join(PREV, f"{c}_pov_2.png")):
            views.append(f"{c}_pov_2")
        else:
            views.append(f"{c}_pilot_front34")
        for k, v in enumerate(views):
            img.paste(thumb(os.path.join(PREV, v + ".png"), vw, vh), (20 + k * (vw + 10), y + 24))
        y += vh + 34
    d.text((20, y + 6), "Aeronefs armes (modeles d'armes aux points d'emport du contrat)", fill=FG, font=font(24))
    y += 40
    for r in range(0, len(armed), 2):
        for c, j in enumerate(armed[r:r + 2]):
            x = 20 + c * 2 * (aw + 10)
            d.text((x, y), f"{j} arme", fill=FG, font=sub)
            for k, view in enumerate(("front34", "side")):
                img.paste(thumb(os.path.join(PREV, f"{j}_armed_{view}.png"), aw, ah), (x + k * (aw + 10), y + 24))
        y += ah + 34
    d.text((20, y + 6), "Armes et projectiles (V1 puis V2)", fill=FG, font=font(24))
    y += 40
    for r in range(0, len(SMALL), 4):
        for k, m in enumerate(SMALL[r:r + 4]):
            x = 20 + k * 2 * (sw + 5)
            d.text((x, y), m, fill=DIM, font=font(15))
            img.paste(thumb(os.path.join(PREV, f"{m}_front34.png"), sw, sh), (x, y + 20))
            img.paste(thumb(os.path.join(PREV, f"{m}_rear34.png"), sw, sh), (x + sw + 4, y + 20))
        y += sh + 30
    d.text((20, y + 6), "V4 : les 12 bombes speciales (projectiles x1.25, nez +Z)", fill=FG, font=font(24))
    y += 40
    for r in range(0, len(bombs), 4):
        for k, m in enumerate(bombs[r:r + 4]):
            x = 20 + k * 2 * (sw + 5)
            d.text((x, y), m, fill=DIM, font=font(15))
            img.paste(thumb(os.path.join(PREV, f"{m}_front34.png"), sw, sh), (x, y + 20))
            img.paste(thumb(os.path.join(PREV, f"{m}_rear34.png"), sw, sh), (x + sw + 4, y + 20))
        y += sh + 30
    if lineup:
        d.text((20, y), "Tailles reelles : bombe classique puis les 12 (vue de dessus, vue 3/4)", fill=FG, font=sub)
        for k, v in enumerate(lineup):
            img.paste(thumb(os.path.join(PREV, v + ".png"), lw, lh), (20 + k * (lw + 10), y + 24))
        y += lh + 34
    d.text((20, y + 10), "Icones d'objets 16x16 (x8)", fill=FG, font=sub)
    img.paste(icons, (20, y + 40))
    img.save(os.path.join(PREV, "contact_sheet.png"), optimize=True)
    print("contact sheet:", os.path.join(PREV, "contact_sheet.png"), img.size)


if __name__ == "__main__":
    main()
