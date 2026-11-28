## Branch and commit
- Branch: `worktree-wf_e056d31f-20b-3`
- Commit: `d2ee938`, on top of the builder's `6790d55`
- Worktree: `C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_e056d31f-20b-3`
- `compileJava` passes (BUILD SUCCESSFUL, exit 0). The log is in `build-log.txt`, which git ignores. Nothing was run in game.

## Findings

**1. Orbital cinematic plays when the shooter is in the blast zone: FIXED.** The finding was right: the danger test ran after the spawn and `cinematic` was always `true`.
- `OrbitalRemoteItem.use` now computes `inDanger` before the spawn and calls `spawn(..., power, !inDanger)`. A shooter in the zone gets only the red DANGER line.
- New helpers in `OrbitalRemoteItem`:
  - `public static final double DANGER_MARGIN = 4.0`
  - `inDangerZone(Vec3 pos, Vec3 target, int power)`
  - `withinRadiusDanger(Vec3 pos, Vec3 target, float radius)`
- Client guard: `OrbitalCinematic.start` returns early if the local player is within `strike.radius + 4` of the strike.
- I did not add the optional "abort when the dome nears the player". The player is at least radius + 4 from the centre and is held still. The dome never grows past the radius, and abort-on-hurt still covers everything else.

**2. Airstrike cinematic starts when the caller is in the blast zone: FIXED.** The finding was right.
- `AirstrikeRemoteItem.use` now sends `AirstrikeCinematicMessage.start` only when the caller is outside the zone.
- New `public static boolean inDangerZone(Vec3, Vec3, BombType)`. `dangerRadius` is now public.
- Client guard: `AirstrikeCinematic.start` returns if the local player is in the danger radius of the target, or if there is no player. I also removed an unused `StrikePlaneEntity` import there.
- The RELEASE message is still sent. With no session, the client ignores it (planeId check).

**3. Far-visual age stutters or freezes at low TPS: FIXED.** I chose the smooth local clock over only widening the tolerances.
- `OrbitalStrikeEntity.VISUAL_SYNC_TICKS` is now public.
- `OrbitalVisual` was rewritten:
  - The age is a float clock. `sync(age)` estimates the pace from the messages (server ticks per client tick, smoothed, between 0.25 and 1).
  - `advance()` moves the clock at that pace and eases drift out at most ±0.5 per tick. It never runs backwards and never goes more than 12 ticks past the last message.
  - It jumps only when the drift is over 25 ticks (first message, reload, long stall).
  - `frozen()` now waits about two sync periods at the measured pace (25 client ticks at 20 TPS, up to 85 at 5 TPS), instead of a fixed 15.
  - `renderAge` interpolates with the last step.
- `OrbitalVisuals` calls `v.sync(age)` on every message. Particles are spawned once per whole age through `particleAge`. Without that, a slow clock would fire the one-shot bursts at `BEAM_LAND` and `beamEnd` twice, and a catching-up clock would skip them.
- `OrbitalParticles.tick` now takes the age: `tick(ClientLevel, OrbitalVisual, int age, float density)`.
- The cinematic shots run on the same clock (`age()` and `renderAge`), so they no longer rewind.

**4. In-game check #3 (summon 400 blocks away) cannot pass: FIXED in the docs.** The finding was right: that strike never ticks, so no visual is ever sent. No code change; this is by design.
- `docs/orbital-timeline.md`, V4 section now says:
  - the 512-block range is for watchers of a strike that is ticking;
  - the new clock behaviour;
  - no cinematic inside the blast zone, for both the orbital strike and the airstrike;
  - the corrected check (below).

## New lang keys
None. The builder's JSON list is unchanged and still to be added by data.

## Remaining risks
- Firing close to yourself now gives no cinematic: within radius + 4 of the target (26 blocks at level 5 with config 22), or within an airstrike bomb's danger radius (12-24, nuke 48). A tester who fires short may think the cinematic is broken. The DANGER line explains it.
- `dangerRadius` is still a rough per-bomb table, and I could not check it against the bombs module's real blast radii. If a bomb hits wider than its entry, the caller could be outside the radius, get the cinematic, and still be in range.
- The client-side guards use the client's copy of `nukeRadius` / `orbitalRadius`, with fallbacks 40 / 22. The server-side check is the authority.
- On a normal 20 TPS server, network jitter can change the visual speed by a few percent around each message. That should not be visible, but I have not checked it in game.
- When a strike stops ticking, it now holds at up to 12 ticks past its last message, then freezes. When it resumes, it eases back with no rewind (or jumps if more than 25 ticks off).

## In-game checks (changed or new; the builder's others still apply)
1. **Orbital, in the zone:** at level 5, fire at a block about 15 blocks away. Expected: no cinematic, the red DANGER line is visible, you can move, and the strike still works.
2. **Orbital, outside the zone:** fire 60-120 blocks away. The full cinematic plays as described by the builder.
3. **Airstrike, in the zone:** with a nuke, call it about 30 blocks away (danger radius 48). Expected: no cinematic, the DANGER line is visible, you can run, and the bomber and bomb behave normally. Called 80 or more blocks away, the cinematic plays.
4. **Seen from far** (replaces the builder's check 3):
   - Two players: A fires near himself, B watches from 300-500 blocks away.
   - Alone: `/forceload add ~400 ~`, wait a second, then `/execute positioned ~400 ~ ~ run summon skyforce:orbital_strike ~ ~ ~`. When done, `/forceload remove all`.
   - Expected: rings, then beam, then dome, all smooth; faint sounds; no damage, since there is no owner.
   - Without forceload nothing shows, and that is expected.
5. **Low TPS:** load the server so it drops to about 10-15 TPS (for example with many entities) and watch a strike, or its cinematic. Expected: it plays slower but smoothly, with no rewinding or jerks every half second. The impact and dome-burst particle bursts appear exactly once.
