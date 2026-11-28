"""UV check for the V5 models, like tools/validate/check_uv.py but aware of turned elements.

V1-V4 models never turned an element, so check_uv.py compares parsed vertices with the layout corners as they
are. V5 turns some elements about an origin (octagonal hulls, rings, shards): IA keeps a cube's corners
unturned (the rotation is applied when rendering) but a mesh's vertices arrive already turned (exporter bakes
the rotation). This script applies the same rotation (IA/JOML rotationZYX, degrees) to the layout corners of
turned meshes before matching, with a small position tolerance.

Usage (after tools/validate/validate.ps1 wrote the IA dump):
  python tools/blender/check_uv_v5.py [dump_dir] [layout_dir] [id ...]   (defaults: tools/build/validate/dump,
  tools/build, the six V5 models)
"""
import json
import math
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.dirname(os.path.dirname(HERE))
FACE_CORNERS = {"north": [3, 6, 4, 1], "east": [2, 3, 1, 0], "south": [7, 2, 0, 5],
                "west": [6, 7, 5, 4], "up": [5, 0, 1, 4], "down": [6, 3, 2, 7]}
V5 = ["mothership", "meteor_rock", "cruise_missile", "mirv_missile", "mirv_warhead", "jupiter_station"]


def rot_zyx(deg):
    rx, ry, rz = (math.radians(a) for a in deg)
    cx, sx, cy, sy, cz, sz = math.cos(rx), math.sin(rx), math.cos(ry), math.sin(ry), math.cos(rz), math.sin(rz)
    Rx = ((1, 0, 0), (0, cx, -sx), (0, sx, cx))
    Ry = ((cy, 0, sy), (0, 1, 0), (-sy, 0, cy))
    Rz = ((cz, -sz, 0), (sz, cz, 0), (0, 0, 1))

    def mul(A, B):
        return tuple(tuple(sum(A[i][k] * B[k][j] for k in range(3)) for j in range(3)) for i in range(3))
    return mul(Rz, mul(Ry, Rx))


def main(dump_dir, layout_dir, ids):
    bad = 0
    for mid in ids:
        with open(os.path.join(layout_dir, mid + ".json")) as f:
            layout = json.load(f)
        with open(os.path.join(dump_dir, mid + ".faces.json")) as f:
            parsed = json.load(f)
        W, H = layout["texture"]["width"], layout["texture"]["height"]
        expect = {}  # elem -> [(position in blocks, uv)]
        for e in layout["elements"]:
            corners = e["corners"]
            if e["kind"] == "mesh" and any(abs(a) > 1e-6 for a in e["rot"]):
                R, o = rot_zyx(e["rot"]), e["origin"]
                corners = [tuple(o[i] + sum(R[i][k] * (p[k] - o[k]) for k in range(3)) for i in range(3))
                           for p in corners]
            for face, uvs in e["faces"].items():
                for ck, uv in zip(FACE_CORNERS[face], uvs):
                    p = tuple(c / 16.0 for c in corners[ck])
                    expect.setdefault(e["name"], []).append((p, (uv[0] / W, uv[1] / H)))
        checked, local_bad = 0, 0
        for face in parsed:
            cands_all = expect.get(face["elem"], [])
            for x, y, z, u, v in face["v"]:
                cands = [uv for p, uv in cands_all if abs(p[0] - x) < 2e-3 and abs(p[1] - y) < 2e-3 and abs(p[2] - z) < 2e-3]
                if not cands:
                    print(f"  {mid}/{face['elem']}: parsed vertex ({x:.3f}, {y:.3f}, {z:.3f}) not in layout")
                    local_bad += 1
                    continue
                if not any(abs(u - eu) < 1e-4 and abs(v - ev) < 1e-4 for eu, ev in cands):
                    print(f"  {mid}/{face['elem']}: uv {u:.4f},{v:.4f} at ({x:.3f}, {y:.3f}, {z:.3f}) expected {cands}")
                    local_bad += 1
                checked += 1
        bad += local_bad
        print(f"{mid:20s} {checked} parsed vertices match the painted layout" if not local_bad else f"{mid}: {local_bad} mismatches")
    print("UV CHECK OK" if bad == 0 else f"UV CHECK FAILED ({bad})")
    return 1 if bad else 0


if __name__ == "__main__":
    a = sys.argv[1:]
    sys.exit(main(a[0] if a else os.path.join(REPO, "tools", "build", "validate", "dump"),
                  a[1] if len(a) > 1 else os.path.join(REPO, "tools", "build"), a[2:] or V5))
