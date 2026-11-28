"""V3 cockpit builders (docs/V3-CONTRACT.md section 1): hollow hull section, interior (group `cockpit`) and
bubble canopy (glass_* elements + thin frames), all sized for the seated player.

The player keeps its real size while the aircraft is scaled, so every size here is given in world blocks
relative to the seat (the JSON passenger position) and converted to spec px by SeatFrame. A seated player
(riding offset -0.35, model scale 0.9375, legs raised ~81 deg, arms forward 36 deg) occupies, relative to
the seat: hips 0.35, shoulder joints 0.94, shoulder tops 1.06, eyes 1.27, head top 1.53; shoulders +-0.47
wide with the arms; thighs/shins forward to z ~0.70 between y 0.13 and 0.47; hands near (+-0.35, 0.37, 0.41).
"""

# seat-relative world blocks
RIM = 0.97      # sill: only the head and the top of the shoulders show above it
TOP = 1.68      # canopy crown (head top 1.53)
TUB_W = 0.50    # inner half-width of the tub (arms reach 0.47)
FLOOR = -0.06   # tub floor (lowest leg point ~0.13)
W_RIM = 0.53    # canopy half-width at the sill
W_TOP = 0.30    # canopy half-width at the crown (head 0.23)
FRAME = 0.0625  # one world pixel: canopy frames and rails


class SeatFrame:
    """Seat-relative world blocks -> spec px of a model whose spec is later scaled by `scale`."""

    def __init__(self, seat, scale):
        self.s = float(scale)
        self.o = tuple(c * 16.0 for c in seat)  # seat in spec px (contract seat in V1/V2 blocks)

    def l(self, d):
        return d * 16.0 / self.s

    def x(self, d):
        return self.o[0] + self.l(d)

    def y(self, d):
        return self.o[1] + self.l(d)

    def z(self, d):
        return self.o[2] + self.l(d)

    def p(self, dx, dy, dz):
        return (self.x(dx), self.y(dy), self.z(dz))

    def rel_y(self, spec_y):
        return (spec_y - self.o[1]) * self.s / 16.0

    def rel_z(self, spec_z):
        return (spec_z - self.o[2]) * self.s / 16.0


def box(g, f, name, a, b, mat, **kw):
    """Box between two seat-relative world points."""
    return g.box(name, f.p(*a), f.p(*b), mat, **kw)


def hull_section(g, f, z0, z1, outer0, outer1, mat, name="pit", rim=RIM, floor=FLOOR, tub_w=TUB_W,
                 drop_ends=True, sill_mat=None):
    """Hollow hull between spec z0 < z1: the lower hull under the tub floor and two side walls up to the rim.
    outer0/outer1 = (half_width, bottom_y) of the outer hull at z0 / z1 in spec px (linear in between).
    The floor face and the walls' inner faces are painted as cockpit interior; ends are dropped by default
    (the neighbouring hull pieces close them)."""
    yf, yr, tx = f.y(floor), f.y(rim), f.l(tub_w)
    (w0, b0), (w1, b1) = outer0, outer1
    ends = {"north": None, "south": None} if drop_ends else {}
    g.taper_z(name + "_lower", (-w0, w0, b0, yf, z0), (-w1, w1, b1, yf, z1), mat,
              faces=dict(ends, up="cockpit"))
    wall_faces = dict(ends, west="cockpit", down=None)
    if sill_mat:
        wall_faces["up"] = sill_mat
    g.taper_z(name + "_wall", (tx, w0, yf, yr, z0), (tx, w1, yf, yr, z1), mat, faces=wall_faces, mirror=True)


def coaming(g, f, z0, z_flat, z1, hull, mat, name="coaming", rim=RIM):
    """Raised cockpit front for hulls lower than the sill: from z0 (tub front) to z_flat its top stays at the
    rim (the windscreen base sits on it), then it slopes down to the hull top at z1. hull(z) -> (half_width,
    top_y) of the hull below, spec px. The face toward the pilot is cockpit interior."""
    yr = f.y(rim)
    (wa, ta), (wb, tb), (wc, tc) = hull(z0), hull(z_flat), hull(z1)
    g.taper_z(name, (-wa, wa, ta, yr, z0), (-wb, wb, tb, yr, z_flat), mat,
              faces={"down": None, "north": "cockpit", "south": None})
    g.hexa(name + "_slope", lambda ix, iy, iz: (
        (1 if ix else -1) * (wb, wc)[iz], ((tb, tc)[iz], (yr, tc + 0.35)[iz])[iy], (z_flat, z1)[iz]),
        mat, faces={"down": None, "north": None})


