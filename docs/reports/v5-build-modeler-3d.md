## (1) Branch, checkout, commit
- Branch: `worktree-wf_02d9b2bc-9d4-7`
- Checkout: `C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_02d9b2bc-9d4-7`
- Commit: `bdb2546` ("modeler-3d V5: 6 original cubic models ...")
- Checks run: IA's real parser (`tools/validate/validate.ps1`) prints "ALL MODELS OK" (all 44 models, including the 6 new ones). The new rotation-aware UV check, `tools/blender/check_uv_v5.py`, prints "UV CHECK OK" (7348 vertices). `gradlew compileJava processResources` reports BUILD SUCCESSFUL. I did not launch the game.

## (2) Files (48, all new; no existing file was modified)
- Models: `src/main/resources/assets/skyforce/objects/{mothership,meteor_rock,cruise_missile,mirv_missile,mirv_warhead,jupiter_station}.bbmodel`
- Textures: `src/main/resources/assets/skyforce/textures/entity/<same 6 ids>.png`. Each texture is also embedded in its bbmodel. IA loads models from `skyforce:textures/entity/<id>.png`, the same path the V1-V4 models use.
- Pipeline (`tools/blender/`):
  - `specs/space_v5.py`: the 6 model specs, plus the `round_y` (octagonal body of revolution), `disc_stack`, `octagon_ring`, `bar`, `swept_fin` and `_half_body` helpers, and `RENDER_SCALE`.
  - `space_v5_paint.py`: 11 new painters registered into `materials.PAINTERS`/`RAMPS`, the same way V4 did it.
  - `build_v5.py`: paint → Blender → bbmodel → previews → contact sheet.
  - `preview_v5.py`, `contact_sheet_v5.py`, `check_uv_v5.py`.
  - `blend/<6 ids>.blend`.
- `docs/CREDITS-MODELS.md`
- `docs/previews/contact_sheet_v5.png` plus 23 previews: `<id>_front34/rear34`, `mothership_{belly,bottom,top,side,top34}`, `meteor_rock_{lead,below}`, `v5_lineup_scale`, `v5_ground_pov`, `v5_lineup_small`.
- Licensing: no third-party asset was downloaded, so every model is original. The Blender MCP asset libraries are switched off in Sayan's Blender (`polyhaven`/`polypizza`/`sketchfab`: "off"), so a CC0 import was not possible. `CREDITS-MODELS.md` records this and marks the V5-RESEARCH candidates as not used.

## (3) Design
Units are model px (16 px = 1 block). +X = left, +Y = up, nose/front = +Z. Every model is centred on the origin at scale 1. Parts meant to glow sit in a root group `glow` (V4 convention). There are no controls: these are models only.

**mothership** (172 × 64 × 182 px)
- Recommended render scale: ×7 (about 75 × 28 × 80 blocks); ×6 to ×9 stays inside 60-100 blocks.
- Hull: stepped octagonal saucer with a forward wedge prow and keels. Glass command dome, spire, bridge tower, 4 turrets, radial spines, 2 engine pods with violet exhausts, swept tail fins and swept side blades. Plates follow concentric and radial seams, with lit window rows.
- Belly (what players look up at): glowing green core and 4 open iris petals whose inner faces carry green circuit traces. 4 focusing prongs converge on a beam focus point at (0, -31, 0) px, which is 13.6 blocks below the origin at ×7. 2 octagonal charge rings, octagonal light rings flush under the belly and the rim, rings of painted light dots, and a glowing rim strip.
- Element count: 143 (81 cubes + 62 meshes). This is above the ~60-100 target; I kept the extra detail on purpose.
- Root groups (pivots in blocks):
  - `hull`
  - `glow`
  - `doors`, holding `door_px`@1.375,-0.9375,0, `door_nx`@-1.375,-0.9375,0, `door_pz`@0,-0.9375,1.375 and `door_nz`@0,-0.9375,-1.375. The petals are OPEN in the model. To close them, turn the x doors about Z and the z doors about X.
  - `rings`@0,-1.375,0 (spin about Y).

**meteor_rock** (48 × 40 × 60 px)
- Recommended scale: ×5 (about 15 × 12 × 19 blocks); ×8 gives about 30 blocks.
- Craggy moon fragment: procedural voxel mass, greedy-merged into boxes with hidden faces dropped. One flat fracture face, carved and painted craters, 5 tilted half-buried shards.
- Glowing magma veins and a charred cap sit mostly on the leading +Z face, the flight direction.
- 83 cubes, one root group `rock`.

**cruise_missile** (72 px = 4.5 blocks long, scale 1)
- Nose tip at z = +29 px; nose camera window centred at (0, -2.9, 23.5) px.
- Belly intake, X tail, white body with a yellow warhead band.
- Groups:
  - `missile`
  - `wings` (deployed): `wing_l`@0.156,0.031,0.125 and `wing_r`@-0.156,0.031,0.125; turn them about Y to fold.
  - `booster`@0,0,-1.625 (dark, with a hazard band and a nozzle glow); hide it after burnout.
  - `glow`

**mirv_missile** (105 px = 6.6 blocks long, body 1.25 blocks, scale 1)
- 3 stages with black/white roll-pattern checker, 4 hazard-striped fins, 4 nozzles with glows.
- Nose fairing split into 2 halves; gold post-boost bus under the fairing. Nose at z = +48.5 px.
- Groups: `stage1`@0,0,-0.5, `stage2`@0,0,-0.1875, `bus`@0,0,1.5625, `fairing_l`@0.5375,0,1.5625, `fairing_r`@-0.5375,0,1.5625, `glow`.

