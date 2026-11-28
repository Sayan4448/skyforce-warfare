## (1) Branch / checkout / commit
- Branch: `worktree-wf_02d9b2bc-9d4-8`
- Checkout: `C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_02d9b2bc-9d4-8`
- Commit: `18ea161` "textures V5: …", on top of the architect skeleton `74fab57`.
- Build: `.\gradlew.bat compileJava processResources --no-daemon` gives BUILD SUCCESSFUL (exit 0).
- I did not launch the game or any server.

## (2) Files (all new, all inside my role)
- `tools/textures_v5.py` is the generator. Run it with `python tools/textures_v5.py`. Add `--previews DIR` to also write x8/x4 working previews.
  - It reuses `tools/textures/icons.py`: `grid`, `RAMPS`, `MATS`, `FLAT`, and the same shading and outline rules. It imports these at runtime and does not modify that file.
- `src/main/resources/assets/skyforce/textures/item/`: `jupiter_cannon_remote.png`, `meteor_remote.png`, `black_hole_remote.png`, `mothership_remote.png`, `cruise_missile_remote.png`, `mirv_remote.png` (16x16).
- `src/main/resources/assets/skyforce/textures/effect/space/`: `plasma`, `plasma_trail`, `accretion_disk`, `lensing_ring`, `portal_vortex`, `alien_glow`, `alien_beam`, `meteor_fire`, `rock_dust`, `warhead_trail`, `jupiter_ring`, `energy_core` (.png, RGBA, every size a power of 2).
- `docs/previews/textures_v5.png` is the preview sheet:
  - icons at x8 and at x2 on hotbar-like slots;
  - every effect composited the way it will render (additive on black, blended ones on a sky, the ring over space);
  - tiling textures shown repeated twice so the seam is visible.

## (3) Design
**Icons.** Same pixel style as V1-V4: 6-shade ramps, light from the top-left, dark 1 px outline. Each one has its own silhouette and colour so they are easy to tell apart in the hotbar:
- **jupiter_cannon_remote**: navy case, gold trim, plasma emitter on top. Screen: ringed orange Jupiter firing a blue plasma ball (cyan trail).
- **meteor_remote**: gunmetal case, whip antenna, orange hazard dots. Screen: grey rock fragment with an orange/yellow fire trail.
- **black_hole_remote**: round dark case, porthole. Black core, orange accretion disc, violet halo, violet-tipped antenna.
- **mothership_remote**: organic alien-green case with two green-tipped prongs. Screen: grey saucer with green lights firing a widening green beam.
- **cruise_missile_remote**: two-grip flight controller with a red-knob stick. Green nose-camera screen with a tilted horizon, white corner brackets and a red target pip.
- **mirv_remote**: gunmetal launch console with a raised red safety cover and a yellow/black hazard band. Screen: the bus splitting into a fan of 4 warheads with impact flashes.

**Effect conventions** (also in the docstring at the top of `tools/textures_v5.py`):
- Colours are baked in. Draw with a white vertex colour and use vertex colour/alpha only to tint or fade.
- RGB is the un-premultiplied hue everywhere, including where alpha = 0, so linear filtering gives no dark fringes. Alpha is the intensity or opacity.
- "Additive" means `BombRenderTypes.glow`; "blend" means `BombRenderTypes.smoke`.
- Sprites have alpha 0 on their whole 1 px border. Strips have alpha 0 on their side columns. Seams were checked numerically: the seam difference is below the normal difference between neighbouring rows/columns.
- r is measured from the centre in units of the half size (r = 1 touches the middle of each edge).

| Texture | Size | Layout | Blend |
|---|---|---|---|
| plasma | 128² | Sphere sprite: white-hot core, blue-white convection filaments, bright limb at r = 0.55, blue corona fading to 0 at r = 1 | additive |
| plasma_trail | 32x128 | U across, V along the trail; tiles in V (scroll it, fade the tail with vertex alpha) | additive |
| accretion_disk | 128² | Top-down disc, lay flat and spin. Hole for r < 0.2, white-hot inner edge 0.22-0.3, then yellow, orange, red, 0 at r = 0.98; spiral streaks; seamless all the way round | additive |
| lensing_ring | 128² | Camera-facing billboard. Transparent for r < 0.36, thin photon ring at 0.38 plus a ghost ring at 0.415, blue-white halo with smeared star arcs to r = 1, left side about 25 % brighter (Doppler) | additive |
| portal_vortex | 128² | Top-down, spin it. Near-black opaque centre, 3 violet spiral arms, violet rim at r = 0.80, green rim and sparks at 0.87, 0 at 0.98 | blend (additive shows only the rim) |
| alien_glow | 128² | Mint-white core, green glow, 6 soft rays, faint hexagonal ring at r = 0.55 | additive |
| alien_beam | 32x128 | U across (white-green core, green, emerald halo), V along; pulse every 32 px plus helical streaks; tiles in V | additive |
| meteor_fire | 64x128 | U across, V along the plume; turbulent white-yellow, orange, red; tiles in V | additive |
| rock_dust | 128² | Brown-grey dust puff lit from the top-left, lumpy edge (rotate each billboard randomly) | blend |
| warhead_trail | 32x128 | Thin re-entry streak: white core, orange, red edge; tiles in V | additive |
| jupiter_ring | 128x64 | U = around the ring (tiles in U); V = inner edge (v = 0) to outer edge (v = 1). Dusty inner band, bright cream/ochre main ring, dark gap, pale outer ring, thin ringlet; alpha 0 on both edges | either (alpha = opacity) |
| energy_core | 128² | White core, cyan glow, violet edge, 7 crackling lightning arcs, soft 4-point flare, 0 at r = 1 | additive |

