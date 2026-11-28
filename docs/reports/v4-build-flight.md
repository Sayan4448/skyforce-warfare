FLIGHT V4 REPORT (jets and Frelon): loops, aileron rolls and a per-frame cockpit camera

`compileJava` passes (BUILD SUCCESSFUL). The work is committed. The game was not launched.

## (1) Branch and worktree
- Branch: `worktree-wf_5c017846-abe-1`
- Commit: `63aaf94`, "flight V4: loops and aileron rolls on the keyboard …", on top of `3bbec21`.
- Worktree: `C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_5c017846-abe-1`

## (2) Files (flight module only)
- New:
  - `src/main/java/com/craftostudio/skyforce/jet/Attitude.java`: common math. Orientation is Ry(-yaw) Rx(pitch) Rz(roll), the IA and camera convention. It also has the interpolated attitude, the Euler extraction with gimbal handling, and the alternate triple.
  - `src/main/java/com/craftostudio/skyforce/jet/CockpitView.java`: common interface for the jets and the Frelon. It holds the rider-look convention and the `Window` holder that neutralises IA's camera hook.
  - `src/main/java/com/craftostudio/skyforce/jet/JetAttitudeMessage.java`: c2s message carrying the pilot's bank.
  - `src/main/java/com/craftostudio/skyforce/jet/client/CockpitCamera.java`: the per-frame camera.
- Modified:
  - `jet/JetEntity.java`
  - `jet/JetSetup.java` (registers the new message on channel `skyforce_jet`)
  - `jet/client/JetClient.java` (V-key look conversion)
  - `jet/client/JetHud.java` (4th row)
  - `heli/FrelonEntity.java`
- Simulators (scratchpad, not committed):
  - `C:\Users\Sayan\AppData\Local\Temp\claude\89d6f6adfb8dfaf7\91ce9c38-0051-4ae7-b2fa-a419cb071c1d\scratchpad\jetsim4\loop.py`: IA physics, loop feasibility.
  - `C:\Users\Sayan\AppData\Local\Temp\claude\89d6f6adfb8dfaf7\91ce9c38-0051-4ae7-b2fa-a419cb071c1d\scratchpad\jetsim4\attsim.py`: a port of the new attitude code that checks continuity.

## Root cause of the first-person "teleport" stutter when descending
I checked every point below with javap on the mapped Forge jar and in the IA source.
1. **Main cause: the view pitch moved in 20 Hz steps.** V3 `JetEntity.positionRider` added the jet's pitch change to the pilot's `xRot` once per tick, clamped to ±90.
   - `LocalPlayer.getViewXRot(partialTick)` returns `getXRot()` with no interpolation.
   - `getViewYRot` does lerp for passengers.
   - So yaw (turns) was smooth, but every nose movement (dive, push-over, stall drop, take-off rotation) reached the view as one step per tick.
2. **Amplifier: the eye position swam in dives.** IA's `GameRendererMixin` pivots the first-person eye with the vehicle attitude. It runs before `Camera.setup`, so it uses the previous frame's camera angles.
   - The pivot offset is |R·(0,−eye,0) + (0,eye,0)| = 2·eye·sin(angle/2), about 1.6 blocks at 60° nose down.
   - The eye ends up wrong by that offset times the view's turn since the last frame. In a dive it jumped every time the view moved.
3. **Minor: the look offset was lost in steep dives.** The ±90 clamp in positionRider, plus `Entity.turn` clamping `xRot` and `xRotO` separately, wiped out the look offset near the vertical.

**Position interpolation, checked: no jump in the entity data.**
- The jet and the rider both lerp xo→x, set by `setOldPosAndRot`. The rider is placed after the jet in the same tick.
- The server corrects a client-driven vehicle only on a collision mismatch ("moved wrongly"). It never changes the jet's velocity, so no motion packets are sent.
- The "moved too quickly" limit is 10 b/t, above the 7.5 b/t speed cap.

**Extra bug found and fixed.** IA's remote interpolation stores the yaw modulo 360 (`Entity.setRot`). A remote jet or Frelon, and a gunner's camera, spun a full turn for one tick whenever the yaw crossed ±360. `Attitude.keepYawContinuous` fixes it.

## (3) Design and controls

