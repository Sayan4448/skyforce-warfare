# V1 in-game test findings (pre-fix main, dev server + scripted client)

Shots: docs/shots_ground_a.png, shots_ground_b.png, shots_jet_a.png, shots_jet_b.png.

## Works
- All three vehicles render with their Blender models and textures (faucon, rhino, mule).
- Rhino drives (0.37 b/t), turret/cannon fire (flash + smoke), machine gun; Mule drives (0.86 b/t) and turns.
- Faucon: take-off after ~60 blocks roll at full throttle (lift-off ~1.2 b/t), climb, level ~2.4 b/t, afterburner flame
  visible, V toggles the control mode (actionbar + HUD), jet HUD bottom-left and weapon HUD bottom-right.
- Missile hit makes a crater; jet survives a flat crash into the ground at 2.4 b/t.

## Bugs / to fix
1. JET GEAR NEVER RETRACTS: HUD shows "GEAR DOWN" at 37 blocks above ground and 2.4 b/t (shots j_04, j_05, j_07; wheels
   visible under the wings). Likely the ground raycast (max 8 blocks) treats "no hit" as on-ground.
2. Jet HUD altitude shows raw Y (negative in flat worlds: "ALTITUDE -38 m"). Show height above ground (or above
   sea level 63) instead.
3. HUD lang keys were raw before the lang merge (fixed by the lang branch; re-check).
4. Afterburner flame looks like a long solid pole (~3+ blocks) from behind — shorten / taper / flicker less.
5. Gun tracers not visible in 3rd person behind the jet (check with the JET_BULLET change).
6. Test harness: commands typed by the client are capped at 256 chars -> use datapack functions (done: tools/test/datapack).
