# Generates the x20 gallery test assets (datapack functions sft:x20_* and scenarios x20_park_*, x20_items,
# x20_cockpits, x20_fx_*). Run from the repo root: python tools/test/x20_gen.py
# Hand-written x20 scenarios (flight, heli, ground, remotes, orbital, airstrike) are not touched.
import math
import os
import struct
import uuid

ROOT = os.path.dirname(os.path.abspath(__file__))
FN = os.path.join(ROOT, "datapack", "data", "sft", "functions")
SC = os.path.join(ROOT, "scenarios")
EYE = 1.62
GROUND = -60.0  # first air block above the superflat grass

# dev player "Sayan" (offline UUID from run/usercache.json): owner of the summoned bomb effects (real blocks work)
OWNER = struct.unpack(">iiii", uuid.UUID("26d6d10e-9786-3436-a260-91567dbcb454").bytes)
OWNER_NBT = "Owner:[I;%d,%d,%d,%d]" % OWNER


def item(slot, iid, count=1):
    if ":" not in iid:
        iid = "skyforce:" + iid
    return '{Slot:%db,id:"%s",Count:%db}' % (slot, iid, count)


def inv(*items):
    return "Inventory:[" + ",".join(item(*i) for i in items) + "]"


# vehicle -> (loadout NBT, camera distance D, look-at height above ground, cockpit look pitch, 3rd person pitch)
VEHICLES = {
    "faucon": (inv((0, "jet_gun"), (1, "missile_pod"), (2, "bomb_rack"), (3, "flare_launcher"), (7, "minecraft:coal_block", 64),
                   (8, "minecraft:gunpowder", 64), (9, "missile", 16), (10, "bomb", 16), (11, "flare_cartridge", 64)), 10.5, 1.4, 5, 10),
    "gerfaut": (inv((0, "jet_gun"), (1, "missile_pod"), (2, "bomb_rack"), (3, "flare_launcher"), (8, "minecraft:coal_block", 64),
                    (9, "minecraft:gunpowder", 64), (10, "missile", 16), (11, "bomb", 16), (12, "flare_cartridge", 64)), 11.5, 1.4, 5, 10),
    "marteau": (inv((0, "heavy_gun"), (1, "rocket_pod"), (2, "cluster_bomb_rack"), (3, "bomb_rack"), (4, "flare_launcher"),
                    (8, "minecraft:coal_block", 64), (9, "minecraft:gunpowder", 64), (10, "rocket", 32), (11, "cluster_bomb", 16),
                    (12, "bomb", 16), (13, "flare_cartridge", 64)), 11.5, 1.4, 5, 10),
    "corbeau": (inv((0, "bomb_rack"), (1, "cluster_bomb_rack"), (2, "missile_pod"), (3, "orbital_beacon_rack"), (4, "flare_launcher"),
                    (8, "minecraft:coal_block", 64), (9, "bomb", 16), (10, "cluster_bomb", 16), (11, "missile", 16),
                    (12, "orbital_beacon", 4), (13, "flare_cartridge", 64)), 11.5, 1.2, 5, 10),
    "frelon": (inv((0, "jet_gun"), (1, "rocket_pod"), (2, "missile_pod"), (3, "flare_launcher"), (6, "minecraft:coal_block", 64),
                   (7, "minecraft:gunpowder", 64), (8, "rocket", 32), (9, "missile", 16), (10, "flare_cartridge", 64)), 11.5, 1.7, 5, 10),
    "rhino": (inv((2, "minecraft:coal_block", 64), (3, "tank_shell", 32), (4, "minecraft:gunpowder", 64)), 9.0, 1.8, 0, 12),
    "mule": ("", 6.5, 1.2, 0, 12),
    "hydre": (inv((2, "minecraft:coal_block", 64), (3, "minecraft:gunpowder", 64), (4, "missile", 16)), 8.5, 1.9, -5, 12),
    "taureau": (inv((2, "minecraft:coal_block", 64), (3, "artillery_shell", 16)), 10.0, 1.9, 0, 12),
}
AIR = ["faucon", "gerfaut", "marteau", "corbeau"]
GROUND_V = ["frelon", "rhino", "mule", "hydre", "taureau"]

