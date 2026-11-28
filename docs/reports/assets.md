## Report: assets module (SkyForce V1)

All 11 models load through IA 1.5.0's real parser. A second check confirms that every UV IA computes matches the painted texture. compileJava passes; I changed no Java. Two commits.

### (1) Branch / worktree
- Branch: `worktree-wf_918910f3-3e5-5`
- Worktree: `C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_918910f3-3e5-5`
- Commits: `29ab7aa` and `6450efc` ("assets: …").

### (2) Files created (all inside my ownership, plus the preview folder the task asked for)
- **Models**, 11 files in `src/main/resources/assets/skyforce/objects/`: `faucon`, `rhino`, `mule`, `jet_gun`, `missile_pod`, `bomb_rack`, `flare_launcher`, `missile_projectile`, `bomb_projectile`, `shell_projectile`, `orbital_satellite` (`.bbmodel`).
- **Model textures**: `src/main/resources/assets/skyforce/textures/entity/<same 11 ids>.png`. The three vehicles are 256x256, the rest 32 to 64 px.
- **Item icons**, 18 at 16x16 in `src/main/resources/assets/skyforce/textures/item/`: `faucon`, `rhino`, `mule`, `jet_gun`, `missile_pod`, `bomb_rack`, `flare_launcher`, `missile`, `bomb`, `tank_shell`, `flare_cartridge`, `jet_engine`, `armor_plate`, `tank_track`, `wheel`, `targeting_computer`, `orbital_core`, `orbital_remote`.
- **Previews** in `docs/previews/`:
  - `<vehicle>_{front34,rear34,side,top}.png`
  - `<part>_{front34,rear34}.png`
  - `faucon_armed_{front34,side}.png`: the Faucon with its weapon models placed at the contract mount points.
  - `icons_x8.png`
  - `contact_sheet.png`, the labelled montage for Sayan.
- **Pipeline** in `tools/`:
  - `build_assets.ps1` rebuilds everything with one command: `powershell -ExecutionPolicy Bypass -File tools\build_assets.ps1 [ids]`. It takes about 90 s.
  - `blender/sfspec.py`: the spec format. Parts are boxes or tapered boxes, with a pivot, a parent group and a material.
  - `blender/specs/{faucon,rhino,mule,weapons,projectiles,satellite}.py`: one spec per model.
  - `blender/build_scene.py`: builds the Blender scene with UVs and the texture set to Closest, renders the previews, saves the `.blend` and calls the exporter.
  - `blender/export_bbmodel.py`: the exporter, run inside Blender. It also works on its own: `blender -b x.blend --python export_bbmodel.py -- out.bbmodel tex.png`. Re-exporting a saved `.blend` gives a byte-identical file.
  - `blender/preview_loadout.py`: renders the armed Faucon.
  - `blender/blend/*.blend`: 11 files Sayan can open in Blender.
  - `textures/paint.py`: packs the UV atlas and paints the textures.
  - `textures/materials.py`, `textures/decals.py`, `textures/icons.py`, `textures/contact_sheet.py`.
  - `validate/LoadTest.java`, `validate/stub/.../ResourceLocation.java`, `validate/contract.txt`, `validate/check_uv.py`, `validate/validate.ps1`: the validator. It finds the IA jar, gson, joml and log4j in the Gradle cache.
  - `tools/.gitignore`. Intermediate files go to `tools/build/`, which the root `.gitignore` already ignores.

