# Writes docs/x20/GALLERY.md from the exported x20 shots (docs/x20/<scenario>/*.jpg + docs/x20/shots_<scenario>.png).
# Usage: python tools/test/x20_gallery.py
import os
import re

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
OUT = os.path.join(ROOT, "docs", "x20")

SCENARIOS = [
    ("x20_park_air", "Parked aircraft: Faucon, Gerfaut, Marteau, Corbeau",
     "Spectator camera, HUD off, noon then night (time 18000). Each aircraft alone at the origin, nose south."),
    ("x20_park_ground", "Parked Frelon helicopter and ground vehicles: Rhino, Mule, Hydre, Taureau",
     "Same framing as the aircraft."),
    ("x20_items", "Every item icon + items held in hand",
     "Glow item frames on a grey wall (the creative tab cannot be opened by script). Rows top to bottom: vehicles + "
     "remotes; weapons + ammo; shells, beacon, crafting parts; the 12 special bombs; the 6 V5 skeleton remotes "
     "(no item model yet, owned by the V5 effort)."),
    ("x20_cockpits", "HUD and cockpit of every vehicle",
     "Mounted, HUD on: 1st person cockpit / turret view (noon and night), 3rd person HUD, minimap sizes."),
    ("x20_fly_faucon", "Faucon in flight + every weapon", "3rd person chase camera unless the name says cockpit."),
    ("x20_fly_gerfaut_marteau", "Gerfaut and Marteau in flight + weapons", "3rd person chase camera."),
    ("x20_fly_corbeau", "Corbeau in flight + bombs, cluster, missile, orbital beacon", "3rd person chase camera."),
    ("x20_heli", "Frelon in flight + weapons", "3rd person chase camera unless the name says cockpit."),
    ("x20_ground", "Rhino, Mule, Hydre, Taureau in motion + weapons",
     "3rd person (3f = camera in front of the vehicle); the Taureau impact is filmed by a spectator camera."),
    ("x20_remotes", "Remotes on foot: TV-guided missile, missile strike, airstrike (napalm)",
     "Player on a glass platform 40 blocks above a test hill; airstrike frames include its cinematic."),
    ("x20_orbital", "Orbital strike (power 5) with its cinematic, crater, far view",
     "Cinematic: Jupiter, satellite, rings, beam, ground explosion. Far view: a strike 400 blocks away."),
    ("x20_nuke", "Nuclear bomb via the airstrike remote", "Cinematic, then the aftermath from the platform and from far away."),
    ("x20_fx_a", "Special bomb effects A: napalm, thermobaric, bunker buster, titan, EMP, singularity",
     "Effect summoned at the origin on a prop scene (houses, tower, trees, pool, animals), owned by the player so "
     "blocks really change. Spectator camera, HUD off; _a = dense frames every 3 ticks from impact, _b = sparse frames "
     "over the effect's life."),
    ("x20_fx_b", "Special bomb effects B: cryo, tesla, seismic, smoke, shrapnel, nuke", "Same setup as A."),
]