**mirv_warhead** (25 px = 1.6 blocks, scale 1)
- Charred re-entry cone with bronze scorch toward the nose, base plate, 4 strakes, hot nose tip (`glow`).
- Groups: `warhead`, `glow`.

**jupiter_station** (196 × 95 × 135 px, cinematic prop, scale freely)
- Hub with a long plasma cannon along +Z; muzzle at z = +82.6 px.
- `glow` holds the 5 blue accelerator coils and the plasma muzzle (pulse them while charging) and the beacon.
- Octagonal habitat ring, solar wings, radiators, gold capacitors, comm dish.
- Groups: `station`, `glow`.

**How to rebuild:** `python tools/blender/build_v5.py [ids]`, then `powershell -File tools/validate/validate.ps1`, then `python tools/blender/check_uv_v5.py`.

## (4) New lang keys
```json
{}
```

## (5) Integration requests
1. **Architect, `weapon/client/BBProjectileRenderer`:**
   - (a) Add an overload `renderModel(model, pose, buffers, light, near, Set<String> hiddenBones)`. It hides `booster` after burnout and the fairings or doors when needed.
   - (b) Draw bones named `glow` and `rings` with an emissive render type (`RenderType.eyes(tex)` or `entityTranslucentEmissive`) at full-bright. Entity shading roughly halves down-facing faces, which would dim the mothership's belly lights.
   - (c) Optionally add a per-bone pose callback, `BiConsumer<String, PoseStack>`, to animate `doors`, `rings`, `wing_l`/`wing_r` and `fairing_*` about their pivots.
2. **blackhole-mothership:** render `skyforce:mothership` at ×7 and full-bright (it lives in the sky). Place the beam start at the model point (0, -31, 0) px times the scale. Spin `rings` about Y while charging.
3. **cannon-meteor:**
   - `meteor_rock`: scale ×5-8, oriented with +Z along velocity (`BBProjectileRenderer` direction), full-bright while it burns.
   - `jupiter_station` (cinematic): muzzle at +82.6 px; pulse the `glow` coils during the charge.
4. **missiles:**
   - `cruise_missile`: nose camera at (0, -2.9, 23.5) px; render it with world light; hide `booster` once it burns out (needs 1a).
   - `mirv_missile`: optionally swing `fairing_l`/`fairing_r` open (about Z on their pivots) before releasing the warheads.
   - `mirv_warhead`: scale 1.
5. **Architect / tools owner, `tools/validate/check_uv.py`:**
   - This is a blocker for `tools/build_assets.ps1`. `check_uv.py` assumes no turned elements, so it flags the V5 turned meshes as mismatches.
   - Port the rotation step from `tools/blender/check_uv_v5.py`: apply rotationZYX to mesh corners and match with a tolerance.
   - Separately, `check_uv.py` crashes when `tools/build` lacks V1-V4 layouts (e.g. in a fresh worktree). This is not new.
6. **`tools/textures/paint.py`:** add `"space_v5"` to `SPEC_MODULES` so the full `build_assets.ps1` also repaints the V5 models. Importing it registers the V5 painters by itself.
7. **`tools/validate/contract.txt`**, add:
   ```
   mothership: root:hull root:glow root:doors root:rings@0,-1.375,0 door_px@1.375,-0.9375,0 door_nx@-1.375,-0.9375,0 door_pz@0,-0.9375,1.375 door_nz@0,-0.9375,-1.375
   meteor_rock: root:rock
   cruise_missile: root:missile root:wings root:booster@0,0,-1.625 root:glow wing_l@0.15625,0.03125,0.125 wing_r@-0.15625,0.03125,0.125
   mirv_missile: root:stage1 root:stage2 root:bus root:fairing_l root:fairing_r root:glow
   mirv_warhead: root:warhead root:glow
   jupiter_station: root:station root:glow
   ```

## (6) In-game checks (expected results)
1. **Model loading:** start the client and search `latest.log` for `mothership`, `meteor_rock`, `cruise_missile`, `mirv_missile`, `mirv_warhead`, `jupiter_station`. Expected: no BBModel parse or "missing texture" error.
2. **Mothership:** use the mothership remote (once its module has a renderer). Expected:
   - An octagonal saucer about 75 blocks wide, about 5× the jets' length, with a pointed prow.
   - From below: a glowing green core, 4 open petals with green traces, green octagonal rings, a green outline on the rim, and violet engine lights at the back.
   - No flicker on flat surfaces (no z-fighting) and no gaps in the octagon.
3. **Meteor:** use the meteor remote. Expected:
   - A dark grey craggy rock about 15-19 blocks across (at ×5), as one coherent mass.
   - Orange magma veins and a darker cap on the face pointing down its path.
4. **Cruise missile:** use the cruise missile remote. Expected:
   - A 4.5-block grey/white missile with a yellow band and deployed wings.
   - A dark booster at the back during the launch. It disappears after burnout only once 5.1(a) is done; otherwise it stays attached.
5. **MIRV:** use the MIRV remote. Expected:
   - A 6.6-block white ICBM with a black checker band standing up at launch, 4 nozzle glows at the bottom.
   - Warheads are black cones about 1.6 blocks long with an orange-white glowing tip, nose first.
6. **Jupiter cannon:** use the cannon remote with the space cinematic on. Expected: a white station with a long gunmetal cannon, 5 blue coils, a glowing blue muzzle, an octagonal ring and 2 blue solar wings.
7. **Previews:** `docs/previews/contact_sheet_v5.png` shows all six models (Blender renders, not in-game).