**Controls:** none (textures only).

## (4) New lang keys
```json
{}
```

## (5) Integration requests
- **data**: item models `models/item/<id>.json` = `{"parent":"item/generated","textures":{"layer0":"skyforce:item/<id>"}}` for the 6 remotes (the textures exist now).
- **orbital-anim** (`SpaceScene` / `OrbitalCinematic`):
  - `skyforce:textures/effect/space/jupiter_ring.png`: U around, V inner to outer. Map it onto an annulus around Jupiter, about 1.4-2.3 × Jupiter's radius, tilted about 15°.
  - `skyforce:textures/effect/space/energy_core.png`: the core billboard. Start it small or faint while it is "forming from sparks".
  - Use `plasma_trail` or `warhead_trail`, tinted, for the speed trails along the ring.
  - These files are outside `textures/effect/cinema/**`. Reference them in place; do not copy them.
- **cannon-meteor**:
  - `plasma.png`: the ball billboard.
  - `plasma_trail.png`: camera-facing strip along the velocity, fade the tail with vertex alpha.
  - `meteor_fire.png`: the entry plume strip. A `plasma.png` billboard tinted orange makes a good bow-shock glow.
  - `rock_dust.png`: with `BombRenderTypes.smoke`, for the dust cloud.
- **blackhole-mothership**:
  - Draw the black hole in this order:
    1. the black core: a `bombs/disc` with `smoke` render type and black vertex colour, or any opaque black disc;
    2. `accretion_disk.png` (additive, flat, spinning);
    3. `lensing_ring.png` (additive billboard).
    - Scale it so the core edge meets r ≈ 0.2 of the disc and r ≈ 0.36 of the ring.
  - Portal: `portal_vortex.png` with `smoke` (dark), spinning.
  - Core and charge: `alien_glow.png`. Green beam: `alien_beam.png` (U across, scroll V).
- **missiles**: `warhead_trail.png` for MIRV warheads and the cruise booster; `rock_dust.png` (smoke) for the ICBM launch smoke column.
- **Everyone**: never assume tiling in U for strips, or in V for `jupiter_ring`.
- **architect**: no change needed. Optionally add a pointer to the conventions table above in `docs/V5-CONTRACT.md` §1 "textures" (that file is yours, so I did not edit it).

## (6) In-game checks (expected results)
1. Creative tab SkyForce: the 6 V5 remotes show their icons, with no purple/black missing texture. In order:
   1. navy/gold remote with a ringed orange planet and blue shot;
   2. grey remote with a rock and fire;
   3. round violet porthole with black centre and orange ring;
   4. green alien device with saucer and beam;
   5. grey two-grip controller with green screen;
   6. grey console with red cover, yellow/black stripes and a fan of orange warheads.
   - This needs the data role's item models.
2. Hold each remote in the hand (first and third person) and check the hotbar: crisp 16x16 pixels, no blur, outline visible against grass and sky.
3. F3+T reload: no "Missing texture" or "Unable to load" warnings in the log for `skyforce:textures/effect/space/*` or `skyforce:textures/item/*_remote`.
4. Once the modules render them:
   - plasma ball: blue-white glowing sphere with a halo, no square edges;
   - trails and beams scroll with no visible seam every 128 px;
   - black hole: black disc inside a bright spinning orange disc with a thin white photon ring, no dark square around it;
   - portal: dark violet spiral with a green rim, no square;
   - Jupiter ring in the orbital cinematic: cream/ochre bands with a dark gap, no seam where U wraps;
   - energy core: a white-cyan crackling star.
   - A visible quad edge or a dark halo means the wrong render type is being used: additive vs blend per the table above.
