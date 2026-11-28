FLIGHT V4 FIXER REPORT

`compileJava` passes (BUILD SUCCESSFUL in 25s). The fixes are committed. The game was not launched.

## Branch and commit
- Branch: `worktree-wf_5c017846-abe-1`
- Worktree: `C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_5c017846-abe-1`
- Commit: `a201f30` "flight V4 fixes: ...", on top of `63aaf94`.
- Files changed, all in the flight module:
  - `jet/JetEntity.java`
  - `jet/CockpitView.java`
  - `jet/client/CockpitCamera.java`
  - `jet/client/JetClient.java`
  - `heli/FrelonEntity.java`

## Per finding

### 1. lerpTo uses a stale BANK (major): FIXED
- **Verified.** `ServerEntity.sendChanges` sends the move or rotation packet before `sendDirtyEntityData`. The pilot's flip and the new bank reach the server in the same tick. So at the flip, `lerpTo` still sees the pre-flip BANK. Its 180° term cancels the yaw term, and the lagging pitch then picks the wrong triple.
- **Fix.** `lerpTo` now scores the two triples on yaw and pitch only. The triples are 180° apart in yaw, so yaw alone separates them.
- `setZRot` still eases toward BANK (+180 when flipped). By the time it runs, the data packet of the same tick has updated BANK.

### 2. Crosshair no longer matches the aim (major): FIXED with the reviewer's Option A, inside the flight module
- **Verified.** These all read the player rotation as the world look, and in V4 that rotation was cockpit-relative:
  - `RemoteAim` and `OrbitalRemoteItem` (client and server);
  - `StrikeMarkers`;
  - `TvMissileEntity.launch` (server);
  - vanilla pick and bows;
  - IA's `RotationalManager.getCamera` (javap: with `adaptPlayerRotation` false it aims from the pilot's yaw and pitch only).
- **New convention** (doc in `CockpitView`): aboard, the player's rotation stays the world look direction, as in V3.
  - `CockpitCamera` keeps the cockpit-relative look as client state.
  - At `RenderTickEvent` START (javap of `Minecraft.runTick`: after `MouseHandler.turnPlayer`, before `GameRenderer.render`, so before the pick), the change of the player's rotation since the last write is taken as the mouse input.
  - That input is applied in the cockpit frame, so it still moves across the rolled screen as before.
  - The world look (interpolated attitude × relative look) is then written back: yRot, yRotO, xRot, xRotO and head yaw.
  - The camera builds its view from the same state.
- **Mouse past the vertical.** `Entity.turn` clamps the pitch at ±90. Between frames (render END and ClientTick END), the player's `xRotO` is parked at 0. `Entity.turn` adds the same input there, so when xRot hits the clamp, the full input is read from `xRotO`. A guard falls back to the xRot delta if something else touched `xRotO`.
- **Hand sway.** LocalPlayer's bob is shifted by the part of the change that comes from the vehicle. The hands therefore lag only behind the mouse, and they do not swing when the world yaw turns by half a turn as the look passes straight up in a loop.
- **Removed:**
  - the per-tick yaw follow in `positionRider`, in both `JetEntity` and `FrelonEntity`;
  - the `lookToWorld` / `lookToCockpit` conversions;
  - in `flipFamily`, the turning of the riders' look. Only the seated body yaw (`yBodyRot`) still turns, so its render lerp does not spin.
- **Changed:**
  - Jet `adaptPlayerRotation` is now `!hasLocalRider()`, the same as the Frelon (any seat).
  - Jet `copyEntityData` no longer applies the ±105° clamp to any local rider.
  - The V key now just resets the look state. Both modes use the world look.
- **Result:** the crosshair matches the aim for:
  - the vanilla pick (block outline, entity target), bows and food;
  - the strike and orbital remotes, on the client and on the server;
  - the strike laser and TV missile launch;
  - IA turrets for the jet pilot and the Frelon pilot and gunner.
- Other modules need no integration change. Report V4 integration request 4 ("rotation is cockpit-relative") is withdrawn.

