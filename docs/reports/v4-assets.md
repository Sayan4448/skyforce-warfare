## Assets V4 report

I built 12 special-bomb projectile models and 13 item icons (the 12 bombs plus `airstrike_remote`). They are committed in 2 commits on top of `3bbec21`:
- `18279a1` "assets V4: 12 special bomb projectiles …"
- `315364f` "assets V4: drop unused decals"

**Checks run:**
- **IA 1.5.0's real parser, `tools\validate\validate.ps1`:** "ALL MODELS OK" for all 38 models, and "UV CHECK OK", meaning the parsed UVs match the painted layout.
- **Scratchpad harness `bbtest` (LoadTest):** the 12 new models parse. Group counts: `bomb` for all 12, plus `glow` for EMP, singularity and Tesla.
- **`compileJava`:** BUILD SUCCESSFUL. I changed no Java.

I looked at every render and icon and iterated on the nuke, singularity, titan, bunker buster, cryo, EMP, shrapnel and smoke. Nothing was run in game.

### (1) Branch and worktree
- Branch: `worktree-wf_e056d31f-20b-5`
- Worktree: `C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_e056d31f-20b-5`

### (2) Files
**New:**
- `tools/blender/specs/bombs_v4.py`: the 12 specs, plus helpers:
  - `round_body`: stepped round section; exposed end caps are offset, so no two caps are ever coplanar.
  - `fins`: a cruciform tail with no coplanar overlap.
  - `axis_spikes` and `diag_spike`: spikes along the axes and on diagonals (hexa mesh).
- `tools/blender/preview_bombs.py`: lineup of the classic bomb plus the 12, at real size.
- Under `src/main/resources/assets/skyforce/`:
  - `objects/<id>_projectile.bbmodel` × 12
  - `textures/entity/<id>_projectile.png` × 12
  - `textures/item/{nuke_bomb, napalm_bomb, thermobaric_bomb, bunker_buster, titan_bomb, emp_bomb, singularity_bomb, cryo_bomb, tesla_bomb, seismic_bomb, smoke_bomb, shrapnel_bomb, airstrike_remote}.png`
- `tools/blender/blend/<id>_projectile.blend` × 12
- In `docs/previews/`:
  - `<id>_projectile_{front34,rear34}.png` × 12
  - `bombs_v4_lineup_{top,front34}.png`

**Modified:**
- `tools/textures/materials.py`:
  - New ramps `ice`, `electric`, `plasma`, `void`, `ceramic`.
  - New painters:
    - `casing`: bands, yellow/black hazard stripes, riveted seams, vent holes, fragmentation grid, frost.
    - `coil`, `void`, `accretion`, `grid_fin`.
    - `ice_plain`, `icicle`, `orange`, `ceramic`, `plasma`, `spike`.
- `tools/textures/decals.py`: fixed-size `TREFOIL` (13 px), `FLAME`, `SNOWFLAKE`.
- `tools/blender/sfspec.py`: the new span parameters `hazard`, `holes` and `seams` follow the model scale.
- `tools/blender/scales.py`: the 12 ids at ×1.25.
- `tools/textures/paint.py`: `bombs_v4` spec module.
- `tools/textures/icons.py`: 13 icons and new letters.
- `tools/textures/contact_sheet.py`: V4 section, lineup and icons.
- `tools/validate/contract.txt`: 12 lines.
- `tools/build_assets.ps1`: lineup step.
- `docs/previews/contact_sheet.png` (1600×8910) and `docs/previews/icons_x8.png` regenerated.

The textures and icons of existing models are byte-identical.

### (3) Design and controls
All 12 models share these rules:
- Model id `skyforce:<item id>_projectile`.
- Nose +Z, bomb axis on y = 0, centred on the origin, exported ×1.25 like every projectile.
- Root group `bomb` holds the casing.
- Emissive parts are in root group `glow`: EMP coils and lens, singularity core, accretion disc and fin tips, Tesla spark tips.
- Rendering is cutout; no texture uses transparency.

Sizes are in blocks.

