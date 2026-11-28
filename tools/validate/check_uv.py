"""Compares the UVs IA's parser produced (dumped by LoadTest -Ddump=...) with the painter's layout:
every parsed vertex must sample the texel the painter intended for that corner. This proves the
in-game mapping equals the Blender preview (which uses the layout UVs directly).

Usage: python check_uv.py <dump_dir> <layout_dir> id...
"""
import json
import os
import sys

# same corner order as tools/blender/sfspec.py FACE_CORNERS (BL, BR, TR, TL)
FACE_CORNERS = {"north": [3, 6, 4, 1], "east": [2, 3, 1, 0], "south": [7, 2, 0, 5],
                "west": [6, 7, 5, 4], "up": [5, 0, 1, 4], "down": [6, 3, 2, 7]}


def main(dump_dir, layout_dir, ids):
    bad = 0
    for mid in ids:
        with open(os.path.join(layout_dir, mid + ".json")) as f:
            layout = json.load(f)
        with open(os.path.join(dump_dir, mid + ".faces.json")) as f:
            parsed = json.load(f)
        W, H = layout["texture"]["width"], layout["texture"]["height"]
        # (elem, rounded position) -> list of expected uv (one per face sharing that corner)
        expect = {}
        for e in layout["elements"]:
            for face, uvs in e["faces"].items():
                for ck, uv in zip(FACE_CORNERS[face], uvs):
                    p = tuple(round(c / 16.0, 3) for c in e["corners"][ck])
                    expect.setdefault((e["name"], p), []).append((uv[0] / W, uv[1] / H))
        checked = 0
        for face in parsed:
            for x, y, z, u, v in face["v"]:
                key = (face["elem"], (round(x, 3), round(y, 3), round(z, 3)))
                cands = expect.get(key)
                if not cands:
                    print(f"  {mid}/{face['elem']}: parsed vertex {key[1]} not in layout")
                    bad += 1
                    continue
                if not any(abs(u - eu) < 1e-4 and abs(v - ev) < 1e-4 for eu, ev in cands):
                    print(f"  {mid}/{face['elem']}: uv {u:.4f},{v:.4f} at {key[1]} expected one of {cands}")
                    bad += 1
                checked += 1
        print(f"{mid:20s} {checked} parsed vertices match the painted layout" if not bad else f"{mid}: mismatches")
    print("UV CHECK OK" if bad == 0 else f"UV CHECK FAILED ({bad})")
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1], sys.argv[2], sys.argv[3:]))