ITEM_ROWS = [  # item wall, top row first (14 columns max)
    ["faucon", "gerfaut", "marteau", "corbeau", "frelon", "rhino", "mule", "hydre", "taureau",
     "missile_remote", "strike_remote", "airstrike_remote", "orbital_remote"],
    ["jet_gun", "heavy_gun", "missile_pod", "rocket_pod", "bomb_rack", "cluster_bomb_rack", "flare_launcher",
     "orbital_beacon_rack", "missile", "rocket", "bomb", "cluster_bomb", "flare_cartridge", "tank_shell"],
    ["artillery_shell", "orbital_beacon", "jet_engine", "armor_plate", "tank_track", "wheel", "targeting_computer",
     "orbital_core", "stealth_panel", "radar_unit", "howitzer_barrel"],
    ["nuke_bomb", "napalm_bomb", "thermobaric_bomb", "bunker_buster", "titan_bomb", "emp_bomb", "singularity_bomb",
     "cryo_bomb", "tesla_bomb", "seismic_bomb", "smoke_bomb", "shrapnel_bomb"],
    # V5 skeleton remotes (owned by the V5 effort): shown so the wall is the whole creative tab
    ["jupiter_cannon_remote", "meteor_remote", "black_hole_remote", "mothership_remote", "cruise_missile_remote", "mirv_remote"],
]

# bomb type ordinal, id, radius, visual ticks (BombType)
BOMBS = [
    (0, "nuke", 40.0, 900), (1, "napalm", 12.0, 230), (2, "thermobaric", 14.0, 170), (3, "bunker_buster", 7.0, 140),
    (4, "titan", 16.0, 320), (5, "emp", 32.0, 70), (6, "singularity", 22.0, 150), (7, "cryo", 12.0, 180),
    (8, "tesla", 14.0, 130), (9, "seismic", 18.0, 130), (10, "smoke", 14.0, 420), (11, "shrapnel", 18.0, 50),
]
# camera distance per effect when the radius-based one frames the visual too small
FX_CAM_D = {"emp": 40.0, "singularity": 30.0}
FX_A = ["napalm", "thermobaric", "bunker_buster", "titan", "emp", "singularity"]
FX_B = ["cryo", "tesla", "seismic", "smoke", "shrapnel", "nuke"]


# every x20 scenario: go to the origin first so the clean-up fills find loaded chunks, then reset
START = ["wait 40", "cmd tp @s 0 -40 0", "wait 60", "cmd function sft:reset"]
NIGHT, DAY = ["cmd time set 18000", "wait 25"], ["cmd time set 6000", "wait 25"]  # time packets go out once a second


def f(v):
    s = ("%.2f" % v).rstrip("0").rstrip(".")
    return "0" if s in ("-0", "") else s


def cam(eye, target):
    """tp facing aims from the feet: shift the target down by the eye height so the eyes look at it."""
    ex, ey, ez = eye
    tx, ty, tz = target
    return "cmd tp @s %s %s %s facing %s %s %s" % (f(ex), f(ey - EYE), f(ez), f(tx), f(ty - EYE), f(tz))


def write(path, lines):
    with open(path, "w", encoding="utf-8", newline="\n") as fh:
        fh.write("\n".join(lines) + "\n")


def summon_vehicle(name, x=0, z=0, yaw=0, extra_tag=None):
    nbt, *_ = VEHICLES[name]
    tags = '"x20v","x20_%s"' % name + (',"%s"' % extra_tag if extra_tag else "")
    parts = ["Tags:[%s]" % tags, "Rotation:[%sf,0f]" % f(yaw), "Fuel0:1000"]
    if nbt:
        parts.append(nbt)
    return "summon skyforce:%s %s -60 %s {%s}" % (name, f(x), f(z), ",".join(parts))


