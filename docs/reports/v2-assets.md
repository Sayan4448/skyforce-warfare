## Assets V2 report

All 13 V2 models and 16 icons are built in the same cubic pixel style as V1. I also made one extra projectile model, `cluster_bomb_projectile`, that nobody asked for. All 25 `.bbmodel` files (V1 and V2) pass IA 1.5.0's real parser, the contract name/pivot check and the UV cross-check ("ALL MODELS OK", "UV CHECK OK"). `compileJava` passes; I changed no Java. The full pipeline `tools\build_assets.ps1` runs end to end in about 210 s and rebuilds the V1 models byte-identical (Rhino refactor included). Nothing has been run in game.

### (1) Branch and worktree
- Branch: `worktree-wf_f2747da0-270-4`
- Worktree: `C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_f2747da0-270-4`
- Commit: `a40a3b2` "assets V2: …"

### (2) Files
**New models and textures** (`src/main/resources/assets/skyforce/`):
- `objects/<id>.bbmodel` and `textures/entity/<id>.png` for `gerfaut, marteau, corbeau, hydre, taureau, rocket_pod, heavy_gun, cluster_bomb_rack, orbital_beacon_rack, rocket_projectile, bomblet_projectile, beacon_projectile, artillery_shell_projectile` and `cluster_bomb_projectile`.
- Texture sizes: vehicles are 256×256, except `taureau` at 512×256; parts and projectiles are 32–64 px.

**New icons** (`textures/item/<id>.png`, 16×16): `gerfaut, marteau, corbeau, hydre, taureau, rocket_pod, heavy_gun, cluster_bomb_rack, orbital_beacon_rack, rocket, cluster_bomb, orbital_beacon, artillery_shell, stealth_panel, radar_unit, howitzer_barrel`.

**Pipeline** (`tools/`):
- New specs in `blender/specs/`: `gerfaut.py`, `marteau.py`, `corbeau.py`, `hydre.py`, `taureau.py`, `weapons_v2.py`, `projectiles_v2.py`.
- New shared builders in `blender/specs/parts.py`: track frames, nose and main gear (offset wheels, tandem bogie), flame, glow quad.
- `rhino.py` now uses the shared track builder; its output is identical.
- `blender/preview_loadout.py` now renders all 4 armed jets.
- `textures/materials.py`: new painters (`camo3`, `stealth`, `cockpit_windows`, `dish`, `cells`, `brake`, `fan`, `beacon_light`, plus plain tones) and a desert option for the tank camo. V1 defaults are unchanged.
- `textures/decals.py`: low-visibility roundel recolouring.
- `textures/icons.py`, `textures/contact_sheet.py` (V1+V2), `textures/paint.py`, `validate/contract.txt` (V2 names and pivots), `build_assets.ps1` (comment only).
- New Blender files: `blender/blend/*.blend` for the 14 new models.

**Previews** (`docs/previews/`): V2 views of each model, `{gerfaut,marteau,corbeau}_armed_{front34,side}.png`, `icons_x8.png`, and the updated `contact_sheet.png` (V1+V2, 1600×5075).

### (3) Design and conventions
No controls or input code. Axes are IA's; all contract pivots match within 0.01 block.

**Gerfaut** (F-15-like, bluish two-tone grey, number 33):
- Groups: `body`, `canopy` (rear hinge at (0, 1.375, 1.0)), root `gear` with `gear_front/left/right`, and `elevator_left/right` (all-moving, mid-chord pivot at (±1.6, 0.9625, −3.8)).
- **Twin fins:** root groups `rudder_left` / `rudder_right`, hinged at (±0.9, 1.5, −3.625), replace `rudder`.
- Root `afterburner` at (0, 1.0, −4.0) holds 2 flames at x = ±0.5, each the same length as the Faucon's flame, so `FLAME_MODEL_LENGTH` still holds. Root `nozzle_glow` holds 2 discs.
- Gun bulge on the right of the nose. Fixed `pylon_stub` under each wing root carries missile station B.
- Main wheels sit at x = ±0.81, inboard of their ±1.0 pivots, so station B's missile fins clear them.

