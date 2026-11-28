"""Shared part builders for the SkyForce specs (tracks, jet gear, engine effects, decal helpers).

All values are IA pixels (16 px = 1 block, +X = pilot's left, +Y = up, +Z = nose).
"""


def track_frames(m, x0, x1, y1, zb, zt, wheels, pivot_y, hub=None):
    """Four root groups track_0..track_3, each holding both tracks (left one at x0..x1, mirrored right).
    Links are 4 px apart and frame k shifts them by k px: showing 0, 1, 2, 3 in turn rolls forward.
    zb = bottom run (z0, z1), zt = top run (z0, z1), y1 = track height, wheels = [(z, y, r), ...],
    hub = ramp of the painted road-wheel hubs (default olive)."""
    spec = {"y": (0.0, y1), "zb": zb, "zt": zt, "wheels": wheels}
    if hub:
        spec["hub"] = hub
    for k in range(4):
        g = m.group(f"track_{k}", (0, pivot_y, 0))
        g.taper_y(f"track_{k}", (x0, x1, zb[0], zb[1], 0), (x0, x1, zt[0], zt[1], y1), "track",
                  faces={"west": None}, params=dict(spec, frame=k), mirror=True)


def nose_gear(gear, pivot, r=3.0, strut_top=None, half=1.5):
    """Nose leg: strut from the wheel centre up to the pivot (or strut_top), wheel radius r touching y = 0."""
    x, y, z = pivot
    g = gear.group("gear_front", pivot)
    g.box("strut_front", (x - 0.75, r, z - 0.75), (x + 0.75, strut_top or y, z + 0.75), "steel")
    g.box("wheel_front", (x - half, 0, z - r), (x + half, 2 * r, z + r), "wheel", params={"radius": r, "rim": "steel"})
    return g


def main_gear(gear, pivot, r=3.5, strut_top=None, wheel_x=None, tandem=0.0, half=1.5):
    """Left main leg at pivot plus its mirror (gear_right). wheel_x moves the wheel/strut off the pivot in x
    (clearance from wing stores); tandem > 0 adds a second wheel that many px behind (bogie)."""
    x, y, z = pivot
    wx = x if wheel_x is None else wheel_x
    gl = gear.group("gear_left", pivot)
    gr = gear.group("gear_right", (-x, y, z))
    zs = [z] if not tandem else [z + tandem / 2, z - tandem / 2]
    top = strut_top or y + 3.1
    strut = gl.box("strut_left", (wx - 0.75, r, z - 0.75), (wx + 0.75, top, z + 0.75), "steel")
    gr.mirror_of(strut, "strut_right")
    if tandem:
        beam = gl.box("bogie_left", (wx - 0.5, r - 0.5, zs[1]), (wx + 0.5, r + 0.5, zs[0]), "steel")
        gr.mirror_of(beam, "bogie_right")
    for k, wz in enumerate(zs):
        suffix = "" if not tandem else "ab"[k]
        w = gl.box(f"wheel_left{suffix}", (wx - half, 0, wz - r), (wx + half, 2 * r, wz + r), "wheel",
                   share="main_wheel", params={"radius": r, "rim": "steel"})
        gr.mirror_of(w, f"wheel_right{suffix}")
    return gl, gr


def flame(g, name, cx, cy, zpiv):
    """Afterburner cone, same size as the Faucon's (26.6 px from 1 px ahead of the pivot to the tip),
    so the shared JetRenderer scaling (FLAME_MODEL_LENGTH) stays valid."""
    g.taper_z(name, (cx - 1.2, cx + 1.2, cy - 1.2, cy + 1.2, zpiv - 25.6),
              (cx - 3.4, cx + 3.4, cy - 3.4, cy + 3.4, zpiv + 1), "flame")


def glow_quad(g, name, frm, to, facing="north", mat="glow"):
    """Single quad (all faces but `facing` dropped): engine glow discs, exhaust and tracer glows."""
    return g.box(name, frm, to, mat, faces={f: None for f in ("north", "east", "south", "west", "up", "down")
                                             if f != facing})