def gen_functions():
    write(os.path.join(FN, "x20_setup.mcfunction"), [
        "gamerule sendCommandFeedback false",
        "function sft:x20_clean",
        "forceload add -16 0 16 900",
        "forceload add 400 -70",
        "gamerule doTileDrops false",
        "gamerule doMobLoot false",
        "difficulty normal",
        "time set 6000",
        "weather clear",
        "kill @e[type=item]",
    ])
    # wider clean-up than sft:flatten (old craters / scorch rings from earlier V1-V4 tests in the background)
    clean = ["fill -80 -63 -80 80 -63 80 minecraft:dirt", "fill -80 -62 -80 80 -62 80 minecraft:dirt",
             "fill -80 -61 -80 80 -61 80 minecraft:grass_block"]
    for x0 in range(-80, 81, 13):
        clean.append("fill %d -60 -80 %d -46 80 minecraft:air" % (x0, min(80, x0 + 12)))
    write(os.path.join(FN, "x20_clean.mcfunction"), clean)
    write(os.path.join(FN, "x20_restore.mcfunction"), [
        "gamerule sendCommandFeedback true",
        "gamerule doTileDrops true",
        "gamerule doMobLoot true",
    ])
    for name in VEHICLES:
        write(os.path.join(FN, "x20_v_%s.mcfunction" % name), [
            "kill @e[tag=x20v]",
            summon_vehicle(name),
        ])
    write(os.path.join(FN, "x20_lineup_air.mcfunction"),
          ["kill @e[tag=x20v]"] + [summon_vehicle(n, x=-22.5 + 15 * i, z=0) for i, n in enumerate(AIR)])
    write(os.path.join(FN, "x20_lineup_ground.mcfunction"),
          ["kill @e[tag=x20v]"] + [summon_vehicle(n, x=-26 + 13 * i, z=0) for i, n in enumerate(GROUND_V)])

    # item wall: gray concrete at z=-20, invisible glow frames facing south at z=-19, 14 columns x 5 rows
    lines = ["kill @e[type=glow_item_frame]", "fill -8 -60 -20 7 -54 -20 minecraft:gray_concrete",
             "fill -8 -61 -19 7 -61 -12 minecraft:smooth_stone"]
    for r, row in enumerate(ITEM_ROWS):
        y = -55 - r
        for c, iid in enumerate(row):
            x = -7 + c
            lines.append('summon minecraft:glow_item_frame %s.5 %s.5 -18.5 {Facing:3b,Fixed:1b,Invisible:1b,Item:{id:"skyforce:%s",Count:1b}}'
                         % (x, y, iid))
    write(os.path.join(FN, "x20_items.mcfunction"), lines)

    # props for the bomb effects: two houses, a tower, trees, a pool, animals, all within ~14 blocks of 0 -60 0
    write(os.path.join(FN, "x20_props.mcfunction"), [
        "kill @e[type=!player]",
        "fill 6 -60 5 11 -57 10 minecraft:oak_planks hollow",
        "fill 6 -56 5 11 -56 10 minecraft:spruce_planks",
        "fill 8 -60 5 9 -59 5 minecraft:air",
        "fill -11 -60 4 -7 -54 8 minecraft:stone_bricks hollow",
        "fill -9 -53 6 -9 -51 6 minecraft:cobblestone_wall",
        "fill -12 -60 -8 -12 -56 -8 minecraft:oak_log",
        "fill -14 -55 -10 -10 -54 -6 minecraft:oak_leaves",
        "fill 12 -60 -10 12 -56 -10 minecraft:birch_log",
        "fill 10 -55 -12 14 -54 -8 minecraft:birch_leaves",
        "fill -4 -62 -12 3 -61 -8 minecraft:water",
        "fill 2 -60 -2 3 -59 -1 minecraft:hay_block",
        "summon minecraft:cow -3 -60 2 {NoAI:1b,PersistenceRequired:1b}",
        "summon minecraft:cow 4 -60 -5 {NoAI:1b,PersistenceRequired:1b}",
        "summon minecraft:sheep 1 -60 4 {NoAI:1b,PersistenceRequired:1b}",
        "summon minecraft:iron_golem -5 -60 -3 {NoAI:1b,PersistenceRequired:1b}",
    ])
    for ordinal, bid, radius, _ in BOMBS:
        write(os.path.join(FN, "x20_fx_%s.mcfunction" % bid), [
            "summon skyforce:bomb_effect 0 -60 0 {Type:%d,Radius:%sf,DirX:0.0d,DirY:-1.0d,DirZ:0.0d,%s}"
            % (ordinal, f(radius), OWNER_NBT),
        ])
    write(os.path.join(FN, "x20_target_ahead.mcfunction"), [
        "execute at @e[tag=x20v,limit=1] positioned ~ -60 ~210 run summon minecraft:iron_golem ~ ~ ~ {NoAI:1b,PersistenceRequired:1b,Tags:[\"target\"]}",
        "execute at @e[tag=x20v,limit=1] positioned ~ -60 ~210 run fill ~-2 ~-1 ~-2 ~2 ~-1 ~2 minecraft:red_concrete",
    ])


