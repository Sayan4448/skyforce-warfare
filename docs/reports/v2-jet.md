JET MODULE V2 REPORT: Gerfaut, Marteau and Corbeau on a shared jet base

`compileJava` passes (BUILD SUCCESSFUL). The game was not launched.

## (1) Branch and worktree
- Branch: `worktree-wf_f2747da0-270-1`
- Commit: `3dc78c2` ("jet V2: shared JetEntity base + JetType params, Gerfaut/Marteau/Corbeau, Stealthy interface, generic JetRenderer/HUD/engine sound, aircraft JSONs")
- Worktree: `C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_f2747da0-270-1`

## (2) Files
All paths are under `src/main/`.

New common files:
- `java/com/craftostudio/skyforce/jet/JetEntity.java`: abstract, extends `AirplaneEntity`, implements `Stealthy`. It holds all the former Faucon code.
- `jet/JetType.java`: per-jet parameters, set through a builder. The builder defaults are the Faucon V1 constants.
- `jet/Stealthy.java`: small interface for lock-on, no client dependencies.

Rewritten files:
- `jet/FauconEntity.java`, `GerfautEntity.java`, `MarteauEntity.java`, `CorbeauEntity.java`: now thin subclasses of `JetEntity`. The public constructors `(EntityType<? extends AircraftEntity>, Level)` and `asItem()` are unchanged.
- `jet/AfterburnerMessage.java`
- `jet/client/JetClient.java`, `JetRenderer.java`, `JetHud.java`, `JetEngineSound.java`, `JetEffects.java`

Data:
- `resources/data/skyforce/aircraft/gerfaut.json`, `marteau.json`, `corbeau.json`

Unchanged: `faucon.json`, `ControlMode`, `JetSetup` (channel `skyforce_jet:main`).

## (3) Design and controls

**Hierarchy:** `AirplaneEntity` → `JetEntity` (abstract) → Faucon, Gerfaut, Marteau, Corbeau, which are siblings.
- Each subclass returns a `public static final JetType TYPE` from `getJetType()`. It is static, so it is safe to read during the super constructor.
- `JetType` fields:
  - flight: stall speed, afterburner thrust and fuel factor (`noAfterburner()` turns it off), max speed, gear drag, stall nose-drop, bank smoothing (roll rate), arcade gains
  - gear: retract/extend heights and speeds
  - visuals and sound: nozzle list for particles, `hasRudder`, elevator pitch/roll angles, rudder angle, engine-sound pitch and volume, afterburner volume, camera zoom, shadow, flame mesh length, `multiFlame`, `stealthy`
- **The Faucon behaves exactly as in V1.** Every V1 constant became a builder default. The order of the random calls is the same. The afterburner sound height (`nozzleY`) is 1.0, as before.
  - The only visible Faucon change is the new HUD title line.
  - The bug fixes are kept: the bank uses its own yaw sample, and `tickVisuals` runs after `super.tick()`.

**Shared behaviour (all jets):**
- Mouse arcade mode by default; V switches to keyboard mode.
- Speed-squared lift and stall with nose drop.
- Automatic gear with hysteresis, canopy, bank-to-turn, and the `fireWeapon` bounds check.
- Remote players see control surfaces driven by the actual rotation rates.
- Heat smoke comes out of every nozzle.
- Twin-engine jets split the afterburner flame-particle budget between their nozzles.

**Afterburner (optional per type):**
- Without one, `setAfterburner()` forces false, `isAfterburnerActive()` is always false, the client never sends the message and the HUD hides the line.
- Server check for the message: the sender is alive, rides a `JetEntity` that is not removed and is its controlling passenger. The value is applied only if it changes.

**Stealth:** `JetEntity.isStealthy()` returns `TYPE.stealthy`. Only the Corbeau is stealthy.
- `Stealthy.LOCK_TIME_FACTOR` is 2.0.
- Helpers: `Stealthy.appliesTo(entity)` checks the entity or its root vehicle; `Stealthy.lockTimeFactor(entity)` returns 2 or 1.