def interior(m, f, z_rear=-0.42, z_front=0.95, panel_z=0.82, panel_top=0.93, side_stick=True, hud=True,
             name="cockpit", console_w=(0.29, TUB_W), rear_bulkhead=False, pivot=None, deck=None,
             deck_faces=None, parent=None, tag="", sight=False, screens=("radar", "attitude")):
    """Group `cockpit` (root, or under `parent`): ejection seat, side consoles, stick + throttle, instrument
    panel with pixel screens and dials (face toward the pilot), glare shield, optional HUD combiner (glass_hud),
    pedals. deck = (z_back, top_y): avionics deck filling a long tub behind the seat (under a long canopy).
    tag suffixes every element name (two crew stations in one model); sight adds a gunner's sight hood."""
    g = (parent or m.root).group(name, pivot or f.p(0, 0, 0))
    ci, co = console_w

    def box(g_, f_, name_, a, b, mat, **kw):  # noqa: F811 (tagged names)
        return g_.box(name_ + tag, f_.p(*a), f_.p(*b), mat, **kw)
    if deck:
        zb, top = deck
        box(g, f, "deck", (-TUB_W, FLOOR, zb), (TUB_W, top, z_rear), "cockpit",
            faces=dict({"up": "console"}, **(deck_faces or {})))
        box(g, f, "deck_rack", (-0.30, top, zb + 0.08), (0.30, top + 0.10, zb + 0.30), "gunmetal")
    # ejection seat: pan, back, headrest behind the head (head back face at z -0.23), rails, firing handle
    box(g, f, "seat_pan", (-0.2, 0.08, -0.22), (0.2, 0.22, 0.24), "seat")
    box(g, f, "seat_back", (-0.21, 0.12, -0.32), (0.21, 1.02, -0.17), "seat")
    box(g, f, "headrest", (-0.17, 1.02, -0.36), (0.17, 1.42, -0.25), "seat")
    box(g, f, "seat_rail", (0.21, FLOOR, -0.36), (0.26, 1.10, -0.18), "black", mirror=True)
    box(g, f, "seat_base", (-0.22, FLOOR, -0.30), (0.22, 0.08, 0.20), "black")
    box(g, f, "eject_handle", (-0.07, 0.22, 0.16), (0.07, 0.30, 0.24), "hazard")
    if rear_bulkhead:
        box(g, f, "bulkhead", (-TUB_W, FLOOR, z_rear - 0.05), (TUB_W, RIM - 0.02, z_rear), "cockpit",
            faces={"north": None})
    # side consoles (hands rest on them), side stick on the right (-X), throttle on the left (+X)
    box(g, f, "console", (ci, FLOOR, -0.30), (co, 0.30, 0.70), "cockpit", faces={"up": "console", "east": None},
        mirror=True)
    if side_stick:
        box(g, f, "stick_base", (-0.40, 0.30, 0.34), (-0.32, 0.34, 0.46), "black")
        box(g, f, "stick", (-0.38, 0.34, 0.38), (-0.34, 0.46, 0.42), "black")
        box(g, f, "stick_grip", (-0.39, 0.46, 0.37), (-0.33, 0.52, 0.44), "gunmetal")
    else:
        box(g, f, "stick", (-0.03, 0.05, 0.36), (0.03, 0.52, 0.42), "black")
        box(g, f, "stick_grip", (-0.04, 0.52, 0.35), (0.04, 0.60, 0.43), "gunmetal")
    box(g, f, "throttle_track", (0.32, 0.30, 0.05), (0.40, 0.33, 0.40), "black")
    box(g, f, "throttle", (0.34, 0.33, 0.24), (0.38, 0.44, 0.29), "black")
    box(g, f, "throttle_grip", (0.33, 0.44, 0.22), (0.40, 0.50, 0.31), "gunmetal")
    # instrument panel: screens/dials on the face seen by the pilot (north = -Z), centre pedestal, pedals
    pw = TUB_W - 0.02
    box(g, f, "panel", (-pw, 0.38, panel_z), (pw, panel_top, panel_z + 0.07), "cockpit",
        faces={"north": "instruments"}, params={"left": screens[0], "right": screens[1]})
    box(g, f, "pedestal", (-0.10, FLOOR, 0.60), (0.10, 0.38, panel_z + 0.07), "cockpit",
        faces={"north": "console", "up": "console"})
    box(g, f, "pedal", (0.12, 0.05, 0.74), (0.24, 0.24, 0.78), "black", mirror=True)
    # glare shield over the panel, up to the windscreen base
    box(g, f, "glare", (-pw + 0.02, panel_top, panel_z - 0.08), (pw - 0.02, panel_top + 0.07, z_front + 0.06),
        "black")
    if hud:
        hy = panel_top + 0.07
        box(g, f, "hud_base", (-0.10, hy, panel_z + 0.02), (0.10, hy + 0.04, panel_z + 0.10), "gunmetal")
        box(g, f, "glass_hud", (-0.09, hy + 0.04, panel_z + 0.06), (0.09, hy + 0.20, panel_z + 0.0725),
            "hud_glass", faces={"down": None})
    if sight:
        hy = panel_top + 0.07
        box(g, f, "sight_hood", (-0.09, hy, panel_z - 0.10), (0.09, hy + 0.12, panel_z + 0.06), "black")
        box(g, f, "sight_eyepiece", (-0.06, hy + 0.02, panel_z - 0.13), (0.06, hy + 0.10, panel_z - 0.10),
            "gunmetal", faces={"north": "lens"})
    return g


