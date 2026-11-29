Branch `worktree-wf_7b056245-752-2`, worktree `C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_7b056245-752-2`, commit `c2ce51e`. `compileJava processResources` passes. Not tested in game.

What changed (all in `aliens/**`):
- **`AlienInvasionRemoteItem`**: sneak + wheel sets the power. Sneak + right click switches the attack mode between PRECISE (deep) and WIDE (spread); it is stored in the item NBT tag `AlienMode`. Launching opens a `WormholeEntity` on the far side of the target, 7 blocks above the ground, and the squad comes out one by one. Squad sizes: PRECISE is 1 tripod and power-1 drones; WIDE is 1 tripod (2 at power 4-5) and 3+2×power drones. Area radius is 16+4×power, also used as the danger radius. Fight time is 40+5×power seconds.
- **`AlienEntity`** (new shared base, extends Monster): a small scripted brain with no vanilla goals: come out, fight, then leave. When leaving, the first alien opens an exit wormhole at the entry gate, the squad walks or flies in and is removed. Target scans run every 20 ticks with leash, PvP and owner checks. A wormhole lasts only 30 s, so the exit uses a second one and `WormholeEntity` is untouched.
- **`AlienTripodEntity`**: walks on the ground and keeps about 22 blocks from its target. Heat ray: 30 ticks of charge, then 24 ticks of fire with a `SpaceBlast.start` pulse every 6 ticks where the ray hits the first block or the target. PRECISE drills small deep craters; WIDE sweeps sideways and leaves wide shallow ones. Death gives a cosmetic fireball (no owner).
- **`AlienDroneEntity`**: flies in formation and fires bolts every 35-65 ticks. Bolt damage goes through `SpaceBlast.veto`, `targets`, `mayAffect` and `hurt`, and leaves no crater. In PRECISE all drones hit the tripod's target; in WIDE each picks its own and the bolts set fire.
- **Safety**: no online owner means every shot is cosmetic. Aliens never hurt each other, NBT editing is op-only, and no looping sound is used (one-shot sounds only).
- **Client**:
  - Renderers replace the placeholders.
  - The tripod uses `skyforce:alien_tripod`, fitted to 14 blocks tall, with optional bones `leg0..2` (hip), `shin0..2` (knee) and `head` (turns toward the aim). The leg animation runs from the distance walked; without the model it draws boxes.
  - The drone uses `skyforce:alien_drone`, fitted to 2.4 blocks wide; without it a spinning box saucer.
  - The ray and bolts are drawn as additive beams and glows.
  - The user gets a 3-shot cinematic when `CINEMATIC_SPACE` is on and he is outside the danger zone.

New lang keys:
```json
{"message.skyforce.alien.mode":["Mode d'attaque : %s","Attack mode: %s"],"message.skyforce.alien.mode.precise":["PRÉCIS (profond)","PRECISE (deep)"],"message.skyforce.alien.mode.wide":["LARGE (dispersé)","WIDE (spread)"],"tooltip.skyforce.alien.mode_hint":["Accroupi + molette : puissance, accroupi + clic droit : mode d'attaque","Sneak + wheel: power, sneak + right click: attack mode"],"hud.skyforce.cinema.alien.arrival":["INVASION EXTRATERRESTRE - PUISSANCE %s/5 - %s","ALIEN INVASION - POWER %s/5 - %s"],"hud.skyforce.cinema.alien.walker":["TRIPODE","TRIPOD WALKER"],"hud.skyforce.cinema.alien.ray":["RAYON ARDENT","HEAT RAY"]}
```

Risks:
- The models module must use the bone names above. They assume +Z forward and legs pointing down from the hip; other names simply don't animate.
- I don't know the `WormholeEntity` facing convention; I set `setYRot` toward the target.
- Aliens still arriving are lost on a server restart, and in Peaceful difficulty the aliens vanish (vanilla Monster rule).
- Each heat-ray pulse is a full `SpaceBlast`, with its own far flash and sound, about 8 per tripod volley. Tuning was not checked in game.
- Sneak + right click on this remote now switches the attack mode instead of cycling the power.