def park_views(d, ty, long_barrel=False):
    """(label, eye, target) around a vehicle at 0 -60 0 facing +z (south)."""
    g = GROUND
    t = (0, g + ty, 0)
    close = ((0.3 * d, g + ty + 0.22 * d, 0.55 * d), (0, g + ty + 0.3, 0.22 * d))
    if long_barrel:  # tank guns reach the camera: close-up on the turret from higher and more to the side
        close = ((0.5 * d, g + ty + 0.4 * d, 0.3 * d), (0, g + ty + 0.6, 0.05 * d))
    return [
        ("34front", (0.53 * d, g + ty + 0.3 * d, 0.66 * d), t),
        ("side", (0.9 * d, g + ty + 0.1 * d, 0.0), t),
        ("34rear", (-0.47 * d, g + ty + 0.26 * d, -0.72 * d), t),
        ("closeup",) + close,
        ("top", (0.02, g + ty + 1.3 * d, 0.0), (0, g, 0)),
        ("lowhero", (0.18 * d, g + 0.35, 0.95 * d), (0, g + ty + 0.2, 0)),
    ]


def gen_park(scn, prefix, group, lineup_fn, lineup_cam):
    L = ["# X20 gallery (generated by x20_gen.py): parked %s, each at 0 -60 0 facing south (+z). Spectator camera, HUD off." % ", ".join(group),
         "# Per vehicle: 3/4 front, left side, 3/4 rear, close-up (nose/cockpit), top-down, low hero, night 3/4 front.",
         *START, "cmd function sft:x20_setup", "cmd gamemode spectator", "wait 160", "hud off",
         "cmd function sft:%s" % lineup_fn, cam(*lineup_cam), "wait 40", "shot %s_00_lineup_day" % prefix,
         *NIGHT, "shot %s_01_lineup_night" % prefix, *DAY]
    for i, name in enumerate(group):
        _, d, ty, _, _ = VEHICLES[name]
        L.append("# --- %s" % name)
        L.append("cmd function sft:x20_v_%s" % name)
        views = park_views(d, ty, name in ("rhino", "hydre", "taureau"))
        for k, (label, eye, target) in enumerate(views):
            L.append(cam(eye, target))
            L.append("wait %d" % (30 if k == 0 else 8))
            L.append("shot %s_%d%d_%s_%s" % (prefix, i + 1, k, name, label))
        label, eye, target = views[0]
        L += [cam(eye, target), *NIGHT, "shot %s_%d6_%s_night" % (prefix, i + 1, name), *DAY]
    L += ["hud on", "cmd gamemode creative", "quit"]
    write(os.path.join(SC, scn + ".txt"), L)


def gen_items():
    L = ["# X20 gallery (generated): every registered item in glow item frames (creative tab is not scriptable).",
         "# Rows: vehicles + remotes | weapons + ammo | shells, beacon, crafting parts | 12 special bombs | 6 V5 skeleton remotes.",
         *START, "cmd function sft:x20_setup", "cmd gamemode spectator", "wait 140",
         "cmd function sft:x20_items", "hud off",
         # frame rows are centred on y -54.5 (vehicles) ... -58.5 (V5); 2x2 close-ups of 7 columns x 3 rows
         cam((0, -56.5, -11.0), (0, -56.5, -19)), "wait 40", "shot x20i_00_wall",
         cam((-3.5, -55.5, -15.4), (-3.5, -55.5, -19)), "wait 10", "shot x20i_01_top_left_vehicles_weapons",
         cam((3.5, -55.5, -15.4), (3.5, -55.5, -19)), "wait 10", "shot x20i_02_top_right_remotes_ammo",
         cam((-3.5, -57.5, -15.4), (-3.5, -57.5, -19)), "wait 10", "shot x20i_03_bottom_left_parts_bombs",
         cam((3.5, -57.5, -15.4), (3.5, -57.5, -19)), "wait 10", "shot x20i_04_bottom_right_parts_bombs",
         "# items held in first person (HUD on): remotes and a special bomb",
         "cmd gamemode creative", "cmd tp @s 0 -60 -14 0 10", "hud on", "wait 10"]
    for k, iid in enumerate(["orbital_remote", "airstrike_remote", "strike_remote", "missile_remote", "nuke_bomb", "missile"]):
        L += ["cmd item replace entity @s weapon.mainhand with skyforce:%s" % iid, "wait 25", "shot x20i_1%d_hand_%s" % (k, iid)]
    L += ["cmd tp @s 0 -60 -14 180 10", "cmd item replace entity @s weapon.mainhand with skyforce:faucon", "wait 20",
          "shot x20i_20_hand_faucon_facing_wall", "quit"]
    write(os.path.join(SC, "x20_items.txt"), L)


