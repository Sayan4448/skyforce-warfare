I fixed findings 1 and 2 in the orbital-anim files. Findings 3 and 4 are real, but they are in files outside this module, so they go back as integration requests. The build passes and the fixes are committed. Nothing was run in game and no server was started.

## Branch, commit
- Branch: `worktree-wf_02d9b2bc-9d4-3`
- Checkout: `C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_02d9b2bc-9d4-3`
- Commit: `ef34dd3` ("orbital-anim V5 fixes: ..."), on top of `baa0788`.
- `.\gradlew.bat compileJava processResources --no-daemon` gives BUILD SUCCESSFUL.
- Files changed (all under the checkout above):
  - `src\main\java\com\craftostudio\skyforce\orbital\client\OrbitalCinematic.java`
  - `src\main\java\com\craftostudio\skyforce\orbital\client\SpaceScene.java`
  - `docs\orbital-v5-preview.py`
  - `docs\shots_v5_orbital_preview.png`

## Findings

**1. The white fade hides the impact aftermath: FIXED.**
- Confirmed: the director starts the fade-out only when the shot ends at age 64. That left about 1 clear tick of the 14-tick shockwave.
- Change:
  - `IMPACT_SHOT_END = IMPACT + 3` (66), with `fadeOutTicks` 3.
  - The shockwave now lasts 7 ticks (new constant `SpaceScene.SHOCK_TICKS = 7f`).
  - Result: the flash, the shake and the spreading shockwave are clear from age 63 to 66. The white fade runs from 66 to 69.
- The ground shot now starts at about 69 instead of 68. Its white fade-in clears at 77, so the beam is still visible before `beamEnd` (80 at power 1, 100 at power 5).
- The preview now applies the director's fades (black fade-in on the ring shot, white fade-out on the impact shot). It renders frames at 63 to 68, so the frames match what the game will show.

**2. Core formation and departure are on screen too briefly: FIXED.**
- `RingShot.fadeInTicks` goes from 8 to 3. The screen is clear from about age 3, and the sparks start gathering at 0.5.
- The core now leaves the ring at 54 instead of 56 (`RELEASE = 54f`). The ring shot still ends at 57 (`RING_SHOT_END = RELEASE + 3`), so it holds 3 ticks on the departure.
- During those 3 ticks the aim leans toward the departing core, by up to `FOLLOW = 0.15f`. The camera itself stays on its arc. In the preview, the light streak flies toward the small blue dot of the planet, and Jupiter and the ring stay in frame.
- `wideDir`/`wideDist` now end their arc at `RING_SHOT_END` instead of `RELEASE + 1`. Both are 57, so the camera path is unchanged.
- The impact shot still starts at 57, so the last 6 ticks of the flight are seen exactly as before.
- Knock-on changes:
  - The race is 42 ticks instead of 44, so the laps are slightly faster.
  - Lap ends are now at ages 23.6, 30.7, 36.6, 41.5, 45.9, 49.7 and 53.2.
  - The core leaves the ring at 3759 units/tick instead of 3582.
  - The blue planet is recomputed automatically: it now sits about 34,000 units from Jupiter instead of about 25,000. Jupiter therefore looks a little smaller in the impact shot.
- The preview constants are synced and the preview sheet is regenerated: `docs\shots_v5_orbital_preview.png`, 27 frames.

**3. The HUD flash fires about 3 ticks before the space impact: confirmed, NOT FIXED here.**
- Cause: `OrbitalTimeline.flash()` starts ramping at `CHARGE_END` (60). `CinematicDirector.onOverlay` lets `ORBITAL_FLASH_ID` draw during the cinematic. `OrbitalClientEvents.renderFlash` draws it.
- Neither `OrbitalClientEvents` nor `CinematicDirector` is an orbital-anim file.
- **Integration request (architect / cinema owner):** skip the orbital flash overlay while a cinematic scene shot is showing. For example, add a static `CinematicDirector.sceneActive()` and check it at the top of `OrbitalClientEvents.renderFlash`. The alternative is to cancel `ORBITAL_FLASH_ID` in `onOverlay` when `current().scene() != null`.

**4. The new caption keys are missing in the data worktree: confirmed, NOT FIXED here (data role).**
- `wf_02d9b2bc-9d4-10` at `18eed5b` has only `.link`, `.charge`, `.fire` and `.impact` in `fr_fr.json` and `en_us.json` (lines 362 to 365).
- **Integration request (data):** add the 2 keys below. Until then, French players will see the English fallback captions.

## New lang keys
```json
{"hud.skyforce.cinema.orbital.form": ["ANNEAU DE JUPITER - LE CŒUR SE FORME", "JUPITER'S RING - CORE FORMING"],
 "hud.skyforce.cinema.orbital.laps": ["CHARGE - PUISSANCE %s/5 - TOUR %s", "CHARGING - POWER %s/5 - LAP %s"]}
```
`.link` is no longer used. `.fire` and `.impact` are reused.

## Remaining risks
- The builder's suggested new text for `docs/orbital-timeline.md` must now say "laps 12-54; released at 54; the ring shot holds 3 ticks on the departure until 57; then the impact shot from 57 to 66: hit at 63, shockwave, white fade from 66 to 69; then the ground shot".
- The HUD flash (finding 3) and the missing lang keys (finding 4) remain until integration.
- These are checked only by compiling and by the offline preview, not in game:
  - The translucent ring render type, the voxel planet and how the additive glows look.
  - The 3-tick follow pan, which is about 6 to 8 degrees and stops at the hard cut.

## In-game checks
1. `cinematicOrbital` on. Stand at least radius + 4 blocks from the target and fire `skyforce:orbital_remote` about 60 blocks away.
   - A short black fade-in, clear by about 0.15 s.
   - The sparks gathering into the ring gap are clearly visible with the "CORE FORMING" caption.
   - The core ignites at about 0.55 s.
2. Pull-back to the whole ring. Then "CHARGING - POWER n/5 - LAP x":
   - The laps speed up and the counter reaches LAP 8 at about 2.65 s.
   - The track glows brighter, and the core passes behind Jupiter on each lap.
3. At about 2.7 s the core leaves the ring on its tangent as a light streak, toward the small blue dot.
   - The camera leans slightly after it for about 0.15 s, then a hard cut.
4. Impact shot:
   - The core streaks in and hits the planet at 3.15 s, the same moment the beam lands in the world.
   - Flash, shake, and a shockwave band clearly spreading over the surface for about 0.15 s.
   - Then a 0.15 s white fade.
5. The ground shot is unchanged: beam, then dome.
   - At power 1 the beam must still be visible after the white fade-in (age 77 to 80).
6. Unchanged checks: Shift skips, damage aborts, firing within radius + 4 gives no cinematic and the DANGER line, power 1 vs 5 changes the sizes, `cinematicOrbital` off gives no cinematic, and a far player sees only the far visual.
7. Check whether the shooter's HUD pale flash still arrives just before the space hit (finding 3, not fixed yet).
