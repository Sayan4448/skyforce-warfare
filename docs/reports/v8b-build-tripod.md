Branch: worktree-wf_20e854ec-367-3
Worktree: C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_20e854ec-367-3
Commit: bc80dc0. Build `compileJava processResources` passes. Game not launched.

Changes:
- AlienTripodEntity: removed stride/speed gait. Rest pose HIP/KNEE/FOOT[3] comes from the bbmodel geometry. Each client tick casts 3 rays down (ClipContext COLLIDER, up to 8 blocks below the body; clip only, no chunk loading) to find foot targets, led by velocity. Feet stay planted. Only one leg steps at a time: the worst one, when it is more than 1.8 blocks off (0.5 to settle when idle). A step lasts 9 ticks on a smoothstep path with a sin arc lifting 1.4 blocks. The feet snap into place on the first tick and on teleport. On death, no new steps start.
- AlienTripodRenderer: 2-bone IK per leg (knee pole on its rest side). Bone names: the model really uses `leg{i}_upper` / `leg{i}_lower`, so the old `leg/shin` hook never matched it. Both naming schemes now work. The body crouches when a foot is on lower ground (max 3 blocks) and bobs 0.3 with the lifted leg. While charging, the hood rises, tilts up 12° and the glow bones pulse. Ember billboards spiral into the emitter. The fallback boxes now use the same IK joints: rods, knees, foot pads on the ground, and a hood that lifts.
- AlienDroneRenderer: second bob frequency, ±4° pitch/roll wobble, seeded per entity.
- space/WormholeEntity.openness: smoothstep easing, range stays 0..1. This file is outside aliens/**, but the task asked for this polish.

New lang keys:
```json
{}
```

Risks:
- Not tested in game. The IK direction and the hood offset units are derived from the code, not seen on screen.
- The rest pose is hardcoded from alien_tripod.bbmodel (194 tall, centre z -4). If the model is edited, these constants must be updated.
- Server footstep sound is still on its 18-tick timer, not synced to the steps.
- openness() now has a smoothstep curve. Any server logic that calls it gets the new curve too.