def gen_cockpits():
    L = ["# X20 gallery (generated): each vehicle mounted, HUD on: 1st person cockpit/turret, 3rd person HUD, night cockpit.",
         "# Minimap sizes on the Faucon (M cycles small -> large -> hidden; the size persists in the client options, the",
         "# shot names assume it starts large as left by the previous run).",
         *START, "cmd function sft:x20_setup", "wait 140"]
    for i, name in enumerate(AIR + GROUND_V):
        _, _, _, p1, p3 = VEHICLES[name]
        L += ["# --- %s" % name, "cmd function sft:x20_v_%s" % name, "cmd tp @s 0 -60 -5 0 0",
              "cmd ride @s mount @e[tag=x20v,limit=1]", "wait 70", "persp 1", "look 0 %d" % p1, "wait 10",
              "shot x20c_%d0_%s_cockpit" % (i, name),
              *NIGHT, "shot x20c_%d1_%s_cockpit_night" % (i, name), *DAY,
              "persp 3", "look 0 %d" % p3, "wait 12", "shot x20c_%d2_%s_3rd_hud" % (i, name)]
        if name == "faucon":
            L += ["press key.skyforce.minimap", "wait 6", "shot x20c_%d3_faucon_minimap_hidden" % i,
                  "press key.skyforce.minimap", "wait 6", "shot x20c_%d4_faucon_minimap_small" % i,
                  "press key.skyforce.minimap", "wait 6",
                  "press key.skyforce.next_weapon", "wait 6", "shot x20c_%d5_faucon_hud_bombs_selected" % i,
                  "persp 1", "look 0 5", "wait 6", "shot x20c_%d6_faucon_cockpit_bombs" % i, "persp 3"]
        L += ["cmd ride @s dismount", "wait 5"]
    L += ["persp 1", "quit"]
    write(os.path.join(SC, "x20_cockpits.txt"), L)


def gen_fx(scn, prefix, names):
    L = ["# X20 gallery (generated): special bomb effects summoned at 0 -60 0 (bomb_effect owned by the player: real",
         "# blocks work) on a prop scene (houses, tower, trees, pool, animals). Spectator camera, HUD off. %s" % ", ".join(names),
         *START, "cmd function sft:x20_setup", "cmd gamemode spectator", "wait 140", "hud off"]
    by = {b[1]: b for b in BOMBS}
    for i, name in enumerate(names):
        _, _, radius, ticks = by[name]
        d = FX_CAM_D.get(name, max(26.0, radius * 2.3))
        eye = (0.55 * d, GROUND + 0.42 * d, 0.84 * d)
        target = (0, GROUND + min(radius * 0.35, 8.0), 0)
        if name == "nuke":
            d = 110.0
            eye = (0.5 * d, GROUND + 22, 0.87 * d)
            target = (0, GROUND + 28, 0)
        L += ["# --- %s (radius %s, %d visual ticks)" % (name, f(radius), ticks), "cmd function sft:flatten",
              "cmd function sft:x20_props", cam(eye, target), "wait 40", "shot %s_%d0_%s_before" % (prefix, i, name),
              "cmd function sft:x20_fx_%s" % name]
        # dense frames first (flash, shock), then 6 sparser ones over the rest of the visual life
        span_late = max(20, (min(ticks, 600) - 24) // 6)
        L += ["burst %s_%d1_%s_a 8 3" % (prefix, i, name), "wait 25",
              "burst %s_%d2_%s_b 6 %d" % (prefix, i, name, span_late), "wait %d" % (6 * span_late + 2)]
        L += ["shot %s_%d3_%s_after" % (prefix, i, name),
              cam((0.3 * d, GROUND + 0.7 * d, 0.3 * d), (0, GROUND, 0)), "wait 10",
              "shot %s_%d4_%s_aftermath_top" % (prefix, i, name),
              "cmd kill @e[type=skyforce:bomb_effect]"]
    L += ["hud on", "cmd gamemode creative", "quit"]
    write(os.path.join(SC, scn + ".txt"), L)


if __name__ == "__main__":
    gen_functions()
    gen_park("x20_park_air", "x20pa", AIR, "x20_lineup_air", ((0, GROUND + 10, 36), (0, GROUND + 0.5, 0)))
    gen_park("x20_park_ground", "x20pg", GROUND_V, "x20_lineup_ground", ((0, GROUND + 10, 34), (0, GROUND + 0.5, 0)))
    gen_items()
    gen_cockpits()
    gen_fx("x20_fx_a", "x20fa", FX_A)
    gen_fx("x20_fx_b", "x20fb", FX_B)
    print("x20 assets generated")
