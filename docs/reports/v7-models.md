Branch `worktree-wf_7b056245-752-6`. Worktree `C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_7b056245-752-6`. Commit `001f4db`. The gradle build (compileJava processResources) passed, and IA's parser (tools/validate/validate.ps1) reports "ALL MODELS OK".

Changed:
- New `tools/blender/specs/v7.py` and `tools/blender/build_v7.py`. They use the existing sfspec/paint/Blender pipeline. Rebuild with `python tools/blender/build_v7.py`.
- New models in `assets/skyforce/objects/`, each with its `textures/entity/<id>.png`, plus previews in `docs/previews/` and `.blend` files. Units are px, scale 1, origin at ground centre, +Z is the front. Bones whose names contain "glow" should be drawn full-bright.
  - `alien_tripod.bbmodel`, about 194 px tall. Root groups: `body` (pivot 0,148,0), `glow`, `head` (0,156,0), `tentacle0..2`.
    - `head` holds `head_glow` (the visor) and `heat_ray` (0,166,30). `heat_ray` holds `heat_ray_glow`; the emitter is at (0,166,55).
    - Legs: `legN_upper` is a root group with its pivot on the hip. Its child `legN_lower` has its pivot on the knee.
    - Leg directions: N=0/1/2 at 180/60/300 deg, so dN=(sin a, cos a). Hip = 18·dN at y 148, knee = 50·dN at y 120, foot = 58·dN at y 4.
    - The rest pose is splayed, as modelled. These numbers are also in the spec docstring for IK.
  - `alien_drone.bbmodel`, 19x12 px. Groups: `body`, `ring` (0,5,0; spins about Y), `glow`.
  - `heavy_bomber.bbmodel`, wingspan 352 px and length about 210 px. Groups: `body`, `glow` (exhausts and nav lights), `bay_load` (8 bombs, hide them once dropped) and `bay_doors`.
    - `bay_doors` holds `bay_door_left` (hinge at x=+6, y=0, along Z) and `bay_door_right` (hinge at x=-6). Both open by rotating about Z.
    - The bay opening is x -6..6, z -30..26 at y 0.
- `tools/validate/contract.txt`: added the group names of the three models.

The mothership model was not changed. `MothershipModel.scaleFor` scales the model to a target width, so changing the .bbmodel would do nothing in game. The space-fix module should multiply `MothershipTimeline.width(power)` by 0.8 instead.

No new lang keys:
```json
{}
```

Risks:
- I could not check from the previews which rotation sign opens each bay door. The strike module should test it in game.
- Rotating `head` only moves the hood. The heat-ray projector moves with it, but the legs and tentacles do not.
- The aliens and strike renderers are not mine. They must load `skyforce:alien_tripod`, `skyforce:alien_drone` and `skyforce:heavy_bomber`, apply the glow-name convention, and choose a world scale; the bomber at scale 1 is 22 blocks wide.
- `check_uv.py` could not run in this fresh worktree: it needs the `tools/build` layouts of every model. Only my three layouts are built here, so the UVs of the new models were checked only by eye in the previews.
- I did not launch the game.