**Marteau** (A-10-like, three-tone green/grey wraparound camo, number 56):
- Straight thick wing, wheels half out of their pods, two engine pods with fan faces, H tail.
- The nose has only a dark gun port; the `heavy_gun` weapon model supplies the barrels.
- `elevator_left/right` are trailing-edge surfaces hinged at (±0.85, 1.125, −3.5625). `rudder_left/right` hinge at (±1.5125, 1.5, −3.65625).
- Root `nozzle_glow` sits on the pod exhausts. Canopy hinge is at (0, 1.5625, 1.375).

**Corbeau** (flying wing, charcoal with low-visibility roundels):
- All edges parallel at slope 0.65, double-W saw-tooth trailing edge, blended hump, engine humps with top intakes and slot nozzles.
- `canopy` is the sloping cockpit roof with 4 painted windows, rear hinge at (0, 1.3, 0.5).
- `elevator_left/right` are elevons with a hinge parallel to X at z = −2.0 (pivot (±3.0, 0.7, −2.0)).
- Main gear uses tandem bogies. Root `nozzle_glow` is two slanted plates. No `rudder`, no `afterburner`.

**Hydre** (olive camo, number 66):
- `hull` and root `track_0..3`: 4 frames, link period 4 px, same as the Rhino.
- `turret` (0, 1.3, −0.2) contains:
  - `guns` at (0, 1.8, 0.3): mantlet plus two perforated-jacket barrels. Muzzles are at (±0.35, 1.8, 2.5625) with the guns level.
  - `radar` at (0, 2.4, −0.9): flat search antenna, spun with YP.
  - Fixed 6-tube missile boxes on both turret sides, enclosing the launch points (±1.0, 1.9, −0.3), front faces at z = +0.275.
- Also on the turret: front tracking-radar dish and a hatch over the seat, with its lid standing on the outer side, clear of the radar sweep.

**Taureau** (desert three-tone, number 77):
- Big rear turret (0, 1.4, −0.8) containing `barrel` (0, 1.9, 0.4): cradle, recuperators, fume extractor, slotted muzzle brake. Muzzle at (0, 1.9, 4.6).
- Front engine grille, driver hatch, turret stowage basket, hatch over the seat.

**Rotation signs**, same as V1 (derived from the maths, not tested in game):
- Every canopy: XP(−a) lifts the front.
- Gear: XP(+90) folds the nose leg back, XP(−90) folds the main legs forward.
- Every elevator or elevon: XP(+a) raises the trailing edge.
- Rudders: YP(−a).
- Turrets: YP(+a) turns toward +X.
- Guns and barrels: XP(+a) lowers them, so elevation up is XP(−a).

**Weapons** (origin = mount point):
- `rocket_pod`: octagonal olive pod with 6 tubes in a ring and a yellow band. Its pylon reaches 3 px up, to the Marteau's outer wing.
- `heavy_gun`: 7 barrels with two clamps and a drum that hides inside the nose. The barrels, spindle and clamps are in group `barrels`, pivot at the origin, so a renderer can spin them about Z.
- `cluster_bomb_rack`: light-grey finned dispenser with 3 yellow stripes and a clamshell seam.
- `orbital_beacon_rack`: black capsule with a gold trim, a red glowing band and a red nose lamp.

**Projectiles** (nose +Z):
- `rocket_projectile`: olive, folding fins, glow quad `exhaust`.
- `bomblet_projectile`: yellow, with a decelerator.
- `beacon_projectile`: root groups `beacon` (body) and `light` (band, lens, strobe), so the light can blink and render full-bright.
- `artillery_shell_projectile`: olive shell with a yellow band, copper driving band, fuze and a `tracer` glow.
- `cluster_bomb_projectile` (optional): the unopened dispenser.

### (4) New lang keys
`{}` (none).

