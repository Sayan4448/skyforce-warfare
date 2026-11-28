All 6 findings were real, and all 6 are fixed. I checked each one against the bytecode of IA 1.5.0 and of Forge 47.3.0 / MC 1.20.1 with javap. `compileJava` passes (BUILD SUCCESSFUL). Nothing was run in game.

## Branch and commit
- Branch: `worktree-wf_f2747da0-270-2`
- Commit: `01a0be9`, on top of `ac05291`
- Worktree: `C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_f2747da0-270-2`

Files touched, all in `src/main/java/com/craftostudio/skyforce/ground/`:
- New: `FarEffects.java`. It has three helpers: forced particles for players within a distance band, a sound packet for players within a distance band, and a fixed-range copy of a sound event.
- Changed: `BuiltInGun.java`, `FlakGun.java`, `HydreEntity.java`, `ShellEntity.java`, `ArtilleryShellEntity.java`, `TaureauEntity.java`.

## Findings
1. **FIXED. Twin autocannon locks up when one barrel runs dry.**
   - Confirmed: `spentAmmo` loads 1 item into the barrel's own private `ammo`, then returns false with "out of ammo" when `ammo <= 0`.
   - Fix: both barrels now share one ammo pool. `FlakGun` takes a `feeder`: the right barrel's `takeAmmo()` calls the left barrel's `takeAmmo()`.
   - The left barrel holds the pool and plays the burst sound. This replaces the old `playsSound` flag.
   - Result: 1 gunpowder = 25 rounds in total, alternating between barrels. That is the same economy as before. The HUD count and "out of ammo" now agree.
2. **FIXED. `fastForward` forces synchronous chunk loads.**
   - Confirmed: `Level.getBlockState` calls `getChunk(x,z)` (FULL, load=true), and `Explosion.explode` reads blocks out to about 1.73 × power.
   - Fix: `fastForward` now explodes only if `level.hasChunksAt(x-r, z-r, x+r, z+r)` with `r = ceil(2*power)+2`. Otherwise the shell is dropped.
   - Also, `predict` now checks every chunk a step crosses (the segment's bounding box), not just the end point. A diagonal step past an unloaded corner chunk can no longer make `clip` load it.
3. **FIXED. The Taureau gunner never sees or hears the impact at range.**
   - Confirmed: the explode packet goes out within 64 blocks (`4096`), `sendParticles` within 32 blocks (the 512 range only applies when forced), and clients drop unforced particles past 32 blocks.
   - New `ShellEntity.detonate(x,y,z)` hook, called from `onHit`. `ArtilleryShellEntity` overrides it, so it applies to both `onHit` and `fastForward`.
   - Players from 32 to 256 blocks get a forced `EXPLOSION_EMITTER` and `LARGE_SMOKE` copy.
   - Everyone within 256 blocks gets 4 forced `CAMPFIRE_SIGNAL_SMOKE` columns that last about 15 s.
   - Players from 16 × volume to 256 blocks get a fixed-range (256) copy of `big_explosion` at the same volume as SkyExplosions. That band is exactly where SkyExplosions' own sound stops, so no one hears it twice. `big_explosion` has `attenuation_distance` 96, so the sound fades out over 480 blocks.
4. **FIXED. Flak puffs only sent within 32 blocks.**
   - `burst()` now sends forced particles to players within 160 blocks.
   - The crack is raised from volume 3 to 6, so it is sent and heard within 96 blocks.
5. **FIXED. A steep shot vanishes at the apex while the HUD shows an impact.**
   - Confirmed: `BulletEntity.tick` discards when `lengthSqr < 0.1`.
   - `TaureauEntity.launchDirection()` caps the world pitch at 80°. It is used for both firing and `predictImpact`, so they still match.
   - `predict` now models the discard. `Impact` gained a 4th field, `dropped`.
   - `predictImpact()` is now `@Nullable` and returns null when the shell is dropped. The HUD already shows "Range: —" with no diamond for null. This covers a near-vertical shot fired while reversing.
6. **FIXED. FireResponse sent to every player in the dimension on every shot.**
   - `BuiltInGun.tryFire` no longer calls `BulletWeapon.fire`. A private `spawn()` copies its maths: barrel offset × mount × vehicle transform, plus direction × barrel length, plus vehicle speed, `getBulletCount()` times.
   - FireResponse now goes only to players within `muzzleResponseRange()`, default 48 blocks. The client spawns those particles unforced, so they were dropped past 32 blocks anyway.
   - `FlakGun` overrides the range to 0, because the Hydre's entity events already draw its muzzle effects.
   - `getSound()` is played only when it is not `SoundEvents.EMPTY`, which removes an empty sound packet on every shot.
   - Rhino: TankCannon and CoaxGun keep FireResponse within 48 blocks and the coax machine-gun sound every 6 shots. Nothing changes within 32 blocks.

## New lang keys
None. The JSON is `{}`.

The builder's suggested description strings need one edit: the ammo is "1 gunpowder = 25 rounds" shared by both barrels, not "25 rounds per barrel".

## Remaining risks
- Rounds already loaded into the barrel (up to 24) are still not saved to NBT. This is how IA's `BulletWeapon` works, and the field is private with no setter.
- When a launch is above 80° in the world, the shell leaves up to 5° lower than the visible barrel. This only happens with a hull pitched up 25° and the barrel at 60°.
- A long shot whose impact sits within about 2 × power + 2 blocks of a chunk that isn't loaded is dropped silently, with no explosion.
- The far signal-smoke columns are also drawn for nearby players.
- `hasChunksAt` is marked `@Deprecated` in 1.20.1. It compiles and works.

## In-game checks
1. **Hydre with 1 gunpowder:** hold left click. You should get 25 rounds alternating between barrels, then "out of ammo", with the HUD at 0. There should be no lock-up while rounds remain. Also try 3 gunpowder.
2. **Hydre bursts 30–90 blocks out:** the gunner should see the puffs and hear the crack.
3. **Muzzle effects:** the Hydre's flash and smoke still come from its entity events. The Rhino's coax gun still has its flame and smoke up close and its sound every 6 shots.
4. **Taureau at 45°, about 200 m:** the gunner should see the flash, smoke and a lasting smoke column, and hear the explosion. Check with block breaking off as well.
5. **Taureau steep shots:** pitch the hull up on a slope and set elevation to 60°. The shell should land where the HUD and diamond predict. Reversing while firing near-vertical should show "Range: —".
6. **Dedicated server, simulation distance 10, maximum range:** the shell should explode at the predicted point, or be dropped with no lag spike or chunk-generation hitch. The other checks in the builder's list are unchanged.