| Model | Length | Width | Look |
|---|---|---|---|
| bomb_projectile (reference) | 1.95 | 0.62 | — |
| nuke_bomb | 2.70 | 1.02 | Fat egg shape. Yellow casing, black nose cap and joint band, hazard stripes on the tail cone. Radiation trefoils on both sides and on top. Box tail shroud with yellow/black stripes around black cruciform fins. |
| napalm_bomb | 2.21 | 0.62 | Aluminium canister with rounded ends and red bands. Flame pictograms, brass filler caps, lugs, red igniters at both ends, stub fins. |
| thermobaric_bomb | 2.42 | 0.72 | Dark olive. Orange rings, white band with a row of vent ports. Long standoff probe with a brass tip. |
| bunker_buster | 3.28 | 0.72 | Long and slim. Dark gunmetal case, long bright steel pointed nose, yellow band. Olive tail kit, big fins, canards. |
| titan_bomb | 4.45 | 1.95 (grid fins) | Huge. Khaki casing, olive nose, yellow and black rings, strakes, lugs. Four steel lattice grid fins. |
| emp_bomb | 1.83 | 0.66 | Navy casing with 3 glowing blue coil rings and a cyan emitter lens on the nose. |
| singularity_bomb | 1.84 | 0.78 | Black caps with violet rims, joined by a 4-strut cage. Inside, a dark core outlined in glowing violet, with a thin violet accretion disc. Black fins with violet tips. |
| cryo_bomb | 1.82 | 0.69 | Light-blue frosted casing with navy rings. Navy snowflakes, steel valve with a teal knob, 3 icicles underneath. |
| tesla_bomb | 2.05 | 0.62 | Gunmetal tail section, big copper coil, 3 ceramic insulator discs. Steel electrode ball with 5 glowing cyan spark tips. |
| seismic_bomb | 3.34 | 0.91 | Long and heavy. Dark steel, blunt nose, long tail cone, red rings, raised steel ring, 4 long fins. |
| smoke_bomb | 1.64 | 0.59 | Grey canister with rows of emission holes, two pale bands, dark nozzle on the nose. |
| shrapnel_bomb | 1.91 | 0.94 | Olive scored fragmentation casing with a yellow band. Steel spikes in two axial rows, one diagonal row, and one on the nose. |

**Icons:** 16×16 in the existing style, tail at bottom-left and nose at top-right like `bomb`.
- The nuke icon is fat yellow with a trefoil and a striped box tail.
- The titan icon is the largest, with lattice fins.
- `airstrike_remote` is an olive radio: whip antenna with a red tip, green screen showing a white jet silhouette, keys, a red call button and a speaker grille.

**Controls:** none (no input code).

### (4) New lang keys
`{}`

### (5) Integration requests
1. **bombs module, HeavyBombEntity renderer:**
   - Reuse `BBProjectileRenderer` with `e -> skyforce:<type.id()>_projectile` and fallback `bomb_projectile`, direction from velocity.
   - The client must know the BombType, so sync it in entity data.
   - Optional: draw the root bone named `glow` with `LightTexture.FULL_BRIGHT`. Today `BBProjectileRenderer` applies one light to the whole model; a name check in `renderObject` is enough. Without it, the glow parts just render with world light.
2. **data module:** add item models `{"parent":"item/generated","textures":{"layer0":"skyforce:item/<id>"}}` for the 12 bomb ids and `airstrike_remote`. None exist yet, so these items show as missing textures until then.
3. **cinema / strike modules:** the titan is 4.45 blocks long, the seismic bomb 3.34 and the bunker buster 3.28. Frame the drop close-up shot for about 4.5 blocks. Visual size does not change the 0.6 hitbox.

### (6) In-game checks
1. **Inventory:** the 12 bombs and `airstrike_remote` show their icons, not the purple/black placeholder (after the data item models). Icon features:
   - nuke: fat yellow with black trefoil blades.
   - emp: blue rings.
   - singularity: black with violet.
   - cryo: light blue.
   - tesla: copper with a steel ball and cyan sparks.
   - shrapnel: steel spikes.
   - remote: radio with antenna and a white jet on a green screen.
2. **Drop each type** (bomb rack or airstrike): the falling bomb uses its own model, nose first along the velocity. A type with a missing model shows `bomb_projectile`.
3. **Sizes next to a player:**
   - nuke about 2.7 long and 1 block thick.
   - titan about 4.45 long with grid fins about 2 blocks across.
   - bunker buster long and thin (about 0.45 block body), with a bright steel point.
4. **Close inspection:** orbit a bomb at 1–2 blocks (F5 or spectator). Expected: no flickering at the nose, tail or coil ring ends (no coplanar caps); no see-through holes; fins and the nuke shroud are closed boxes.
5. **Night or dark area:**
   - With the full-bright `glow` option: EMP coils, singularity core and disc, and Tesla sparks stay bright.
   - Without it: they keep their bright colours under world light.
6. **Rebuild check:** `tools\build_assets.ps1 nuke_bomb_projectile` rebuilds one model and ends with "ALL MODELS OK" and "UV CHECK OK".

Preview to look at first: `C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_e056d31f-20b-5\docs\previews\contact_sheet.png` (the V4 section is at the bottom).