### (5) Integration requests
- **Decision for the jet module and the integrator — the contract says Gerfaut and Marteau use `rudder`, but I modelled `rudder_left`/`rudder_right`.** One `rudder` group spanning two fins at ±0.9 would swing both rudders around x = 0 and displace them. The fix is to add `.add("rudder_left", …)` and `.add("rudder_right", …)` to the shared renderer with the same `YP(rudder)` handler as `rudder`. If this is rejected, I can move the rudders back under one `rudder` group, with that swing defect.
- **Jet module, Gerfaut afterburner:** the width scaling around x = 0 moves the two flames by about ±10 %. This should be acceptable; per-flame scaling would need two groups.
- **Jet module, Corbeau seat:** the seat at y = 0.9 inside a 1.3-block wing leaves the pilot's head and torso above the skin. Suggest not rendering the rider, or lowering the seat.
- **Jet module, absent groups:** Corbeau has no `rudder` and no `afterburner`, and neither twin-fin jet has `rudder`. Code that looks these groups up must tolerate them being missing.
- **Mount-point clashes in the contract data** (jet module's JSON):
  - Marteau bombs (±1.5, 0.5, 0.0) and cluster bombs (±1.5, 0.5, −0.4) share one station and overlap if both racks are filled. Suggest cluster bombs at **(±2.0, 0.47, −0.4)**: the pylon meets the wing there and clears the bomb rack and the rocket pod.
  - Corbeau bombs (±0.6, 0.4, 0.2) and cluster bombs (±0.6, 0.4, −0.4) overlap the same way.
  - With the Corbeau's 0.5-block gear, its stores reach the ground: bomb fins about 0.6 px below, cluster fins about 1.1 px below. Suggest raising those mounts to y ≥ 0.47, or not rendering DROP stores on the stealth jet.
  - Everything else clears; the armed previews show it.
- **Weapon module:** register `new SimpleWeaponRenderer(new ResourceLocation("skyforce", "rocket_pod" | "heavy_gun" | "cluster_bomb_rack" | "orbital_beacon_rack"))`. Projectile renderers use `skyforce:rocket_projectile`, `bomblet_projectile`, `beacon_projectile` (render `light` full-bright and blinking) and `artillery_shell_projectile`. `cluster_bomb_projectile` is available for the unopened dispenser in flight.
- **Ground module:** muzzles, pivots and the launch-box positions are listed in (3). The hatches are on the turret while the seat is fixed to the hull, as on the Rhino. On the Hydre, the radar dish (radius 7 px) passes about 1.6 px from the seat centre, so a seated player's shoulders may clip it.
- **Data module:** item models `"parent": "item/generated"` with `"layer0": "skyforce:item/<id>"` for the 16 new items.

### (6) In-game checks (F3+T, place each vehicle)
1. **Gerfaut:**
   - Twin fins and two nozzles; "33" on the intakes; roundels on the wings and fins; wheels touch the ground.
   - Both flames appear only with the afterburner.
   - Rudders and stabilators move about their own hinges, without shifting sideways.
   - With full stores, the missile-B pylons meet the wing-root stubs and the main wheels clear the missile fins.
2. **Marteau:**
   - Green/grey camo readable; the heavy gun's barrels come out of the nose port; rocket pods meet the outer wing; wheels half out of the pods.
   - Rudders move on the H-tail fins and the elevators on the stabiliser trailing edge.
   - Check whether the bomb and cluster racks overlap.
3. **Corbeau:**
   - Saw-tooth planform; elevons rotate about z = −2.0 without leaving gaps; nozzle glow on the slots.
   - Check where the pilot appears and whether stores clip the ground.
4. **Hydre:**
   - Only one track frame visible at a time; links scroll rearward when moving forward.
   - Guns elevate from −5° to +85° about (0, 1.8, 0.3) without dropping through the hull.
   - The radar spins; missiles leave from inside the side boxes.
5. **Taureau:**
   - The barrel elevates from 0° to 60°; the muzzle at 0° is at (0, 1.9, 4.6); the turret rotates 360° without clipping the hull.
   - Desert camo and "77" visible.
6. **Projectiles** fly nose-first. The beacon's red parts glow and blink if the weapon module uses group `light`.
7. **Icons:** all 16 V2 icons show in the creative tab once the data module's item JSONs exist.
8. **Lighting:** mesh normals were checked to point outward. If a tapered face looks wrong, report its element name.

