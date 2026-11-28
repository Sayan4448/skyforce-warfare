"""Builds the CurseForge kit: avatar (400x400), mod-list logo, gallery screenshots + one preview sheet.
Usage: python tools/curseforge_kit.py   (run from the repo root; re-run after new captures)"""
import os, shutil
from PIL import Image, ImageDraw, ImageFont, ImageFilter

SHOTS = 'run-client/screenshots'
OUT = 'curseforge'
GALLERY = [  # (capture, caption)
    ('x20pa_00_lineup_day', 'Les 4 chasseurs : Faucon, Gerfaut, Marteau, Corbeau'),
    ('x20ff_07_afterburner_side', 'Postcombustion'),
    ('x20ff_10_gun_side_02', 'Canon a tracantes'),
    ('x20ff_12_missile_03', 'Missile guide'),
    ('x20h_04_hover_front34', 'Helicoptere de combat Frelon'),
    ('x20pg_00_lineup_day', 'Tanks, jeep, DCA et artillerie'),
    ('x20gr_01_cannon_behind_02', 'Tir du tank Rhino'),
    ('x20n_10_cine_14', 'Bombe nucleaire (cinematique)'),
    ('x20o_10_cine_06', 'Frappe orbitale (cinematique)'),
    ('x20fb_11_tesla_a_04', 'Bombe Tesla'),
    ('x20i_00_wall', 'Tous les objets du mod'),
    ('x20pg_10_frelon_34front', 'Le Frelon de pres'),
    ('c6_blackhole_06', 'Trou noir'),
    ('c6_cannon_02', 'Canon de Jupiter (cinematique)'),
    ('c6_meteor_06', 'Frappe planetaire'),
    ('c6_mothership_12', 'Vaisseau-mere alien'),
    ('n6_crater_high', 'Nouvelle bombe nucleaire'),
]
FONT = 'C:/Windows/Fonts/arialbd.ttf'


def title(img, text, size, y):
    d = ImageDraw.Draw(img)
    f = ImageFont.truetype(FONT, size)
    w = d.textlength(text, font=f)
    x = (img.width - w) / 2
    for dx, dy in ((-3, 0), (3, 0), (0, -3), (0, 3), (3, 3)):  # dark outline for readability on any sky
        d.text((x + dx, y + dy), text, font=f, fill=(10, 14, 24))
    d.text((x, y), text, font=f, fill=(255, 196, 64))


def crop(im, w, h):
    s = max(w / im.width, h / im.height)
    im = im.resize((round(im.width * s), round(im.height * s)), Image.LANCZOS)
    l, t = (im.width - w) // 2, (im.height - h) // 2
    return im.crop((l, t, l + w, t + h))


def shot(name):
    return Image.open(f'{SHOTS}/{name}.png').convert('RGB')


os.makedirs(f'{OUT}/screenshots', exist_ok=True)
avatar = crop(shot('x20pa_15_faucon_lowhero'), 400, 400)
title(avatar, 'SKYFORCE', 64, 250)
title(avatar, 'WARFARE', 52, 322)
avatar.save(f'{OUT}/avatar.png')

logo = crop(shot('x20pa_00_lineup_day'), 512, 256)
title(logo, 'SKYFORCE WARFARE', 46, 186)
logo.save('src/main/resources/skyforce_logo.png')

thumbs = []
for name, cap in GALLERY:
    if not os.path.exists(f'{SHOTS}/{name}.png'):
        print('missing', name)
        continue
    shutil.copy(f'{SHOTS}/{name}.png', f'{OUT}/screenshots/{name}.png')
    t = crop(shot(name), 480, 270)
    ImageDraw.Draw(t).text((8, 248), cap, font=ImageFont.truetype(FONT, 16), fill=(255, 255, 255))
    thumbs.append(t)
cols = 4
sheet = Image.new('RGB', (cols * 480, ((len(thumbs) + cols - 1) // cols) * 270), (20, 20, 26))
for i, t in enumerate(thumbs):
    sheet.paste(t, ((i % cols) * 480, (i // cols) * 270))
sheet.save(f'{OUT}/preview_sheet.png')
assert os.path.getsize(f'{OUT}/avatar.png') > 0 and len(thumbs) > 0
print('ok', len(thumbs), 'screenshots')