### 3. Elevators push over the top of a loop (minor): FIXED
- **Verified.** tickVisuals reads the canonical triple, whose roll is ±180 in the upper half of a loop. The same happens in any inverted flight, on all clients.
- **Fix.** The commands are now in the body frame:
  - `pitchCmd` is multiplied by the sign of cos(roll);
  - `yawCmd` (rudder, same bug class) by the sign of cos(roll)·cos(pitch).
- Both factors give the same result in either Euler triple and are +1 head-up, so V3 flight is unchanged.
- I checked the signs numerically against body rates from rotation matrices: 20,000 random attitudes in both triples, 0 mismatches (`C:\Users\Sayan\AppData\Local\Temp\claude\89d6f6adfb8dfaf7\91ce9c38-0051-4ae7-b2fa-a419cb071c1d\scratchpad\review4\elev_check.py`).

### 4. View snaps on dismount or bail-out (minor): FIXED by the change for finding 2
- **Verified** for V4: the relative rotation became the vanilla view.
- The player's rotation is now always the world look, so leaving the jet or the Frelon (IA double-press or destruction) keeps the view direction. Only the roll returns to level.
- On the next frame `resetLook` puts back a parked `xRotO`.
- No `removePassenger` hook is needed.

## New lang keys
None. The V4 keys are unchanged: {"skyforce.hud.pitch":["TANG %s°","PITCH %s°"],"skyforce.hud.bank":["INCL %s°","BANK %s°"],"skyforce.hud.inverted":["DOS","INV"]}

## Remaining risks
- **Rider head drawn wrong (cosmetic, same as V3).** Other players, and your own F5 model, draw the head from the world look relative to a body that IA has pitched. In a 60° dive the head looks pitched an extra 60°. V4's relative look avoided this; V3 had it.
- **Head spin at the vertical.** When the look passes straight up or down, the world yaw turns by half a turn. Remote players may see the head spin quickly at a loop's vertical.
- **Server yaw clamp (same in V3 and V4).** On the server, IA clamps the player's yaw to the jet's yaw ±105°. A server-side remote aimed while looking backward over the shoulder gets the clamped yaw.
- **AutoTestDriver `look` / `turn` aboard.** Its writes are read as mouse input in the cockpit frame. In level flight that equals the world look; with bank or pitch it is a cockpit-frame turn.
- **Rare BANK race.** If the bank message and the vehicle packet are processed in different server ticks, a remote jet can roll the wrong way by about 18° for one tick.
- **xRotO parking.** Any other mod that reads the local player's `xRotO` between frames, while riding a jet or the Frelon in keyboard mode, would see 0. Vanilla does not; it only reads it during render, where it is restored.

## In-game checks (in addition to the V4 report's checks 1 to 11)
1. **Crosshair = aim, keyboard mode.**
   - Dive at 40° with a block under the crosshair:
     - the block outline sits on it;
     - the strike or orbital remote marks that block, not the horizon;
     - the strike laser points there.
   - The same in a 60° bank.
   - The same as gunner and pilot in the Frelon; a Frelon nose rotary cannon fires at the crosshair.
   - A bow fired from the jet goes where the crosshair points.
2. **Mouse look.**
   - In a 90° bank, moving the mouse right moves the view right on screen (rolled).
   - With the jet diving straight down, looking ahead, move the mouse down and then up. The view goes past the vertical smoothly, with no sticking.
   - Do a full loop with the mouse untouched. The view stays fixed in the cockpit, with no hand swing at the vertical.
3. **Dismount.** In a 60° dive, double-press dismount. The view keeps pointing where it did; only the horizon levels. The same when the jet is destroyed.
4. **V key.**
   - Keyboard to mouse: the view does not change direction; the horizon levels.
   - Mouse to keyboard: no jump; the roll comes back.
5. **Elevators** (F5 on the pilot's client, and a second player watching): holding S through a whole loop, the trailing edges stay up (pull) over the top too. Inverted level flight with S also shows a pull.
6. **Second player watching a loop:** no 15 to 35° twist at either vertical (repeat check 10 of the V4 report).