### Flight model (4 jets)
- **No pitch limit.** The attitude is stored canonically (|pitch| ≤ 90). The server accepts only that: `absMoveTo` clamps pitch to ±90, and the vanilla packets carry it.
- **Crossing the vertical.** `flipFamily` switches to the other Euler triple (yaw+180, 180−pitch, roll+180). It also moves these to the same triple, so the plain lerps of the renderer, camera and riders stay continuous:
  - the start-of-tick values (`yRotO`, `xRotO`, `prevRoll`);
  - the riders' yaw, head yaw and body yaw.
  - The half turn is taken toward yaw 0, so the yaws do not creep.
- **Working frame.** The keyboard controller flies the triple whose bank is within ±90° (10° hysteresis). S therefore always pulls toward the pilot's head, through the vertical and over the top.
- **Auto wings-level:**
  - While a pitch key is held, wings-level means level along the loop, so it never fights a loop.
  - Upside down with no pitch key, the jet rolls back upright the short way. The turn stays off until the bank is back under the maximum.
- **Coordinated turn.** It keeps the V3 strength, then fades near the vertical and reverses past it (×clamp(3·cos pitch)).
- **Sustained pull.** After 1 s held, the pitch rate ramps from 0.7 to 1.1 × pitchSpeed over another second. Taps and short holds keep the V3 feel.
- **Simulated loops:**

  | Jet | Loop time | Height gained | Lowest speed |
  |---|---|---|---|
  | Faucon | 5.2 s | ~69 blocks | 1.4 b/t |
  | Faucon + afterburner | 5.2 s | 126 blocks | 2.7 b/t |
  | Gerfaut | 5.1 s | 73 blocks | 1.5 b/t |
  | Marteau | 6.0 s | 47 blocks | 0.78 b/t |
  | Corbeau | 6.4 s | 57 blocks | 0.82 b/t |

  - The attitude sim kept the rotation continuous: at most 3.85°/tick in a loop and 18°/tick in an aileron roll, with lerp drift under 0.01°.
- **Bank sync.** With loops the bank can no longer be derived from the turn rate, so it is synced:
  - The pilot's client sends it with `JetAttitudeMessage` when it moved by 0.5° or more.
  - The server checks that the sender is this jet's controlling passenger, that the value is finite and wraps it, and accepts at most 3 per tick per jet.
  - It goes into synced `BANK` data. The server uses it for its own transform (weapon mounts).
  - Remote clients ease toward it at IA's interpolation pace.
  - When nobody pilots, the server writes `BANK` from its own roll.
- **Remote loops.** `lerpTo` aims at whichever Euler triple is closer to the current one, so remote players see the jet fly over the top instead of spinning half a turn. A remote rider's head yaw gets the same half-turn correction.

### Cockpit camera (4 jets and the Frelon, both seats; `CockpitCamera`)
- **Rider rotation.** Aboard, the player's own rotation is the look relative to the cockpit:
  - Its yaw is turned with the vehicle's in positionRider.
  - Its pitch is the head's own; the mouse is the only thing that changes it.
  - Free look has no ±105° clamp.
- **Orientation.** Every frame, `ViewportEvent.ComputeCameraAngles` (HIGHEST priority) computes the view as the vehicle attitude, interpolated exactly like the model, times the relative look.
  - It sets yaw, pitch and roll in the event.
  - It also sets the camera's rotation quaternion and its look, up and left axes, so billboards and sound follow.
- **Eye position:**
  - The eye sits at the rider's interpolated position plus the eye height turned with the vehicle. This uses `Camera.setPosition`, found by reflection under its SRG name `m_90581_`.
  - Third person: the camera sits behind that eye along the view, at 4 + zoom, clipped with `getMaxZoom` (`m_90566_`). Front view looks back at the pilot.
  - IA's eye pivot is neutralised for our vehicles during set-up: they return 0 from `getViewXRot(partial)` and `getRoll(partial)` from RenderTickEvent start until our handler runs.
  - If the reflection fails, it logs once, leaves the eye where vanilla puts it, and keeps the orientation.
- **Modes.** Mouse mode (V) keeps the world-aim view with a level horizon. V converts the look both ways, so the view does not jump.

### Controls
- **S / Z held:** loop / outside loop, with no limit. A tap is about 5° and a 1 s hold about 45°, as in V3.
- **Q / D:** bank and turn, as in V3.
- **Double tap of Q or D** (within 0.35 s): a full aileron roll that way in 1 s, without changing the heading. The opposite key cancels it.
- **Upside down with no S or Z:** the jet rolls back upright by itself. Q or D roll it their way instead.
- **V:** mouse mode, unchanged. It does no loops; pitch stops at 89°.
- **Mouse:** free look, 360° of yaw and ±90° of pitch. The view rolls with the aircraft.
- **HUD:** new 4th row, "TANG +12°  INCL -30°  DOS" (DOS shows when inverted).

