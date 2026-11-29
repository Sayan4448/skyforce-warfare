"""SkyForce Arsenal - TACZ 1.2.0 gun pack generator.

Writes the pack source to tools/tacz_pack/pack/ and the zip to dist/skyforce_arsenal_tacz.zip.
Usage: python tools/tacz_pack/build_pack.py [--install <tacz folder>]

Models are original cubic bedrock geometry. Only the *skeleton* (bone names + pivots) is aligned
with TACZ default guns (refs.json) so their animations/sounds can be reused by reference.
"""
import json, os, random, shutil, sys, zipfile
from PIL import Image, ImageDraw

NS = "skyforce_arsenal"
HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.abspath(os.path.join(HERE, "..", ".."))
OUT = os.path.join(HERE, "pack")
ZIP = os.path.join(ROOT, "dist", "skyforce_arsenal_tacz.zip")
REFS = json.load(open(os.path.join(HERE, "refs.json"), encoding="utf-8"))

# ---------------------------------------------------------------- materials / texture
TEX = 128
TILE = 16
MATS = {  # name: (rgb, noise)
    "olive": ((92, 104, 62), 10), "tan": ((176, 150, 104), 10), "steel": ((120, 126, 134), 8),
    "dark": ((48, 51, 56), 6), "black": ((28, 28, 30), 4), "orange": ((232, 126, 30), 8),
    "red": ((168, 40, 36), 8), "brass": ((196, 158, 64), 10), "sky": ((70, 120, 168), 8),
    "lens": ((40, 90, 120), 4),
}
MAT_TILE = {m: (i % 8, 2 + i // 8) for i, m in enumerate(MATS)}  # rows 0-1 kept neutral (hand placeholders)


def clamp(v):
    return max(0, min(255, int(v)))


def make_texture(seed):
    rnd = random.Random(seed)
    img = Image.new("RGBA", (TEX, TEX), (150, 150, 150, 255))
    px = img.load()
    for m, ((r, g, b), n) in MATS.items():
        tx, ty = MAT_TILE[m]
        for y in range(TILE):
            for x in range(TILE):
                k = rnd.randint(-n, n)
                if x == 0 or y == 0:
                    k += 22  # bevel highlight
                if x == TILE - 1 or y == TILE - 1:
                    k -= 34  # bevel shadow / cubic outline
                if (x + y) % 7 == 0 and 0 < x < TILE - 1 and 0 < y < TILE - 1:
                    k -= 6  # light brushed pattern
                px[tx * TILE + x, ty * TILE + y] = (clamp(r + k), clamp(g + k), clamp(b + k), 255)
    return img


def cube(mat, x0, y0, z0, x1, y1, z1):
    """Axis-aligned cube from min/max corners; every face maps the full material tile."""
    lo = [min(x0, x1), min(y0, y1), min(z0, z1)]
    size = [round(abs(x1 - x0), 4), round(abs(y1 - y0), 4), round(abs(z1 - z0), 4)]
    assert all(s > 0 for s in size), (mat, size)
    tx, ty = MAT_TILE[mat]
    face = {"uv": [tx * TILE, ty * TILE], "uv_size": [TILE, TILE]}
    return {"origin": [round(v, 4) for v in lo], "size": size,
            "uv": {f: dict(face) for f in ("north", "east", "south", "west", "up", "down")}, "_mat": mat}


# ---------------------------------------------------------------- gun designs
def P(ref, name):
    return next(b["pivot"] for b in REFS["skeleton"][ref] if b["name"] == name)


def sf7():
    my, mz = P("ak47", "muzzle_pos")[1:]
    iy = P("ak47", "iron_view")[1]
    b = [cube("steel", -.5, my - .5, mz + 2, .5, my + .5, -9),
         cube("dark", -.8, my - .8, mz, .8, my + .8, mz + 2),
         cube("olive", -1.3, my - 1.5, -10, 1.3, my + 1.1, -1),
         cube("dark", -1.35, my - .6, -8, 1.35, my - .2, -3),
         cube("dark", -1.25, 6.4, -1, 1.25, 10, 8),
         cube("olive", -1.3, 7.4, 1, 1.3, 9.2, 6),
         cube("black", -.75, 10, -8, .75, 10.45, 7),
         cube("orange", -.2, 10.45, -17.5, .2, iy - .1, -17),
         cube("dark", -.3, my + .5, -17.6, .3, 10.45, -16.9),
         cube("dark", -.8, 10.45, 6, -.3, iy - .05, 6.5),
         cube("dark", .3, 10.45, 6, .8, iy - .05, 6.5),
         cube("black", -.7, 3.4, 5.2, .7, 6.4, 7.2),
         cube("dark", -.25, 5.2, 2.4, .25, 6.4, 5.2),
         cube("olive", -1, 6, 8, 1, 9.6, 14.5),
         cube("dark", -.6, 6.8, 9.5, .6, 8.8, 13.5),
         cube("black", -1.05, 5.8, 14.5, 1.05, 9.7, 15.2)]
    mag = [cube("dark", -.75, 2.4, -.2, .75, 6.4, 3), cube("dark", -.75, .8, .6, .75, 2.4, 3.6),
           cube("sky", -.8, 4.2, .2, .8, 4.8, 2.8)]
    bolt = [cube("steel", 1.25, 9, 3, 1.9, 9.5, 4)]
    return dict(ref="ak47", body=b, parts={"magazine": mag, "bolt": bolt})


def sfm2():
    my, mz = P("m249", "muzzle_pos")[1:]
    iy = P("m249", "iron_view")[1]
    j = 1.3
    b = [cube("steel", -.5, my - .5, mz + 1.5, .5, my + .5, -16),
         cube("black", -.85, my - .85, mz, .85, my + .85, mz + 1.5),
         cube("dark", -j, my - j, -16, j, my + j, -4),
         cube("steel", -j - .05, my - .3, -15, j + .05, my + .3, -5),
         cube("dark", -1.8, 5.4, -4, 1.8, 10.2, 9),
         cube("olive", -1.85, 6, -2, 1.85, 9.6, 7),
         cube("dark", -1.5, 10.2, -2, 1.5, 10.6, 6),
         cube("black", -.25, my + j, -14.6, .25, iy - .1, -14.1),
         cube("black", -.8, 10.6, 8.2, -.3, iy - .05, 8.7),
         cube("black", .3, 10.6, 8.2, .8, iy - .05, 8.7),
         cube("black", -.8, 2.4, 9, .8, 5.4, 11),
         cube("dark", -.25, 4.2, 6, .25, 5.4, 9),
         cube("olive", -1.3, 5.6, 9, 1.3, 9.4, 19.5),
         cube("black", -1.35, 5.4, 19.5, 1.35, 9.6, 20.3),
         cube("dark", -1.6, my - j - .5, -15.6, -1.1, my - j, -14.6),
         cube("steel", -1.55, my - j - 4.5, -15.4, -1.15, my - j - .5, -14.9),
         cube("dark", 1.1, my - j - .5, -15.6, 1.6, my - j, -14.6),
         cube("steel", 1.15, my - j - 4.5, -15.4, 1.55, my - j - .5, -14.9)]
    mag = [cube("olive", -1.6, 1.2, -3, 1.6, 5.4, 3.2), cube("sky", -1.65, 4.2, -2.5, 1.65, 4.8, 2.7),
           cube("brass", -2.2, 5, -1, -1.6, 6.2, 1)]
    return dict(ref="m249", body=b, parts={"magazine": mag})


def sfs():
    my, mz = P("ai_awp", "muzzle_pos")[1:]
    iy = P("ai_awp", "iron_view")[1]
    r, w = 1.05, .3  # hollow cubic scope tube (outer half size, wall)
    b = [cube("dark", -.45, my - .45, mz + 2.5, .45, my + .45, -9),
         cube("black", -.8, my - .8, mz, .8, my + .8, mz + 2.5),
         cube("olive", -1.25, 4.6, -11, 1.25, 8.7, 8),
         cube("tan", -1.3, 5.2, -10, 1.3, 6.2, 4),
         cube("dark", -.9, 8.7, -1, .9, 9.0, 7),
         cube("dark", -.5, 8.9, 0, .5, iy - r, 1), cube("dark", -.5, 8.9, 5, .5, iy - r, 6),
         cube("black", -r, iy + r - w, -2.5, r, iy + r, 8.5),
         cube("black", -r, iy - r, -2.5, r, iy - r + w, 8.5),
         cube("black", -r, iy - r + w, -2.5, -r + w, iy + r - w, 8.5),
         cube("black", r - w, iy - r + w, -2.5, r, iy + r - w, 8.5),
         cube("dark", -.3, iy + r, 2.5, .3, iy + r + .5, 3.5),
         cube("dark", r, iy - .3, 2.5, r + .5, iy + .3, 3.5),
         cube("dark", -.75, 2.4, 2, .75, 4.6, 5),
         cube("black", -.7, 1, 8, .7, 4.6, 10),
         cube("olive", -1.1, 7, 10, 1.1, 8.6, 19.2),
         cube("olive", -1.1, 3.4, 12, 1.1, 5, 19.2),
         cube("olive", -1.1, 5, 17.5, 1.1, 7, 19.2),
         cube("black", -1.15, 3.2, 19.2, 1.15, 8.8, 20),
         cube("tan", -.9, 8.6, 12, .9, 9.1, 16),
         cube("steel", 1.25, 8, 6, 2.6, 8.5, 6.5), cube("black", 2.6, 7.5, 5.75, 3.2, 8.6, 6.75)]
    return dict(ref="ai_awp", body=b, parts={})


def sf12():
    my, mz = P("aa12", "muzzle_pos")[1:]
    iy = P("aa12", "iron_view")[1]
    b = [cube("dark", -.7, my - .7, mz, .7, my + .7, -16),
         cube("steel", -1.6, my - 1.5, -18, 1.6, my + 1.5, -6),
         cube("black", -1.65, my - .2, -17, 1.65, my + .2, -7),
         cube("black", -1.65, my + .8, -17, 1.65, my + 1.1, -7),
         cube("olive", -1.9, 7, -6, 1.9, 14, 8),
         cube("dark", -1.95, 8, -5, 1.95, 9, 7),
         cube("black", -1, 14, -6, 1, 14.6, 7),
         cube("orange", -.2, 14.6, -5.5, .2, iy - .1, -5),
         cube("black", -.8, 14.6, 6, -.3, iy - .05, 6.5), cube("black", .3, 14.6, 6, .8, iy - .05, 6.5),
         cube("black", -.8, 3.4, 4, .8, 7, 6.5),
         cube("dark", -.25, 5.6, 1, .25, 7, 4),
         cube("olive", -1.4, 8, 8, 1.4, 13.4, 15.5),
         cube("dark", -1, 9, 9, 1, 12.4, 14.5),
         cube("black", -1.45, 7.8, 15.5, 1.45, 13.6, 16.3)]
    mag = [cube("dark", -1.2, 2, -5, 1.2, 7, -1), cube("orange", -1.25, 5.5, -4.5, 1.25, 6.1, -1.5)]
    bolt = [cube("steel", 1.9, 12, -3, 2.6, 12.6, -1.6)]
    return dict(ref="aa12", body=b, parts={"magazine": mag, "bolt": bolt})


def sfrpg():
    ix, iy = P("rpg7", "iron_view")[:2]
    cy, h = 5.45, 1.3  # tube axis / half size
    b = [cube("olive", -h, cy - h, -14, h, cy + h, 22),
         cube("tan", -h - .1, cy - h - .1, -6, h + .1, cy + h + .1, 2),
         cube("dark", -h - .05, cy - .3, 4, h + .05, cy + .3, 20),
         cube("dark", -1.8, cy - 1.8, 22, 1.8, cy + 1.8, 25),
         cube("black", -1.4, cy - 1.4, 24, 1.4, cy + 1.4, 25.05),
         cube("black", -.6, .5, -3, .6, cy - h, -1),
         cube("black", -.6, .8, 3, .6, cy - h, 5),
         cube("dark", -.25, 2.6, -1, .25, 3.2, 3),
         cube("dark", ix - .25, cy + h, -10.25, ix + .25, iy - .1, -9.75),
         cube("dark", ix - .7, cy + h, 1.75, ix - .35, iy - .05, 2.25),
         cube("dark", ix + .35, cy + h, 1.75, ix + .7, iy - .05, 2.25),
         cube("dark", ix - .7, cy + h, 1.75, ix + .7, iy - .7, 2.25)]
    rocket = [cube("olive", -1.5, cy - 1.5, -18, 1.5, cy + 1.5, -14),
              cube("olive", -1, cy - 1, -20, 1, cy + 1, -18),
              cube("red", -.5, cy - .5, -21, .5, cy + .5, -20),
              cube("sky", -1.55, cy - .3, -17, 1.55, cy + .3, -15)]
    return dict(ref="rpg7", body=b, parts={"rocket": rocket})


def geo(ident, skeleton, body, parts, extra_root="root"):
    bones = []
    for s in skeleton:
        bn = {"name": s["name"], "pivot": s["pivot"]}
        if s.get("parent"):
            bn["parent"] = s["parent"]
        if s.get("rotation"):
            bn["rotation"] = s["rotation"]
        if s.get("cubes"):
            bn["cubes"] = s["cubes"]
        if s["name"] in parts:
            bn["cubes"] = bn.get("cubes", []) + parts[s["name"]]
        bones.append(bn)
    names = {b["name"] for b in bones}
    missing = set(parts) - names
    assert not missing, (ident, missing)
    piv = next(b["pivot"] for b in bones if b["name"] == extra_root)
    bones.append({"name": "sf_body", "parent": extra_root, "pivot": piv, "cubes": body})
    return {"format_version": "1.12.0", "minecraft:geometry": [{
        "description": {"identifier": "geometry." + ident, "texture_width": TEX, "texture_height": TEX,
                        "visible_bounds_width": 6, "visible_bounds_height": 3, "visible_bounds_offset": [0, 0.75, 0]},
        "bones": bones}]}


def clean(o):
    """Drop private '_mat' keys before writing JSON."""
    if isinstance(o, dict):
        return {k: clean(v) for k, v in o.items() if not k.startswith("_")}
    if isinstance(o, list):
        return [clean(v) for v in o]
    return o


# ---------------------------------------------------------------- pictures (hud / slot / logo)
def mean_color(mat):
    return MATS[mat][0]


def silhouette(cubes, w, h, margin=4, axes=(2, 1), flip=True):
    """Side view (z right->left flipped so muzzle points right) drawn with simple shading."""
    img = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    a, b = axes
    xs = [c["origin"][a] for c in cubes] + [c["origin"][a] + c["size"][a] for c in cubes]
    ys = [c["origin"][b] for c in cubes] + [c["origin"][b] + c["size"][b] for c in cubes]
    sx, sy = max(xs) - min(xs), max(ys) - min(ys)
    k = min((w - 2 * margin) / sx, (h - 2 * margin) / sy)
    ox = (w - sx * k) / 2
    oy = (h - sy * k) / 2
    for c in sorted(cubes, key=lambda c: c["origin"][0] + c["size"][0]):
        u0, u1 = c["origin"][a], c["origin"][a] + c["size"][a]
        v0, v1 = c["origin"][b], c["origin"][b] + c["size"][b]
        if flip:
            u0, u1 = max(xs) - u1, max(xs) - u0
        else:
            u0, u1 = u0 - min(xs), u1 - min(xs)
        x0, x1 = ox + u0 * k, ox + u1 * k
        y0, y1 = oy + (max(ys) - v1) * k, oy + (max(ys) - v0) * k
        r, g, bl = mean_color(c["_mat"])
        d.rectangle([x0, y0, max(x0, x1 - 1), max(y0, y1 - 1)], fill=(r, g, bl, 255),
                    outline=(clamp(r * .45), clamp(g * .45), clamp(bl * .45), 255))
        if y1 - y0 > 3 and x1 - x0 > 3:
            d.line([x0 + 1, y0 + 1, x1 - 2, y0 + 1], fill=(clamp(r + 40), clamp(g + 40), clamp(bl + 40), 255))
    return img


# ---------------------------------------------------------------- weapons / ammo definitions
def recoil(p, y):
    return {"pitch": [{"time": 0, "value": [p, p]}, {"time": 0.08, "value": [p * .7, p * .7]},
                      {"time": 0.3, "value": [-p * .15, -p * .15]}, {"time": 0.5, "value": [0, 0]}],
            "yaw": [{"time": 0, "value": [-y, y]}, {"time": 0.3, "value": [0, 0]}]}


def bullet(dmg, speed, life, amount=1, pierce=1, hs=2.0, armor=0.2, explosion=None, gravity=0.1):
    b = {"life": life, "bullet_amount": amount, "damage": dmg,
         "extra_damage": {"armor_ignore": armor, "head_shot_multiplier": hs},
         "speed": speed, "gravity": gravity, "knockback": 0, "friction": 0.01, "ignite": False, "pierce": pierce}
    if explosion:
        b["explosion"] = explosion
    return b


MELEE = {"distance": 1, "cooldown": 1.0, "default": {"animation_type": "melee_stock", "distance": 1.5,
                                                      "range_angle": 30, "damage": 4, "knockback": 0.6, "prep": 0.1}}

GUNS = {
    "sf7": dict(design=sf7, type="rifle", item_type="modern_kinetic", ammo="sf_rifle_round", sort=1,
                en=("SF-7 Assault Rifle", "SkyForce standard-issue rifle. Reliable, full-auto."),
                fr=("Fusil d'assaut SF-7", "Fusil reglementaire SkyForce. Fiable, tir automatique."),
                data=dict(ammo_amount=30, bolt="closed_bolt", rpm=600, fire_mode=["auto", "semi"],
                          bullet=bullet(7, 300, 1.2), weight=3.6, recoil=recoil(0.9, 0.35),
                          reload=(2.1, 1.7, 2.6, 2.1), inaccuracy=(2.5, 3.2, 2.0, 1.5, 0.2)),
                zoom=1.3, scale=0.6, tracer="#9FD8FF", recipe=[("forge:ingots/iron", 32), ("forge:gems/lapis", 6), ("minecraft:logs", 6)]),
    "sfm2": dict(design=sfm2, type="mg", item_type="modern_kinetic", ammo="sf_heavy_round", sort=2,
                 en=("SF-M2 Heavy Machine Gun", "Belt-fed suppressor. Heavy, slow to aim, devastating."),
                 fr=("Mitrailleuse lourde SF-M2", "Alimentation par bande. Lourde, lente a viser, devastatrice."),
                 data=dict(ammo_amount=100, bolt="open_bolt", rpm=750, fire_mode=["auto"],
                           bullet=bullet(9, 320, 1.4, pierce=2, armor=0.35), weight=9.5, recoil=recoil(1.1, 0.6),
                           reload=(4.8, 4.8, 5.6, 5.6), inaccuracy=(4.5, 6.0, 3.5, 1.2, 0.6)),
                 zoom=1.2, scale=0.55, tracer="#FFB347", recipe=[("forge:ingots/iron", 64), ("forge:storage_blocks/iron", 2), ("forge:dusts/redstone", 8)]),
    "sfs": dict(design=sfs, type="sniper", item_type="modern_kinetic", ammo="sf_marksman_round", sort=3,
                en=("SF-S Sniper Rifle", "Bolt-action long rifle with a built-in cubic scope."),
                fr=("Fusil de precision SF-S", "Fusil a verrou longue portee avec lunette integree."),
                data=dict(ammo_amount=5, bolt="manual_action", rpm=50, fire_mode=["semi"], bolt_action_time=0.9,
                          bullet=bullet(32, 600, 1.5, pierce=4, hs=2.5, armor=0.6, gravity=0.05), weight=6.5,
                          recoil=recoil(3.5, 0.8), reload=(2.9, 2.1, 3.3, 2.3), inaccuracy=(5, 6, 4, 2, 0.02)),
                zoom=3.5, scale=0.55, tracer="#E0E0FF", recipe=[("forge:ingots/iron", 40), ("forge:gems/diamond", 2), ("forge:glass", 4)]),
    "sf12": dict(design=sf12, type="shotgun", item_type="modern_kinetic", ammo="sf_shell", sort=4,
                 en=("SF-12 Combat Shotgun", "Magazine-fed automatic shotgun for close quarters."),
                 fr=("Fusil a pompe de combat SF-12", "Fusil a pompe automatique a chargeur, combat rapproche."),
                 data=dict(ammo_amount=8, bolt="closed_bolt", rpm=300, fire_mode=["auto", "semi"],
                           bullet=bullet(4, 150, 0.6, amount=8, hs=1.3, armor=0.2, gravity=0.15), weight=4.5,
                           recoil=recoil(4.0, 1.2), reload=(2.6, 2.0, 3.0, 2.4), inaccuracy=(3.5, 3.7, 3.5, 3.3, 3.0)),
                 zoom=1.2, scale=0.6, tracer="#FFD0A0", recipe=[("forge:ingots/iron", 30), ("minecraft:logs", 4), ("forge:ingots/copper", 8)]),
    "sfrpg": dict(design=sfrpg, type="rpg", item_type="modern_kinetic", ammo="sf_rocket", sort=5,
                  en=("SF-RPG Rocket Launcher", "Shoulder-fired launcher. Rockets explode on impact."),
                  fr=("Lance-roquettes SF-RPG", "Lance-roquettes a l'epaule. Les roquettes explosent a l'impact."),
                  data=dict(ammo_amount=1, bolt="open_bolt", rpm=60, fire_mode=["semi"],
                            # destroy_block false: no terrain damage outside the mod's own gated weapons
                            bullet=bullet(15, 80, 3, pierce=0, hs=1.0, armor=0.0, gravity=0.015, explosion={
                                "explode": True, "damage": 60, "radius": 3.5, "knockback": True,
                                "destroy_block": False, "delay": 30}),
                            weight=7.0, recoil=recoil(2.5, 0.4), reload=(2.63, 2.63, 3.2, 3.2),
                            inaccuracy=(3, 4, 2, 1.5, 0.25)),
                  zoom=1.2, scale=1.0, tracer="#FF6040", recipe=[("forge:ingots/iron", 48), ("forge:dusts/redstone", 12), ("forge:ingots/gold", 4)]),
}

AMMO = {
    "sf_rifle_round": dict(en="SF Rifle Round", fr="Munition de fusil SF", stack=60, group="ifp_rifle_cartridges", mat="brass",
                           recipe=[("forge:ingots/copper", 2), ("forge:gunpowder", 2)], count=30),
    "sf_heavy_round": dict(en="SF Heavy Round", fr="Munition lourde SF", stack=60, group="lc_specialized", mat="steel",
                           recipe=[("forge:ingots/copper", 3), ("forge:ingots/iron", 1), ("forge:gunpowder", 3)], count=30),
    "sf_marksman_round": dict(en="SF Marksman Round", fr="Munition de precision SF", stack=30, group="lc_specialized", mat="dark",
                              recipe=[("forge:ingots/copper", 2), ("forge:ingots/iron", 1), ("forge:gunpowder", 2)], count=10),
    "sf_shell": dict(en="SF Buckshot Shell", fr="Cartouche de chevrotine SF", stack=32, group="shotgun_shells", mat="red",
                     recipe=[("forge:ingots/copper", 1), ("forge:gunpowder", 2), ("item:minecraft:paper", 2)], count=16),
    "sf_rocket": dict(en="SF Rocket", fr="Roquette SF", stack=6, group="explosives", mat="olive",
                      recipe=[("forge:ingots/iron", 3), ("forge:ingots/copper", 10), ("forge:gunpowder", 8)], count=2),
}


def gun_data(d):
    fe, ft, ce, ct = d["reload"]
    st, mv, sn, lie, aim = d["inaccuracy"]
    out = {"allow_ammo_unload": True, "ammo": f"{NS}:{d['ammo']}", "ammo_amount": d["ammo_amount"],
           "bolt": d["bolt"], "rpm": d["rpm"], "bullet": d["bullet"],
           "reload": {"type": "magazine", "feed": {"empty": fe, "tactical": ft}, "cooldown": {"empty": ce, "tactical": ct}},
           "draw_time": 0.5, "put_away_time": 0.5, "aim_time": 0.25, "sprint_time": 0.2, "weight": d["weight"],
           "movement_speed": {"base": 0.0, "aim": -0.25, "reload": -0.15}, "fire_mode": d["fire_mode"],
           "recoil": d["recoil"], "inaccuracy": {"stand": st, "move": mv, "sneak": sn, "lie": lie, "aim": aim},
           "melee": MELEE}
    if "bolt_action_time" in d:
        out["bolt_action_time"] = d["bolt_action_time"]
    return out


def materials(lst):
    # "item:<id>" = plain item, otherwise an item tag
    return [{"item": {"item": t[5:]} if t.startswith("item:") else {"tag": t}, "count": n} for t, n in lst]


def ammo_geo(mat):
    cubes = [cube("dark", -3, 0, -2, 3, 3.5, 2), cube(mat, -2.5, 3.5, -1.5, 2.5, 4.5, 1.5),
             cube("sky", -3.05, 1.2, -1, 3.05, 2.3, 1)]
    return {"format_version": "1.12.0", "minecraft:geometry": [{
        "description": {"identifier": "geometry.sf_ammo", "texture_width": TEX, "texture_height": TEX,
                        "visible_bounds_width": 2, "visible_bounds_height": 2, "visible_bounds_offset": [0, 0.5, 0]},
        "bones": [{"name": "root", "pivot": [0, 0, 0], "cubes": cubes},
                  {"name": "positioning", "pivot": [0, 0, 0]},
                  {"name": "ground", "parent": "positioning", "pivot": [0, 0, 0]},
                  {"name": "fixed", "parent": "positioning", "pivot": [0, 2, 0]},
                  {"name": "thirdperson_hand", "parent": "positioning", "pivot": [0, 0, 0]}]}]}, cubes


def rocket_entity_geo():
    cubes = [cube("olive", -1, -1, -4, 1, 1, 5), cube("olive", -1.5, -1.5, -6, 1.5, 1.5, -4),
             cube("red", -.6, -.6, -7, .6, .6, -6), cube("dark", -2, -.2, 3, 2, .2, 5),
             cube("dark", -.2, -2, 3, .2, 2, 5)]
    return {"format_version": "1.12.0", "minecraft:geometry": [{
        "description": {"identifier": "geometry.sf_rocket_entity", "texture_width": TEX, "texture_height": TEX,
                        "visible_bounds_width": 2, "visible_bounds_height": 2, "visible_bounds_offset": [0, 0, 0]},
        "bones": [{"name": "root", "pivot": [0, 0, 0], "cubes": cubes}]}]}


# ---------------------------------------------------------------- writing
def wjson(rel, obj):
    p = os.path.join(OUT, rel)
    os.makedirs(os.path.dirname(p), exist_ok=True)
    with open(p, "w", encoding="utf-8") as f:
        json.dump(clean(obj), f, indent=1, ensure_ascii=False)


def wpng(rel, img):
    p = os.path.join(OUT, rel)
    os.makedirs(os.path.dirname(p), exist_ok=True)
    img.save(p)


def build():
    if os.path.isdir(OUT):
        shutil.rmtree(OUT)
    A, D = f"assets/{NS}", f"data/{NS}"
    en = {"pack.skyforce_arsenal.name": "SkyForce Arsenal",
          "pack.skyforce_arsenal.desc": "Cubic weapons for SkyForce Warfare."}
    fr = {"pack.skyforce_arsenal.name": "Arsenal SkyForce",
          "pack.skyforce_arsenal.desc": "Armes cubiques pour SkyForce Warfare."}
    wjson("gunpack.meta.json", {"namespace": NS})
    wjson(f"{A}/gunpack_info.json", {"version": "1.0.0", "name": "pack.skyforce_arsenal.name",
                                     "desc": "pack.skyforce_arsenal.desc", "license": "All Rights Reserved",
                                     "authors": ["Sayan"], "date": "2026-11-29", "logo": f"{NS}:textures/pack.png"})
    for i, (gid, g) in enumerate(GUNS.items()):
        des = g["design"]()
        ref = des["ref"]
        model = geo(gid, REFS["skeleton"][ref], des["body"], des["parts"])
        wjson(f"{A}/geo_models/gun/{gid}_geo.json", model)
        wpng(f"{A}/textures/gun/uv/{gid}.png", make_texture(1000 + i))
        allc = des["body"] + [c for v in des["parts"].values() for c in v]
        wpng(f"{A}/textures/gun/hud/{gid}.png", silhouette(allc, 384, 128, 8))
        wpng(f"{A}/textures/gun/slot/{gid}.png", silhouette(allc, 64, 64, 2))
        if gid == "sf7":
            logo = Image.new("RGBA", (128, 128), (40, 52, 36, 255))
            logo.alpha_composite(silhouette(allc, 120, 60, 2), (4, 34))
            ImageDraw.Draw(logo).rectangle([0, 0, 127, 127], outline=(232, 126, 30, 255), width=3)
            wpng(f"{A}/textures/pack.png", logo)
        disp = {"ads_preset": "tacz:renew", "model": f"{NS}:gun/{gid}_geo", "texture": f"{NS}:gun/uv/{gid}",
                "hud": f"{NS}:gun/hud/{gid}", "slot": f"{NS}:gun/slot/{gid}", "ammo_count_style": "normal",
                "damage_style": "per_projectile", "animation": f"tacz:{ref}",
                "state_machine": "tacz:default_state_machine_v2", "use_default_animation": "rifle",
                "third_person_animation": "default", "player_animator_3rd": "tacz:rifle_default.player_animation",
                "show_crosshair": False,
                "transform": {"scale": {"thirdperson": [g["scale"]] * 3, "ground": [g["scale"]] * 3,
                                        "fixed": [g["scale"] * 2] * 3}},
                "iron_zoom": g["zoom"], "model_fov": 60, "zoom_model_fov": 45 if g["zoom"] < 2 else 30,
                "ammo": {"tracer_color": g["tracer"], "enable_bullet_hole": True},
                "sounds": REFS["sounds"][ref]}
        if gid != "sfrpg":
            disp["muzzle_flash"] = {"type": "renew", "texture": "tacz:flash/common_muzzle_flash", "scale": 0.8,
                                    "smoke_scale": 1.5, "initial_speed_scale": 1.7, "smoke_particle_count": 14}
        wjson(f"{A}/display/guns/{gid}_display.json", disp)
        wjson(f"{D}/index/guns/{gid}.json", {"name": f"{NS}.gun.{gid}.name", "display": f"{NS}:{gid}_display",
                                             "data": f"{NS}:{gid}_data", "tooltip": f"{NS}.gun.{gid}.desc",
                                             "type": g["type"], "item_type": g["item_type"], "sort": g["sort"]})
        gd = dict(g["data"], ammo=g["ammo"])
        wjson(f"{D}/data/guns/{gid}_data.json", gun_data(gd))
        wjson(f"{D}/recipes/gun/{gid}.json", {"materials": materials(g["recipe"]),
                                              "result": {"type": "gun", "id": f"{NS}:{gid}"},
                                              "type": "tacz:gun_smith_table_crafting"})
        en[f"{NS}.gun.{gid}.name"], en[f"{NS}.gun.{gid}.desc"] = g["en"]
        fr[f"{NS}.gun.{gid}.name"], fr[f"{NS}.gun.{gid}.desc"] = g["fr"]
    for i, (aid, a) in enumerate(AMMO.items()):
        model, cubes = ammo_geo(a["mat"])
        wjson(f"{A}/geo_models/ammo/{aid}.json", model)
        wpng(f"{A}/textures/ammo/uv/{aid}.png", make_texture(2000 + i))
        wpng(f"{A}/textures/ammo/slot/{aid}.png", silhouette(cubes, 32, 32, 2, axes=(0, 1), flip=False))
        disp = {"model": f"{NS}:ammo/{aid}", "texture": f"{NS}:ammo/uv/{aid}", "slot": f"{NS}:ammo/slot/{aid}",
                "transform": {"scale": {"thirdperson": [0.5] * 3, "ground": [0.5] * 3, "fixed": [1.0] * 3}}}
        if aid == "sf_rocket":
            wjson(f"{A}/geo_models/ammo_entity/sf_rocket.json", rocket_entity_geo())
            wpng(f"{A}/textures/ammo_entity/sf_rocket.png", make_texture(3000))
            disp["entity"] = {"model": f"{NS}:ammo_entity/sf_rocket", "texture": f"{NS}:ammo_entity/sf_rocket"}
            disp["particle"] = {"name": "campfire_signal_smoke", "delta": [0, 0, 0], "speed": 0.005,
                                "life_time": 100, "count": 10}
        wjson(f"{A}/display/ammo/{aid}_display.json", disp)
        wjson(f"{D}/index/ammo/{aid}.json", {"name": f"{NS}.ammo.{aid}.name", "display": f"{NS}:{aid}_display",
                                             "stack_size": a["stack"], "sort": 10 + i})
        wjson(f"{D}/recipes/ammo/{aid}.json", {"materials": materials(a["recipe"]),
                                               "result": {"type": "ammo", "group": a["group"], "id": f"{NS}:{aid}",
                                                          "count": a["count"]},
                                               "type": "tacz:gun_smith_table_crafting"})
        en[f"{NS}.ammo.{aid}.name"], fr[f"{NS}.ammo.{aid}.name"] = a["en"], a["fr"]
    wjson(f"{A}/lang/en_us.json", en)
    wjson(f"{A}/lang/fr_fr.json", fr)
    return en


def self_check(en):
    """Every JSON parses; every resource a display/index points at exists in the pack; lang complete."""
    files = []
    for dp, _, fs in os.walk(OUT):
        files += [os.path.join(dp, f) for f in fs]
    rel = {os.path.relpath(f, OUT).replace("\\", "/") for f in files}
    for f in files:
        if f.endswith(".json"):
            json.load(open(f, encoding="utf-8"))
    A, D = f"assets/{NS}", f"data/{NS}"

    def res(rid, folder, ext):
        ns, path = rid.split(":")
        return ns != NS or f"assets/{ns}/{folder}/{path}{ext}" in rel

    for f in (r for r in rel if r.endswith(".json")):
        j = json.load(open(os.path.join(OUT, f), encoding="utf-8"))
        if "/display/" in f:
            assert res(j["model"], "geo_models", ".json"), (f, "model")
            assert res(j["texture"], "textures", ".png"), (f, "texture")
            assert res(j["slot"], "textures", ".png"), (f, "slot")
            if "hud" in j:
                assert res(j["hud"], "textures", ".png"), (f, "hud")
            if "entity" in j:
                assert res(j["entity"]["model"], "geo_models", ".json") and res(j["entity"]["texture"], "textures", ".png")
        if "/index/" in f:
            assert j["name"] in en and j.get("tooltip", j["name"]) in en, f
            disp = j["display"].split(":")[1]
            kind = "guns" if "/guns/" in f else "ammo"
            assert f"{A}/display/{kind}/{disp}.json" in rel, f
            if "data" in j:
                assert f"{D}/data/guns/{j['data'].split(':')[1]}.json" in rel, f
        if "/geo_models/" in f:
            bones = j["minecraft:geometry"][0]["bones"]
            names = {b["name"] for b in bones}
            assert all(b.get("parent") in (None, *names) for b in bones), f
            assert len(names) == len(bones), f
    for gid, g in GUNS.items():
        assert f"{A}/lang/fr_fr.json" in rel
        assert f"{D}/index/ammo/{g['ammo']}.json" in rel, gid
    return len(files)


def make_zip():
    os.makedirs(os.path.dirname(ZIP), exist_ok=True)
    with zipfile.ZipFile(ZIP, "w", zipfile.ZIP_DEFLATED) as z:
        for dp, _, fs in os.walk(OUT):
            for f in sorted(fs):
                p = os.path.join(dp, f)
                z.write(p, os.path.relpath(p, OUT).replace("\\", "/"))
    with zipfile.ZipFile(ZIP) as z:
        assert z.testzip() is None
        for n in z.namelist():
            if n.endswith(".json"):
                json.loads(z.read(n).decode("utf-8"))


if __name__ == "__main__":
    lang = build()
    n = self_check(lang)
    make_zip()
    if "--install" in sys.argv:
        dst = sys.argv[sys.argv.index("--install") + 1]
        os.makedirs(dst, exist_ok=True)
        shutil.copy2(ZIP, os.path.join(dst, os.path.basename(ZIP)))
    print(f"OK {n} files -> {ZIP}")
