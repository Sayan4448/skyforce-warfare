I fixed 7 of the 8 findings and rejected 1, and did all 3 integration tasks. `compileJava` passes and the work is committed. Nothing was run in game.

Branch: `worktree-wf_c2b12bed-79c-6`
Commit: `d702056`
Worktree: `C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_c2b12bed-79c-6`
Changed files:
- `src/main/java/com/craftostudio/skyforce/orbital/OrbitalRemoteItem.java`
- `src/main/java/com/craftostudio/skyforce/orbital/OrbitalStrikeEntity.java`
- `src/main/java/com/craftostudio/skyforce/orbital/OrbitalTimeline.java`
- `src/main/resources/assets/skyforce/sounds.json` (named in finding 8)

## Findings
1. **Strike beyond simulation distance: FIXED.** javap confirms that `ServerLevel.isPositionEntityTicking` is exactly the check the entity tick loop uses (`canPositionTick` and `inEntityTickingRange`).
   - The server range is now `min(256, (getSimulationDistance()-1)*16)`.
   - If the hit is not in entity-ticking range, the player gets `no_target` with the clamped range and is charged nothing.
   - The tooltip still shows 256 as the maximum, because the client cannot know the server's simulation distance.
2. **Raycast loads chunks: FIXED.** The ray now uses `BlockGetter.traverseBlocks` with the same per-block logic as vanilla `clip` (checked in the bytecode). It ends as a miss at the first position where `!level.hasChunkAt(pos)`, so it never generates or loads chunks outside the players' ticket range.
   - I added no miss cooldown: a miss can no longer load chunks and costs at most about 256 block checks.
   - One limit remains: `hasChunkAt` (the same check `isLoaded` uses) is also true for a chunk that is queued to load but not finished, and the server can wait for that chunk. This only happens right after a teleport.
3. **Client replays the strike: FIXED.** The client stores `lastSyncTick` on each `DATA_AGE` update and advances its age only while `tickCount - lastSyncTick <= 3`. A strike that stops ticking now freezes on screen instead of playing through and replaying.
4. **Beam hits only every 10 ticks: FIXED.** `invulnerableTime = 0` is set on living targets before each 5-tick pulse, so the beam now really deals 20 damage every 5 ticks.
5. **MAX_AGE cuts the crater short: FIXED.** The constant is replaced by `OrbitalTimeline.maxAge(radius, budget) = FADE_END + ceil(4/3*(PI+1)*r^3 / budget) + 200`.
   - I checked the estimate against the exact `SphereShellCursor` work count: radius 4: 353 vs 335; 22: 58,800 vs 58,585; 48: 610,703 vs 610,191; 64: 1,447,592 vs 1,447,415. It is always at or above the real work.
   - Radius 64 at the minimum budget of 100 now gets about 14.8k ticks instead of 2,570.
6. **Creative owner deletes IA vehicles: FIXED.** I confirmed the cause at `VehicleEntity.hurt` line 256 in the IA source. When the target is a `VehicleEntity` and the owner is in creative, the damage source has no causing entity.
7. **Missing lang keys: REJECTED.** All 8 `message.skyforce.orbital.*` and `tooltip.skyforce.orbital_remote.*` keys are already in `en_us.json` and `fr_fr.json` (commit 9c53cb9). The old `skyforce.orbital.cooldown/incoming/no_target` keys are unused, but the lang files are outside this module, so I left them.
8. **Sound falloff: FIXED.** I removed `attenuation_distance` from `orbital_charge`, `orbital_beam` and `orbital_dome` only, so each sound now fades out linearly up to the edge of the area the server sends it to (128, 160 and 256 blocks).

## Integration tasks
1. **Fail closed: done.** Only the owner's UUID is stored, resolved each tick with `server.getPlayerList().getPlayer(uuid)`.
   - With no online owner, block breaking stops for good (`breakDone = true`) and players are not damaged. Mobs and vehicles are still hit.
   - The old cached owner entity and the `level.getEntity` lookup are gone.
2. **Protections: done.** All signatures were checked with javap.
   - `ForgeEventFactory.onExplosionStart(level, new Explosion(level, this, x, y, z, radius, false, DESTROY))` fires once before the first block is broken. If it is cancelled, no block is broken. It fires at the beam crater (age 63), not at the dome start, because blocks start breaking then. The answer is not saved, so the event fires again after a reload.
   - For each block, `MinecraftForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level, pos.immutable(), state, fake))` runs after the cheaper checks (loaded, air or unbreakable, world border, `mayInteract(owner, pos)`). A cancelled block is skipped.
   - The FakePlayer comes from `FakePlayerFactory.get(level, owner.getGameProfile())`, fetched once per tick rather than per block. The per-tick budget is unchanged.
3. **PvP: done.**
   - Player targets need an online owner and `owner.canHarmPlayer(target)`. javap shows `ServerPlayer.canHarmPlayer` checks `isPvpAllowed()` first, so I did not add a separate server PvP check.
   - The owner can be hit by their own strike. That damage has no causing entity, because vanilla `ServerPlayer.hurt` would otherwise block it when PvP is off.
   - `isTarget` now skips creative and spectator players (`EntitySelector.NO_CREATIVE_OR_SPECTATOR`), so they are not set on fire either.

## New translatable keys
{}

## What to check in game
- Aim beyond the simulation distance (singleplayer: lower Simulation Distance to 5). You should get `no_target` with about 64 blocks, no cooldown and no durability loss.
- Aim at the horizon near unexplored terrain on a server. There should be no lag spike or chunk generation, and the strike should still work at short range.
- A zombie in the beam should take 20 damage every 5 ticks.
- Radius 64 with `orbitalMaxBlocksPerTick=100` should eventually leave a full crater.
- Use a creative owner on a survival plane: the plane should be destroyed with its normal drops, not vanish.
- Orbital sounds should fade out smoothly instead of cutting off.
- With PvP off, other players should take no damage and not burn, and the owner should still be hit.
- In a protected area (spawn protection, or a claim mod if you have one), no blocks should break there.
- If the owner disconnects during the strike, the crater should stop.
- Watch a strike from beyond the simulation distance: the visuals should freeze, not replay.

Not checked: claim mods were not tested. With the shortcut in finding 2, the server can still wait for a chunk that is already loading. A strike frozen mid-beam can show a faint flash or shake that does not go away for a viewer farther than about 144 blocks; this is rare, because all players must leave within 8.5 s.