**Renderer:**
- One class, `JetRenderer(ctx, JetType)`, loads model `skyforce:<id>`. Hooks: `gear_front/left/right`, `elevator_left/right`, `rudder`, `canopy`, `afterburner`, `nozzle_glow`.
- A group missing from a model is never hooked, and a missing `.bbmodel` simply draws nothing (checked in IA's `VehicleEntityRenderer`).
- For `multiFlame` jets (Gerfaut) the afterburner group is not scaled in X, so its two flames do not drift toward the pivot.
- Registered for all four entity types.

**HUD** (overlay id still `faucon_hud`):
- Shown for any jet.
- First line: the jet name from `entity.skyforce.<id>`, with a thin rule under it.
- Then: speed, altitude above ground, MSL altitude, throttle, afterburner (only if the jet has one), gear, mode, and "FURTIF" (only on stealthy jets).
- Stall warning.

**Engine loop:** one loop per jet. Pitch and volume are multiplied by `soundPitch` / `soundVolume`: Gerfaut 0.92 / 1.0, Marteau 1.12 / 0.85, Corbeau 0.8 / 0.6.

**Tuning:** a tick-by-tick simulation of IA's pipeline reproduces the V1 Faucon report exactly (37 blocks, 22 with afterburner, lift-off 1.0 b/t). In game, the Faucon took about 60 blocks, so real rolls are about 1.6 times the simulated ones.

| Jet | Level | Afterburner | Speed cap | Stall | Simulated roll | Durability | Notes |
|---|---|---|---|---|---|---|---|
| Gerfaut | 3.2 b/t, 230 km/h | 5.5 b/t, 396 km/h | 7.5 | 1.1 | 37 blocks, 22 with afterburner | 3.0 | engineSpeed 0.0256, yaw 3.2, pitch 3.6, rollFactor 65, bank smoothing 0.3 (fast roll), nozzles (±0.5, 1.0, −4.1) |
| Marteau | 2.0 b/t, 144 km/h | none | 4.5 | 0.72 | about 15 blocks (in game about 25) | 7.5 (3× Faucon) | friction 0.008, engineSpeed 0.0279, acceleration 1.25, gentle stall, nozzles (±0.9, 1.7, −2.8) |
| Corbeau | 2.4 b/t, 173 km/h | none | 5.0 | 0.92 | about 38 blocks | 3.5 | no rudder, elevons 16°/16°, lazy roll 0.15, quiet, nozzles (±0.8, 0.8, −2.4) |

**Aircraft JSONs:**
- Slot order, the same for all three:
  - indices 0–4: weapons, GUI (50,24), (72,24), (50,46), (72,46), (50,68)
  - index 5: upgrade (72,68)
  - index 6: upgrade (17,88)
  - index 7: booster (17,66)
  - index 8: boiler (17,40)
  - indices 9–17: inventory 3×3 at (98,18)
- The boiler is the last non-inventory slot, so slots 0–7 (all weapons) sync.
- A script checked the frames against IA's SlotRenderer sizes: no overlap for faucon, gerfaut, marteau or corbeau. The container is 106 px high.
- Each of the 5 mounts has non-empty FRONT, ROTATING and DROP lists. The primary type uses the contract points; the other types fall back to nearby positions.
- Seats: Gerfaut (0, 0.8, 1.8), Marteau (0, 1.1, 2.0), Corbeau (0, 0.55, 1.0). The contract gives only a cockpit for the Corbeau, at (0, 0.9, 1.0), so its seat is my choice.
- Bounding boxes cover fuselage, wings, tail and nacelles. Wingtip trails are included.

**Controls (unchanged):**
- Space / Shift: throttle
- Z/S, Q/D: keyboard mode
- Mouse: arcade mode
- V: switch mode
- Left Ctrl held: afterburner (Gerfaut and Faucon only)
- Weapons: weapon module (left click gun, right click secondary, scroll wheel / Z to switch, G flares)

## (4) New lang keys
{"entity.skyforce.gerfaut":["Chasseur lourd Gerfaut","Gerfaut heavy fighter"],"entity.skyforce.marteau":["Avion d'attaque Marteau","Marteau attack jet"],"entity.skyforce.corbeau":["Bombardier furtif Corbeau","Corbeau stealth bomber"],"skyforce.hud.stealth":["FURTIF","STEALTH"],"skyforce.hud.altitude_msl":["ALT. MER %s m","MSL %s m"]}

The HUD title reads `entity.skyforce.<id>`. `altitude_msl` already had a code fallback in V1 but is missing from `fr_fr.json`.

## (5) Integration requests
1. **Weapon module:** multiply the lock-on time (V1: 20 ticks) by `Stealthy.lockTimeFactor(target)`, or check `target instanceof Stealthy s && s.isStealthy()`. The Hydre's SAM lock should do the same. The interface is `com.craftostudio.skyforce.jet.Stealthy`; `JetEntity` implements it.
2. **Assets module:**
   - Use the shared group names.
   - `afterburner` (Gerfaut only) must be a root group, pivot on the nozzle plane (0, 1.0, −4.0), holding both flames. Each flame mesh should run about 1.66 blocks (26.6 px) toward −Z from the pivot. If not, tell me the length and I set `GerfautEntity.TYPE.flameModelLength`.
   - `nozzle_glow` must be a root group.
   - Corbeau: no `rudder`; the elevons are named `elevator_left/right`, hinge pivot on the leading edge.
   - Every group needs `"visibility": true`.
3. **Integrator, SkyEntities (optional, repeated from V1):** add `.updateInterval(1 or 2)` to faucon, gerfaut, marteau and corbeau. Remote jets lag at 3–5 b/t otherwise.
4. **Test datapack / spawn functions** for the new jets: weapons in Slots 0–4, upgrades 5–6, booster 7, boiler (coal) **8**, inventory 9–17.
5. No new registry objects are needed. No other module's files were touched.

## (6) In-game checks
1. **Faucon regression:** same as V1 (roll about 60 blocks, 216 / 360 km/h, gear, bank, flame, sound). The only difference is a HUD title "Chasseur Faucon" with a rule under it.
2. **Gerfaut:**
   - About 230 km/h level and 396 km/h with Ctrl. Faster bank into turns than the Faucon.
   - Two flames that stay aligned on the two nozzles.
   - Smoke and flame licks at both nozzles.
   - Deeper engine sound.
   - No "moved too quickly" on a dedicated server at 7.5 b/t.
3. **Marteau:**
   - Take-off in about 25 blocks at full throttle. About 144 km/h level.
   - Ctrl does nothing, and the HUD has no afterburner line.
   - Flies slowly without stalling; the stall warning appears below about 54 km/h.
   - Takes about 3× more hits than a Faucon.
   - Heavy gun on the nose, rockets on the wings.
   - Smoke from the two high nacelles.
4. **Corbeau:**
   - About 173 km/h. No afterburner.
   - HUD shows "FURTIF".
   - Elevons move for pitch and roll; nothing breaks without a rudder.
   - Quiet engine.
   - Enemy lock takes about 2× longer (once the weapon module has integrated it).
   - Bombs, cluster bombs and beacon drop from the belly; missiles from the wings at ±1.6.
5. **All three:**
   - The inventory screen shows 5 weapon slots in a 2×3 block plus a second upgrade slot at bottom-left, with no overlap.
   - Every slot accepts its weapon without a crash.
   - The gear retracts above about 4.5 blocks.
   - The canopy opens when the jet is empty.
   - The HUD title shows the right name.
   - A second player sees bank, surfaces, gear, flame (Gerfaut) and hears the loop.
6. **Sign conventions still to confirm on the new models:** gear fold direction, elevator/elevon direction, rudder side, canopy direction. Flip the sign in `JetRenderer` if a part is wrong; it is shared by all jets.
