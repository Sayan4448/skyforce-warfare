I fixed all 3 findings, did both integration tasks, and committed. `compileJava` passes (BUILD SUCCESSFUL). Nothing was run in game.

**Branch:** `worktree-wf_c2b12bed-79c-8`
**Commit:** `9170e26` ("ground fixes: 64-block cannon sound, engine loops capped and range-matched, clear loops on world leave, IA fire entry no-op")
**Worktree:** `C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_c2b12bed-79c-8`

**Files changed:**
- `src/main/java/com/craftostudio/skyforce/ground/TankCannon.java`
- `src/main/java/com/craftostudio/skyforce/ground/CoaxGun.java`
- `src/main/java/com/craftostudio/skyforce/ground/client/GroundClientEvents.java`
- `src/main/java/com/craftostudio/skyforce/ground/client/GroundEngineSound.java`

## Findings

**1. Tank cannon sound reaches only 16 blocks (TankCannon:80) — FIXED.**
- Confirmed with javap: `Entity.playSound` goes through `ServerLevel.playSeededSound`, which broadcasts at `SoundEvent.getRange(volume)`. For a variable-range event that is 16 when the volume is 1 or less.
- I did not use the reviewer's in-module fix (volume 4). On the client, the fade distance is `Math.max(volume, 1) * attenuation_distance` (javap of `SoundEngine.play`). Volume 4 would give a 256-block fade with a hard cut at 64 blocks.
- What I did instead:
  - `getSound()` now returns `SoundEvents.EMPTY`.
  - After `super.fire()`, `tryFire` calls `level.playSeededSound(null, x, y, z, CANNON_SOUND, getSoundSource(), 1.0f, 0.9–1.1, seed)`.
  - `CANNON_SOUND = Holder.direct(SoundEvent.createFixedRangeEvent(SkySounds.TANK_CANNON.getId(), 64f))`. Vanilla `/playsound` uses this same direct-holder path. The packet carries the id inline, so the client still uses the `tank_cannon` entry in `sounds.json`.
  - Result: sent to 64 blocks, fades over 64 blocks.
- Optional for the integrator: register `TANK_CANNON` with `createFixedRangeEvent(id, 64f)` in SkySounds. Then the override could go back to `getSound()`.

**2. Engine loops start in a cube but stop in a sphere; silent loops hold streaming channels (GroundClientEvents:74) — FIXED.**
- Confirmed: start used `inflate(32)`, a cube whose corners are about 55 blocks away, while stop was a 40-block sphere. Also, `tank_engine` and `car_engine` have no `attenuation_distance`, so they fade out at 16 blocks.
- Changes:
  - A loop now starts only when the vehicle is inside a sphere of its audible range. That range is read from `sounds.json` (`attenuation_distance`, or 16 when it has none), so the code follows that file if the value changes later.
  - A loop stops 4 blocks further out than it starts, so it does not restart at the edge.
  - At most 4 loops run, nearest first. The vehicle the player rides always gets one.
  - A loop also stops if its vehicle's level is no longer the current `mc.level`.
- Optional for the integrator: add `"attenuation_distance": 40` to `tank_engine` and `car_engine` in `sounds.json` if 16 blocks is too quiet. No code change is needed.

**3. ENGINES map keeps old-world vehicles after leaving a world (GroundClientEvents:50) — FIXED.**
- Confirmed: `removeIf` only ran while a level existed, so the static map kept the old vehicles and their ClientLevel.
- `onClientTick` now does `ENGINES.clear()` and `ridingTicks = 0`, then returns, when `mc.level` or `mc.player` is null.

## Integration tasks

- **GroundFireMessage (INTEGRATION-TODO item 4) — verified, safe.**
  - IA's handler runs it on the server thread (`enqueueWork`).
  - The sender must be a live ServerPlayer whose own vehicle is a `RhinoEntity`.
  - `RhinoEntity.serverFire` requires the sender to be `getGunner(0)` of that tank.
  - The message carries only a boolean, so there is no slot or index to check.
  - The aim comes from the server-side turret state, never from the client.
  - The cannon checks its 60-tick reload and shell ammo server-side.
  - The coax gun checks its rate (`INTERVAL - 1` ticks, one tick of slack for lag) and gunpowder server-side.
  - Creative pilots fire for free, through IA's `isPilotCreative`.
- **Forged IA FireMessages — ignored.**
  - The rhino and mule JSONs have `weaponMounts: []` and no weapon slots, so `getWeapons()` is empty.
  - `GroundVehicleEntity.fireWeapon` already ignores unknown slots and indexes.
  - New, to cover the second fix in INTEGRATION-TODO: `TankCannon.fire(Vector3f)` and `CoaxGun.fire(Vector3f)` now do nothing. Only IA's `fireWeapon` calls them. `tryFire` calls `super.fire` directly, so real shots are unchanged.
- **Click cancelling vs `weapon/client/WeaponInput` — no conflict, no edit needed.**
  - WeaponInput skips any `GroundVehicleEntity`, which resets its `active` flag to false, so its `onInteraction` returns early.
  - Its `drainKeys()` only drains its own NEXT_WEAPON and FLARES keys.
  - The ground code reads attack and use with `isDown()`, not `consumeClick()`.
  - Orbital's use-key handler only shows a message and never cancels.

## New translatable keys
```json
{}
```

## What to check in game
1. Fire the tank cannon with a second player at 20, 40 and 60 blocks. They should hear it, fading with distance. At 70 or more blocks they should not.
2. The gunner should hear the cannon only once per shot, not doubled, with a slightly different pitch each shot.
3. Stand about 10 blocks from a running tank, then walk away. The engine should fade out by about 16 blocks and the loop should stop by about 20. Walking back should restart it without stutter.
4. With 6 or more running vehicles nearby, only the 4 nearest should be audible, your own vehicle always included. Music and a jukebox should keep playing.
5. Leave a world while engines are running, then join another world. No engine sound should carry over, and the new world's vehicles should get their loops.
6. Change dimension while engines run nearby. The old loops should stop.
7. The cannon and coax gun should still fire normally with left click and right click.