WORDS = {
    "34front": "3/4 front view", "side": "left side view", "34rear": "3/4 rear view", "closeup": "close-up on nose/cockpit",
    "top": "top-down plan view", "lowhero": "low frontal hero view at ground level", "night": "3/4 front at night",
    "lineup": "whole group side by side", "cockpit": "1st person cockpit / turret view", "3rd": "3rd person view",
    "hud": "HUD", "minimap": "minimap", "takeoff": "take-off", "roll": "roll", "level": "level flight", "behind": "from behind",
    "front34": "from the front 3/4", "below": "from below", "afterburner": "afterburner", "gun": "gun firing",
    "tracers": "tracers", "missile": "missile", "locking": "radar locking", "locked": "target locked", "flares": "flares",
    "bomb": "bomb", "bombs": "bombs", "release": "release", "impact": "impact", "loop": "loop", "cluster": "cluster bomb",
    "rockets": "rocket salvo", "heavygun": "heavy rotary gun firing", "beacon": "orbital beacon", "strike": "strike",
    "spinup": "rotor spin-up", "liftoff": "lift-off", "hover": "hover", "forward": "forward flight", "yaw": "yaw turn",
    "cannon": "cannon firing", "coax": "coaxial", "mg": "machine gun", "wall": "target wall", "drive": "driving",
    "turning": "turning", "flak": "flak guns firing", "sam": "SAM missile", "lock": "lock", "turret": "turret",
    "view": "view", "range": "range", "zoom": "zoom", "sight": "sight", "fire": "firing", "tv": "TV-guided missile",
    "launch": "launch", "steer": "steering", "near": "close to the target", "boom": "explosion", "marked": "laser mark",
    "airstrike": "airstrike", "napalm": "napalm", "cine": "cinematic frame", "after": "after", "ready": "ready",
    "power": "power level", "cycle": "cycling", "set": "set", "crater": "crater", "far": "seen from far away",
    "aftermath": "aftermath", "before": "before impact", "a": "dense frames", "b": "sparse frames", "hand": "held in hand",
    "left": "left part", "right": "right part", "half": "half", "closeup ": "close-up", "selected": "selected",
    "parked": "parked", "aim": "aiming", "front": "from the front", "rotation": "rotation (nose up)", "day": "noon",
    "facing": "facing", "drop": "drop", "aftermath_top": "aftermath top view",
}


# Notes written after looking at the shots (what is visible, or what went wrong), keyed by file stem.
NOTES = {}


def describe(stem):
    """Readable label from the shot name (x20pa_13_faucon_closeup -> 'faucon, close-up on nose/cockpit'), plus NOTES."""
    parts = re.sub(r"^x20[a-z]*_", "", stem).split("_")
    if parts and parts[0].isdigit():
        parts = parts[1:]  # ordering index
    frame, words = "", []
    for p in parts:
        if p.isdigit():
            frame = " (frame %d)" % int(p)
        else:
            words.append(WORDS.get(p, p))
    text = ", ".join(words) + frame
    note = next((n for k, n in NOTES.items() if stem.startswith(k)), None)
    return text + (" -- " + note if note else "")


def main():
    lines = ["# SkyForce Warfare: x20 capture gallery (current V1-V4 content)", "",
             "In-game screenshots of every vehicle, weapon, effect, HUD and item as they are *today*, for the art direction "
             "critique of the \"20x better\" redo. Captured with the AutoTestDriver harness (1280x720, default video settings, "
             "superflat test world). Each scenario has a contact sheet (`shots_<scenario>.png`) and full-size JPEGs in "
             "`<scenario>/`. Scenario scripts: `tools/test/scenarios/x20_*.txt` (generated ones by `tools/test/x20_gen.py`); "
             "re-run one with `pwsh -NoProfile -ExecutionPolicy Bypass -File tools\\test\\run_suite.ps1 -Scenarios <name> "
             "-RestartServer -OutDir docs\\x20 -Export`, then `python tools/test/x20_gallery.py`.", ""]
    total = 0
    for name, title, note in SCENARIOS:
        folder = os.path.join(OUT, name)
        if not os.path.isdir(folder):
            continue
        shots = sorted(f for f in os.listdir(folder) if f.endswith(".jpg"))
        total += len(shots)
        lines += ["## %s" % title, "", note, "", "Contact sheet: `docs/x20/shots_%s.png` (%d shots)" % (name, len(shots)), "",
                  "| Image | Shows |", "|---|---|"]
        for s in shots:
            lines.append("| `docs/x20/%s/%s` | %s |" % (name, s, describe(os.path.splitext(s)[0])))
        lines.append("")
    lines.insert(4, "Total: %d screenshots in %d scenarios." % (total, sum(os.path.isdir(os.path.join(OUT, n)) for n, _, _ in SCENARIOS)))
    lines.insert(5, "")
    with open(os.path.join(OUT, "GALLERY.md"), "w", encoding="utf-8", newline="\n") as fh:
        fh.write("\n".join(lines) + "\n")
    print("GALLERY.md:", total, "shots")


if __name__ == "__main__":
    main()