def _section(f, w_bot, y_bot, w_top, y_top, z):
    """Trapezoid canopy section (half-widths) at seat-relative z -> spec px tuple."""
    return (f.l(w_bot), f.y(y_bot), f.l(w_top), f.y(y_top), f.z(z))


def _hexa(g, name, sa, sb, mat, **kw):
    """Hexahedron between two trapezoid sections sa (rear) and sb (front): (w_bot, y_bot, w_top, y_top, z)."""
    def corner(ix, iy, iz):
        s = (sa, sb)[iz]
        w = s[0] if iy == 0 else s[2]
        return ((w if ix else -w) + 0.0, s[1] if iy == 0 else s[3], s[4])
    return g.hexa(name, corner, mat, **kw)


def canopy(can, f, z_rear, rear, z_main, z_bow, z_ws, ws, rim=RIM, top=TOP, w_rim=W_RIM, w_top=W_TOP,
           rail_front=None, rear_face=True, bow=True, mid_bow=True, tag="", front_face=True):
    """Bubble canopy in group `can` (seat-relative world blocks):
    rear section at z_rear = (w_bot, y_bot, w_top, y_top), constant section from z_main to z_bow,
    windscreen from z_bow to z_ws where its section is ws = (w_bot, y_bot, w_top, y_top).
    Glass elements: glass_canopy_rear, glass_canopy, glass_windscreen (no hidden joint faces, so translucent
    rendering shows one layer). Thin frames: front bow, optional mid bow, sill rails."""
    main = (w_rim, rim, w_top, top)
    s_rear = _section(f, *rear, z_rear)
    s_m0 = _section(f, *main, z_main)
    s_m1 = _section(f, *main, z_bow)
    s_ws = _section(f, *ws, z_ws)
    rear_faces = {"down": None, "south": None}
    if not rear_face:
        rear_faces["north"] = None
    _hexa(can, "glass_canopy_rear" + tag, s_rear, s_m0, "glass", faces=rear_faces)
    _hexa(can, "glass_canopy" + tag, s_m0, s_m1, "glass", faces={"down": None, "north": None, "south": None})
    ws_faces = {"down": None, "north": None}
    if not front_face:
        ws_faces["south"] = None
    _hexa(can, "glass_windscreen" + tag, s_m1, s_ws, "glass", faces=ws_faces)
    t, o = FRAME, 0.02  # frame thickness, inset under the glass surface

    def arch(name, z, sec):
        wb, yb, wt, yt = sec
        can.box(name + "_top", f.p(-wt - t, yt - o, z - t / 2), f.p(wt + t, yt + t, z + t / 2), "frame")
        # slanted post from the sill to the crown, just outside the glass (left one, mirrored)
        can.hexa(name + "_post", lambda ix, iy, iz: (
            f.l((wb, wt)[iy] + (t if ix else -o)), f.y((yb, yt)[iy]), f.z(z + (t / 2 if iz else -t / 2))),
            "frame", mirror=True)
    if bow:
        arch("canopy_bow" + tag, z_bow, main)
    if mid_bow:
        arch("canopy_mid" + tag, z_main, main)
    zf = z_ws if rail_front is None else rail_front
    can.box("canopy_rail" + tag, f.p(w_rim - o, rim - t, z_rear), f.p(w_rim + t, rim + t * 0.6, zf), "frame",
            mirror=True)
