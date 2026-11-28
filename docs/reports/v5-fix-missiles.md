**Branch and commit**
- Branch: `worktree-wf_02d9b2bc-9d4-6`
- Checkout: `C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_02d9b2bc-9d4-6`
- Commit: `afec674`, on top of `edd1f81`.
- `compileJava processResources` passes: `compileJava` ran and the build succeeded, with 0 errors and 0 warnings. Javac printed its usual deprecated-API note, which covers the whole project. The log is in `build-log.txt`.
- I did not run the game, `runClient` or `runServer`, and I did not touch ports 25565 or 25575.
- I changed only files under `src/main/java/com/craftostudio/skyforce/guided/`: `GuidedPhysics`, `WarheadEntity`, `MirvMissileEntity`, `CruiseMissileEntity`, `CruiseMissileRemoteItem`, `client/CruiseMissileHud` and `client/GuidedCinematics`.

**Findings**

1. **FIXED (major): MIRV warheads froze in non-ticking chunks and exploded later.**
   - **Cause, confirmed:** 1.20.1 removes an entity from the tick list when it moves into a section that is loaded but not ticking. The sweep only stopped at unloaded chunks.
   - **Fix:**
     - `GuidedPhysics.ticks(level,pos)` wraps `isPositionEntityTicking`.
     - `WarheadEntity.tick` fizzles if the next position does not tick. When it hits something, it fizzles instead of exploding if the hit point does not tick.
     - `MirvMissileEntity.release` pulls a ring point that does not tick toward the target, 1/8 of the ring at a time, down to the target itself. So every warhead still lands.
   - **Freeze when the area stops ticking mid-flight** (for example the user walks away or takes a portal):
     - I did not use `shouldBeSaved`, because whether chunks still tick when they are saved at shutdown depends on engine ordering.
     - Instead, the warhead and the bus both save `LastTick` (the game time of their last tick).
     - If more than `GuidedPhysics.MAX_TICK_GAP` = 20 game ticks pass between two of their ticks, they are removed harmlessly: smoke, far-visual end flag, no blast and no more releases.
     - A save and reload leaves no gap, because the game time is saved. So in-game check 14 (the MIRV resumes after a reload) still holds.
     - This also covers the bus being frozen in re-entry or split, which would otherwise release its warheads much later.

2. **FIXED (minor): the ground shot started after most impacts.**
   - **Cause, confirmed by simulating the server physics:** the first impact comes about 41 ticks after the first release. The last impact comes 55, 66 and 78 ticks after it at P1, P3 and P5. The old ground shot appeared at about 49, 61 and 73 ticks.
   - **Fix:** `BusShot` now ends 20 ticks (`HOLD`) after the client sees the first release. The fallback is kept for when the missile is gone. With both fades, the ground shot is on screen about 12 ticks before the first impact, so the whole chain is seen.
   - The downward tilt now follows the time since the first release.

3. **FIXED (minor): crater debris set off warheads.**
   - **Cause, confirmed:** `SpaceBlast.throwDebris` spawns `FallingBlockEntity`, and javap shows it overrides `isPickable`.
   - **Fix:** `hittable` now excludes `FallingBlockEntity`. The filter is shared, so this covers the warheads, the cruise missile, its launch-tube check and its `canHit`.

4. **PARTLY FIXED (minor): the cruise missile's range matched the TV missile's, but the tooltip said 256.**
   - **Cause, confirmed:** the range is 136 blocks at 10/10 and 168 at 12/12. It only goes beyond the TV missile's 192 from 14 chunks, and reaches 256 from 18.
   - **Honesty fix:**
     - New `CruiseMissileEntity.signalRange(view, sim)`, which the server also uses.
     - `CruiseMissileRemoteItem.range()` returns `CruiseMissileHud.estimatedSignalRange()` on the logical client, behind `EffectiveSide` and `DistExecutor`. That estimate is `min(effective render distance, ClientLevel.getServerSimulationDistance())`, so the base tooltip line now prints the real range.
     - On the server, `range()` still returns 256. The launch needs no target, so nothing changes there.
     - New tooltip line: "at most 256, set by the server view distance".
   - **REJECTED: real long range through moving forced chunk tickets.** The pilot's client only has the entity and the terrain within the server view distance of the body. A nose camera beyond that would show void and lose the entity, so tickets cannot fix it.

**New lang keys (JSON)**
```json
{"tooltip.skyforce.cruise_missile_remote.range":["Portée du signal fixée par la distance d'affichage du serveur (au plus %s blocs)","Signal range set by the server view distance (at most %s blocks)"]}
```
The builder's earlier keys are unchanged.

**Integration request for data / CONTROLES**
- Say that the cruise missile's range equals the TV missile's limit: about 136 blocks on a default server and 168 in default singleplayer.
- It only goes beyond the TV missile with 14 or more chunks, and reaches the 256 cap with 18.

**Remaining risks**
- The tooltip estimate uses the effective render distance. If a client's render distance is set below the server view distance, it under-estimates the range. It never over-states it.
- A ring that is partly beyond the ticking area becomes an uneven, smaller ring on that side. That is intended: every warhead still lands.
- Bus or warheads frozen for more than 20 game ticks are dropped on purpose, even if the user comes back soon.
- The cruise missile freezing in a non-ticking chunk (it is not saved) is not covered by the tick-gap check. It is out of scope and very unlikely, because the signal range is at most the simulation distance.

**In-game checks**
- **A:** MIRV at P3 about 150 blocks away on a 10/10 server, with the ring partly past the simulation distance:
  - all warheads land;
  - the far side of the ring is pulled in;
  - nothing goes off later when you walk there.
- **B:** Launch the MIRV, then go through a portal or `/tp` far away during the ascent. When you come back, the missile has vanished in smoke with no strike.
- **C:** Save and quit during the split, then reload: it resumes, the same as check 14.
- **D:** Cinematic shot 3 opens before the first impact and shows the whole chain at P1, P3 and P5.
- **E:** At P5 the warheads chain evenly at ground level and none goes off in the air on debris.
- **F:** The cruise remote tooltip reads "range 136 blocks" on a default dedicated server and "168" in default singleplayer, followed by the new range line.
- **G:** The dedicated server starts cleanly. The client-only HUD class is only reached through `DistExecutor`.
