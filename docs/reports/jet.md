JET MODULE REPORT: Faucon multirole fighter

## (1) Branch and worktree
- Branch: `worktree-wf_918910f3-3e5-1`, commit `3ec0156`.
- Worktree: `C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_918910f3-3e5-1`
- `compileJava` passes (BUILD SUCCESSFUL, no warnings). I did not launch the game.

## (2) Files
Common code:
- `src/main/java/com/craftostudio/skyforce/jet/FauconEntity.java`: stub replaced. The constructor `(EntityType<? extends AircraftEntity>, Level)` is unchanged.
- `jet/ControlMode.java`: static `mouseAim`, default `true` (mouse arcade).
- `jet/AfterburnerMessage.java`: c2s, validated on the server.
- `jet/JetSetup.java`: MOD-bus common setup; registers the message in `enqueueWork`.

Client code (`jet/client/`):
- `JetClient.java`: MOD-bus registration of the renderer, key V and the HUD overlay. A nested `Events` class on the FORGE bus handles the client tick.
- `JetRenderer.java`
- `JetEngineSound.java`
- `JetHud.java`

Data:
- `src/main/resources/data/skyforce/aircraft/faucon.json`

## (3) Design and controls

**Flight model** (JSON stats plus code; tuned with a tick-by-tick simulation of IA's physics pipeline):
- Level top speed is 3.0 b/t (216 km/h) at full throttle. With afterburner it is 5.0 b/t (360 km/h). Speed is hard-capped at 7 b/t.
- Custom `getGravity`: lift grows with the square of horizontal speed and fully cancels gravity at `STALL_SPEED` 1.05 b/t (76 km/h).
  - Below that speed the jet sinks and the nose drops by up to 2.5°/tick, so it stalls.
  - A vertical climb also loses lift.
- Take-off roll (simulated): about 37 blocks at full throttle, about 22 blocks with afterburner. Lift-off is around 1.0 b/t.
- Taxi speed is about 0.37 b/t.
- Landing: the brake factor is 0.97. Shift lowers the throttle and brakes; rollout is about 30–40 blocks.
- Turn rates: yaw 3°/tick, pitch 3.5°/tick, input smoothing over 4 steps.
- Bank-to-turn: `setZRot` is overridden. The bank comes from the real yaw rate (rollFactor 60, smoothed), not from IA's local input. This gives the same roll on the pilot's client, the server and every remote client.
- Gear down adds a small drag (`GEAR_DRAG` 0.0015 per tick).

**Controls:**
- **Mouse arcade (default):**
  - `setInputs` steers the jet toward the pilot's view: yaw gain 1/30 and pitch gain 1/35 per degree of error. A step-response simulation showed less than 0.2° overshoot.
  - A pressed key still wins on its axis.
  - On the ground, pitch input is ignored (W/S taxi) and mouse yaw is scaled by speed, so the jet does not turn at standstill (A/D still turn it in place).
  - `adaptPlayerRotation` is false: the camera does not follow or roll with the jet.
  - `copyEntityData` skips the ±105° look clamp. This applies only to the local pilot in arcade mode; the server and other clients keep IA's behaviour.
- **Classic keyboard:** native IA controls. Z/S pitch down/up, Q/D turn, Space/Shift throttle up/down.
- **V:** toggles the mode, only while piloting a Faucon. An actionbar message confirms the new mode.
- **Left Ctrl (sprint key) held:** afterburner.
  - The flag is set locally for instant feedback and sent with `AfterburnerMessage`.
  - The server accepts it only from `player.getVehicle() instanceof FauconEntity` whose controlling passenger is that player.
  - The server stores it in a synced `EntityDataAccessor<Boolean>` and clears it when there is no pilot.
  - It is active only with the flag on, throttle above 90% and engine power above 0.5. When active it adds thrust (+0.016), triples fuel burn (server), shows the flame and plays `skyforce:jet_afterburner` once on every client when it ignites (volume 4, so about 64 blocks of range).

**Landing gear:**
- Computed on every client: a downward ground raycast every 2 ticks (up to 8 blocks) plus speed from the position delta.
- Hysteresis: retract above 4.5 blocks and 1.1 b/t; extend below 4.0 blocks, below 0.95 b/t, or on the ground.
- It extends in about 17 ticks and retracts in about 25.
- No packet is needed.

**Canopy:** opens when the jet is empty, closes with a pilot (the passenger list is synced).

**Control surfaces:**
- Elevators work as tailerons (pitch plus differential roll); the rudder follows yaw.
- The pilot sees his own inputs; everyone else sees the actual rotation rates.

**Engine sound:**
- `getEngineSound()` returns `SoundEvents.EMPTY`, which IA skips silently (checked in the SoundEngine bytecode).
- Each client runs a looping `AbstractTickableSoundInstance` per jet within 128 blocks whose engine is on.
- `resolve()` sets the hearing range to 128 blocks.
- Volume and pitch follow engine power, speed and afterburner.
- The loop stops when the entity is removed, when it is out of range, or after 2 s with the engine off (this frees the streaming channel). It restarts automatically.

**Particles:** heat smoke at the nozzle, thicker at low power; flame particles while the afterburner burns.

**Wingtip trails:** in the JSON, ±2.7 from the centreline. They appear only above about 2.2 b/t or in hard pulls.

**Renderer:** `JetRenderer extends AircraftEntityRenderer<FauconEntity>`, model `skyforce:faucon`, hooks for every contract §4 part:
- `gear_front`: rotates +90° about X when up (folds backward) and tucks up 0.2 block.
- `gear_left`, `gear_right`: rotate −90° about X (fold forward).
- `elevator_left`, `elevator_right`: rotate about X, ±20° pitch plus ±10° roll.
- `rudder`: rotates about Y, ±18°.
- `canopy`: −40° about X when open.
- `afterburner`: drawn only while active, full bright, with a length flicker around its pivot.
- `nozzle_glow`: drawn while engine power is above 0.05, full bright, brightness follows power.
- Shadow radius 2; culling box inflated by 4.

**HUD** (`registerAboveAll` "faucon_hud", shown only to the Faucon's pilot):
- Translucent box at bottom-left. It moves above the hotbar if the screen is too narrow for it to fit beside the hotbar.
- Lines: speed in km/h, altitude (Y), throttle %, afterburner (orange when on, grey when off), gear state (down / up / moving in amber), mode (SOURIS / CLAVIER).
- A flashing red stall warning shows just under the crosshair.

**Third-person view:** `getZoom()` returns 8.0, for about 12 blocks of total camera distance.

**faucon.json:**
- Slot order:

| Index | Slot type | GUI position |
|---|---|---|
| 0 | weapon (gun) | 50,24 |
| 1 | weapon (missile pod) | 72,24 |
| 2 | weapon (bomb rack) | 50,46 |
| 3 | upgrade | 72,46 |
| 4 | upgrade | 50,68 |
| 5 | booster | 17,66 |
| 6 | boiler | 17,40 |
| 7+ | inventory, 3×3 | 98,18 |

- All weapon slots sync to clients (`lastSyncIndex` is the boiler).
- Each weapon entry has non-empty FRONT, ROTATING and DROP lists.
  - Gun: FRONT at (−0.45, 0.95, 2.6).
  - Missile pod: FRONT at (±1.9, 0.75, −0.6).
  - Bomb rack: DROP at (0, 0.45, −0.2).
- Pilot seat at (0, 0.75, 1.3).
- 14 bounding boxes cover the fuselage, wings and fin.
- I did not touch weapon firing or selection; `getWeapons()` is unchanged IA behaviour.

## (4) New lang keys
{"key.skyforce.control_mode":["Mode de pilotage (souris/clavier)","Flight control mode (mouse/keyboard)"],"key.categories.skyforce":["SkyForce Warfare","SkyForce Warfare"],"skyforce.jet.mode_mouse":["Pilotage : souris (l'avion suit le regard)","Controls: mouse (the jet follows your view)"],"skyforce.jet.mode_keyboard":["Pilotage : clavier classique","Controls: classic keyboard"],"skyforce.hud.speed":["VIT %s km/h","SPD %s km/h"],"skyforce.hud.altitude":["ALT %s m","ALT %s m"],"skyforce.hud.throttle":["GAZ %s %%","THR %s %%"],"skyforce.hud.afterburner":["POSTCOMBUSTION","AFTERBURNER"],"skyforce.hud.gear":["TRAIN %s","GEAR %s"],"skyforce.hud.gear.down":["SORTI","DOWN"],"skyforce.hud.gear.up":["RENTRÉ","UP"],"skyforce.hud.gear.moving":["EN MOUVEMENT","MOVING"],"skyforce.hud.mode":["MODE %s","MODE %s"],"skyforce.hud.mode.mouse":["SOURIS","MOUSE"],"skyforce.hud.mode.keyboard":["CLAVIER","KEYBOARD"],"skyforce.hud.stall":["DÉCROCHAGE !","STALL!"]}
(`key.categories.skyforce` is shared with the weapon module; it only needs to be defined once.)

## (5) Registry and integration requests
- **Network channel:** the message is on its own channel `skyforce_jet:main` (`NetworkHandler.registerMessage("skyforce_jet", ...)`), not `skyforce:main`. Its id therefore never depends on the setup order of the other modules. No action needed; this is for information.
- **Optional, `SkyEntities.FAUCON`:** add `.updateInterval(1)` (or 2). The default of 3 combined with IA's 10-step client lerp makes remote jets trail several blocks behind at 3–5 b/t, which hurts air-to-air hits and smoothness.
- **Optional, `sounds.json`:** add `"attenuation_distance": 128` to `jet_engine` (the code already forces 128 for the loop) and to `jet_afterburner`.
- **Registry size vs contract:** `SkyEntities` uses `sized(2.5f, 1.3f)` while the contract says 3.0 × 1.6. Either works; the wingtips pass through terrain visually either way.
- No new registry objects are needed.

## (6) Risks and what to check in game
1. **Take-off, keyboard mode:**
   - Press V until the actionbar shows keyboard mode (mouse is the default), then hold Space until throttle reads 100%.
   - Expect a roll of about 35–40 blocks, lift-off around 70–80 km/h, then a climb with S.
   - Expect the gear to fold about 4–5 blocks above ground once past about 80 km/h.
   - With Ctrl held: about 22 blocks of roll, flame visible, afterburner sound once.
2. **Mouse arcade:** the jet should turn and climb toward where you look, smoothly and without wobble. If it is sluggish, raise `ARCADE_YAW_GAIN`/`ARCADE_PITCH_GAIN` in `FauconEntity`; if it oscillates, lower them.
   - The camera should not roll in this mode.
   - V must toggle and the HUD must show SOURIS/CLAVIER.
3. **Speeds:** the HUD should show about 216 km/h in level flight at full throttle and about 360 km/h with afterburner. On a dedicated server there must be no "moved too quickly" messages.
4. **Stall:** at low speed and high pitch, the nose should drop and "DÉCROCHAGE" should flash; diving should recover.
5. **Landing:** approach at about 90–110 km/h. The gear should come down below about 4 blocks. Touchdown should not destroy the jet, and Shift should stop it in about 30–40 blocks. The jet sits about 2.5° nose-up on the ground (IA `groundPitch`).
6. **Two players (most important):** player B watching player A's jet should see:
   - A's roll in turns;
   - A's elevators and rudder moving;
   - A's gear retracting and extending;
   - the afterburner flame only while A holds Ctrl, plus flame particles;
   - the canopy open when the jet is empty;
   - the engine loop audible from far away, with pitch rising as the jet speeds up.

   The engine loop must stop when the jet is picked up or destroyed. Also check that the server log shows no spam.
7. **Sign conventions are unverified against the real bbmodel:**
   - gear fold direction;
   - elevator up/down and differential direction;
   - rudder side;
   - canopy opening upward rather than into the fuselage.

   If a part moves the wrong way, flip the sign in `JetRenderer`. If the `afterburner` or `nozzle_glow` group is not a top-level group with `"visibility": true`, it will not draw.
8. **Fuel:** fuel should drain about 3× faster with afterburner. There is no flame with the engine off or the throttle below 90%.
9. **Weapons:** placing `jet_gun`, `missile_pod` or `bomb_rack` in weapon slots 0–2 must not crash. Each weapon slot has all three mount types; check that the weapon models appear at the nose and wing hardpoints and under the fuselage.
10. **Known shortcuts:**
    - `getGravity` uses a fixed −0.04 base, so Ad Astra per-planet gravity is ignored.
    - The control mode is not saved between sessions; it resets to mouse.
    - The HUD box is drawn above chat at bottom-left.