## (4) New lang keys
{"skyforce.hud.pitch":["TANG %s°","PITCH %s°"],"skyforce.hud.bank":["INCL %s°","BANK %s°"],"skyforce.hud.inverted":["DOS","INV"]}

## (5) Integration requests
1. **Data module, `docs/CONTROLES.md`, jet and Frelon sections:**
   - hold S for a loop, Z for an outside loop;
   - double tap Q or D for an aileron roll, the other key cancels it;
   - upside down, the jet rolls itself back upright;
   - the view rolls with the aircraft in first and third person, and the mouse looks around freely;
   - the HUD has a new TANG / INCL / DOS row.
2. **Integrator (optional):** add `.updateInterval(1)` (or 2) to the jets and the Frelon in SkyEntities. Remote loops will look smoother, and the rider's head flip at the vertical will match the jet's flip better (today 1–3 ticks of offset).
3. **Cinema module:**
   - CockpitCamera only acts when `mc.getCameraEntity() == mc.player` and the player rides a jet or the Frelon.
   - A cinematic should switch the camera entity, or set angles and position in its own lower-priority handler.
   - Shake handlers (orbital) keep adding to the angles.
4. **All modules:** aboard a jet or the Frelon, the player's rotation is now cockpit-relative. Code that needs the world look must use the camera (`getMainCamera().getLookVector()`) or the vehicle's forward vector. Nothing does today: weapons use the mount forward, and the weapon HUD uses RenderLevelStageEvent matrices, which follow the new camera.
5. **Autotest:** `AutoTestDriver` `turn` / `setLook` now set a cockpit-relative look when aboard.

## (6) In-game checks (expected results)
1. **Faucon loop.** Level flight at about 216 km/h, 120 m or more up. Hold S:
   - The nose rises, passes the vertical and goes over the top. In the upper half the HUD shows DOS and INCL ±180.
   - It is back level in about 5 s, about 70 m higher at the top.
   - No jerk or half-turn of the view at the vertical, in first or third person.
   - With afterburner the loop is wider. Marteau and Corbeau loop in about 6 s, and the stall warning may flash at the top.
2. **Outside loop.** Hold Z: the nose goes down, under and back up, with the same smoothness.
3. **Half loop.** Hold S until upside down at the top, then release:
   - The nose holds.
   - The jet rolls upright in about 2 s and ends facing roughly the opposite heading.
   - Holding Q when upside down rolls it left, all the way to a left bank.
4. **Aileron roll.** Double tap D: one full roll right in about 1 s, with no heading change.
   - D, then Q during the roll: the roll stops.
   - A single tap still gives a small bank, as in V3.
   - On the ground nothing happens.
5. **V3 unchanged:**
   - take-off and landing;
   - a turn: bank 60° in 0.8 s, full circle in about 6 s, wings level 1.5 s after release;
   - pitch taps;
   - crash damage.
6. **First-person camera:**
   - In a 60° bank the cockpit stays fixed on screen and the horizon tilts.
   - Diving with Z or pushing over is smooth, with no 20 Hz steps. Moving the mouse during a dive does not make the eye swim.
   - Upside down, the view stays inside the canopy.
   - The mouse looks behind you with no clamp.
7. **Third person:**
   - F5: the camera is behind the jet and rolls and loops with it, clipped by terrain like vanilla.
   - F5 twice: front view of the pilot.
8. **Mouse mode (V):** the view does not jump when switching either way, the horizon stays level, the jet follows the view, and the pitch stops at 89°.
9. **Frelon, pilot and gunner:**
   - The view tilts (20° forward) and banks smoothly with the helicopter.
   - Free look all round.
   - Third person behaves the same way.
10. **Multiplayer, second player watching:**
    - The loop goes over the top, upside down in the upper half, with no half spin.
    - Rolls and banks are visible.
    - Remote jets and the Frelon no longer spin a full turn for one frame when their yaw crosses ±360.
    - No "moved wrongly" warning in the server log.
11. **Dedicated server:** it starts and runs, with no client class loaded.

## Remaining risks
- The camera now rolls in first and third person, as the V4 contract asks. V3 had no roll. If Sayan dislikes the third-person roll, ask for a config option.
- The remote rider's head may glance sideways for 1–3 ticks at a loop's vertical, because the jet (update interval 3) and the player (2) arrive at different times. This is cosmetic.
- IA's damage wobble shakes the cockpit model but not the camera.
- Untested with Oculus shaders.