### (3) Design summary
**Pipeline:**
1. The Python spec describes each part in IA pixel axes (+Y up, +Z nose, +X pilot's left).
2. The painter packs one texture rect per face, with a 1 px edge gutter. UVs are planar projections, so 1 texel equals 1 world pixel even on tapered faces.
3. It paints in pixel-art style:
   - tone ramps per material, light from the top-left with a polygon-aware bevel, and grain;
   - camo computed in world space, so patches continue across faces;
   - panel lines, rivets, edge wear and dirt;
   - an original insignia: navy disc, white ring, yellow falcon chevron (no country colours);
   - numbers: 07 on the Faucon, 21 on the Rhino, 42 on the Mule.
4. Blender builds the scene and renders the previews (Workbench, studio light, cavity, ground shadow).
5. The exporter writes cube elements for axis-aligned boxes and mesh quads for tapered ones. Groups always get `"visibility": true`. Texture names are `<id>.png` with `model_format` set to `"free"`.

**Validation, all passing:**
- IA parse succeeds and face counts are above 0.
- No NaN; normals have unit length, and mesh normals point outward.
- UVs stay inside the texture.
- Texture location is `skyforce:textures/entity/<id>.png`.
- Every group is visible.
- Contract names exist, and root groups are really at the root.
- Pivots match the contract to within 0.01 block.
- UV cross-check: every vertex IA parses gets the UV the painter intended, so the in-game texture mapping equals the preview.

**Notes for the Java modules:**

*Faucon*
- Groups: `body`, `canopy`, root `gear` containing `gear_front`/`gear_left`/`gear_right`, plus `elevator_left`, `elevator_right`, `rudder`, and root groups `afterburner` and `nozzle_glow`. All pivots are exactly as in the contract.
- Canopy: the hinge is at the rear. `Axis.XP.rotationDegrees(-a)` lifts the front.
- Gear: `XP(+90)` folds the wheels rearward; `XP(-90)` folds them forward.
- Elevators are all-moving and the pivot is mid-chord: `XP(+a)` raises the trailing edge (nose-up).
- Rudder: the hinge is at its leading edge. `YP(-a)` swings the trailing edge to +X (the pilot's left).
- `afterburner`: one tapered flame, blue at the nozzle, then white, orange, red, with shock rings, 1.5 blocks long. Render it with `LightTexture.FULL_BRIGHT`.
- `nozzle_glow`: element `glow_disc` is a single orange quad inside the nozzle; also FULL_BRIGHT.
- Canopy glass elements: `glass_canopy_rear` and `glass_canopy_front`. Their texels have alpha 165–200, so they render opaque with IA's default cutout. A renderer can make them translucent by using `entityTranslucent` for names starting with `glass`.
- The wings are a cropped delta (tip chord from z −2.6 to −1.375). This puts the missile pylons at (±1.9, 0.75, −0.6) under the wing.

*Rhino*
- Groups: `hull`, and `turret` containing `barrel` and `mg`.
- Turret: `YP(+a)` turns the muzzle toward +X. The guide's `YP(-turretYaw)` is consistent with this.
- Barrel: `XP(+a)` lowers the muzzle (+xRot means looking down).
- Root groups `track_0`..`track_3` each hold both tracks. Links are 4 px apart, and each frame is shifted 1 px. Showing frames in the order 0, 1, 2, 3 makes the tank roll forward; for example `frame = floor(distance·16) & 3`, run backward when reversing. Rust spots move with the links.
- The hatch is at the seat (0.4, 1.55, −0.6), with the lid standing open. A whip antenna sits on the turret.

*Mule*
- Groups: `body`; `steer_fl` containing `wheel_fl`; `steer_fr` containing `wheel_fr`; `wheel_rl` and `wheel_rr` at the root.
- Each wheel is two crossed boxes (a chunky octagon) with radius 0.4 and centre y = 0.4.
- Wheel spin: `XP(+deg)` moves the top of the wheel toward +Z, i.e. forward roll. Steering is `YP`.
- Other parts: roll bar, windshield (`glass_windshield`), two seats, steering wheel, spare wheel, jerry can, antenna.

*Weapon models (origin = mount point)*
- `jet_gun`: points +Z and is about 1 block long.
- `missile_pod`: the pylon rises 1 px above the mount and extends behind it; the missile is 1.8 blocks long with its nose ahead of the wing.
- `bomb_rack`: the pylon rises 2.5 px to reach the fuselage. The bomb's lowest fin is about 0.2 px above the ground when parked with the gear down.
- `flare_launcher`: small tube box with hazard stripes.

*Projectiles (nose +Z, centred)*
- `missile_projectile`: has a tail glow quad named `exhaust`.
- `bomb_projectile`.
- `shell_projectile`: brass case, steel tip, tracer quad named `tracer`.
- `orbital_satellite`: the lens faces +Z.

**Controls:** none. This module adds no input code.

### (4) New lang keys
`{}` (none).

### (5) Registry / integration requests
- No new registry objects are needed.
- The data module's item models should use `"parent": "item/generated"` with `"layer0": "skyforce:item/<id>"` for all 18 items listed above.
- The weapon module should register its renderers like this: `new SimpleWeaponRenderer(new ResourceLocation("skyforce", "<jet_gun|missile_pod|bomb_rack|flare_launcher>"))`. Use the ResourceLocation constructor, not the String one.
- Projectile renderers should use the models `skyforce:missile_projectile`, `skyforce:bomb_projectile` and `skyforce:shell_projectile`.

### (6) Known risks and what to check in game
Nothing has been run in game; only the parser was exercised.

1. **Faucon (F3+T reload, place it on the ground):**
   - Grey two-tone camo, chevron roundels on the wings and fin, "07" on both intakes.
   - The wheels touch the ground with no floating or sinking.
   - The cyan canopy is opaque, so the pilot's head is hidden unless the jet renderer makes the glass translucent.
   - The flame and nozzle glow show only when Java renders them.
2. **Weapons fitted on the Faucon:** the missile pylons meet the wing underside, the bomb pylon meets the belly, and the gun pod sits on the right side of the nose. `faucon_armed_*.png` shows the intended result. If anything floats, the mount coordinates in `faucon.json` and the model origins disagree.
3. **Rhino:**
   - Only one of `track_0..3` should be visible at a time. If several are drawn there will be z-fighting.
   - While moving forward the links should scroll rearward along the top run; if they go the wrong way, reverse the frame order.
   - The turret and barrel rotate about their pivots, and the barrel tip should sit at (0, 1.75, 3.5).
4. **Mule:** the four wheels spin about their centres without wobbling, the front wheels steer, and the roll bar and windshield look right.
5. **Projectiles:** missiles and bombs fly nose-first (+Z = direction of travel).
6. **Lighting:** shading is flat per face, as IA does. All mesh normals were checked to point outward. If one face of a tapered part looks too dark, report the element name.
7. **Icons:** all 18 appear in the creative tab, which depends on the data module's item JSONs.
8. **Repo size:** about 4.8 MB of preview PNGs (the contact sheet and icon sheet are full colour, the rest use a 256-colour palette) and about 1.1 MB of `.blend` files are committed. Rebuilding rewrites the binary files.

Not covered: Blockbench was not opened, so loading the files there is untested (IA ignores the fields Blockbench needs). The rotation signs above come from the maths, not from the game.