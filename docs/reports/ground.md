The ground module is finished and committed. `compileJava` passes (BUILD SUCCESSFUL). Nothing was run in game, so every visual and gameplay item in section 6 still needs an in-game check.

## 1. Branch and worktree
- Branch: `worktree-wf_918910f3-3e5-2`
- Commit: `ce84989` ("ground: Rhino tank (360 turret, cannon + coax MG, recoil, tracks, HUD), Mule jeep, shells, terrain tilt, engine loops, vehicle JSONs")
- Worktree: `C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_918910f3-3e5-2`

## 2. Files
Under `src/main/java/com/craftostudio/skyforce/ground/`:
- **Replaced stubs** (public constructors unchanged): `GroundVehicleEntity.java`, `RhinoEntity.java`, `MuleEntity.java`, `ShellEntity.java`
- **New common files:** `TankCannon.java`, `CoaxGun.java`, `GroundFireMessage.java`, `GroundSetup.java`
- **New client files** in `client/`: `GroundClientSetup.java`, `GroundClientEvents.java`, `RhinoRenderer.java`, `MuleRenderer.java`, `ShellRenderer.java`, `GroundEngineSound.java`, `RhinoHud.java`

Data files:
- `src/main/resources/data/skyforce/aircraft/rhino.json`
- `src/main/resources/data/skyforce/aircraft/mule.json`

## 3. Design and controls

**GroundVehicleEntity (shared base, extends EngineVehicle)**
- **Driving:** Z/S drive forward and back (reverse at half power), Q/D steer with a little smoothing.
- **Engine:** it starts by itself when a player takes the driver seat. Without fuel it does nothing; this only matters for the tank, which has a boiler.
- **Physics:** pushes only while on the ground, climbs 1 block, normal IA gravity, sideways grip. It never flies, because the push is horizontal only.
- **Hull tilt:** the hull leans with the ground on slopes (up to ±25°, smoothed). It measures the ground height at the front, back, left and right.
  - Every client computes the same tilt from the same blocks, so other players see it too (IA does not sync roll).
  - Driving physics ignore the tilt; seats and gun barrels follow it.
- **Bump damage:** IA counts small bumps (slabs, short drops, walls) as crash damage. I soften it: the first 12 points are ignored and the rest is halved, so normal driving does not wreck the vehicle but a real crash still hurts.
- **Network safety:** IA's own fire packet trusts the client and would crash on a slot number that does not exist. Those packets are now ignored.
- **Engine sound:** IA's one-shot engine sound is replaced by our own loop (see client side below).
- **Kill credit:** shells and bullets are owned by the gunner so kills count. A creative-mode gunner is the exception: IA deletes any vehicle a creative player hits, so their shots are owned by the tank instead.

**Rhino (tank)**
- **Driving:** turns on the spot (2.5°/tick, even when stopped). Top speed is about 0.39 blocks/tick.
- **Turret:**
  - Follows where the player looks, all the way round, turning at up to 6°/tick.
  - Barrel elevation is −10° to +20°.
  - The aim is worked out relative to the hull, so it stays correct on slopes. I checked this math with 2000 random hull and view angles.
  - IA normally limits how far a rider can turn their view (±105°); that limit is removed for the tank. The camera does not swing when the hull turns.
  - The seat swings around with the turret hatch.
  - Every client computes the turret from the gunner's view, so no extra packet is needed.
- **LEFT CLICK = main cannon:**
  - 60-tick reload, uses 1 `skyforce:tank_shell` from the tank inventory per shot, free in creative.
  - The client sends our own message on the `skyforce_ground:main` channel. The server checks that the sender is the gunner, the reload, the ammo, and takes the aim direction from the turret, never from the client.
  - Other players see the shot: the server sends a "cannon fired" entity event (id 90) to everyone tracking the tank. It shows barrel recoil (0.4 blocks), a flash, flames, a smoke cone and a dust ring.
  - IA's small muzzle smoke and the `tank_cannon` sound also reach other players.
- **RIGHT CLICK = coaxial machine gun:**
  - My choice: it uses gunpowder, like IA's rotary cannon. 1 gunpowder gives 25 rounds, free in creative. One round every 3 ticks.
  - IA bullets, speed 4, slight spread.
  - The `machine_gun` sound is a 1-second burst, so it replays every 6 rounds and restarts when a new burst begins.
  - A 10-tick delay after getting in stops the right click that mounted the tank from firing.
- **Click blocking:** while driving any of our vehicles, or manning the tank, clicks never break blocks, hit or use items. The swing is suppressed too. Middle click (pick block) still works. A jeep passenger keeps normal clicks.
- **Ammo counts** are sent to clients every 10 ticks for the HUD.

**ShellEntity**
- Speed 3 blocks/tick, gravity 0.015/tick (about 1.3 blocks of drop at 40 blocks), no air drag.
- Smoke trail on clients, removed after 200 ticks.
- Direct hit does 15 damage, then explodes through `SkyExplosions` with `SHELL_POWER`.

**Mule (jeep)**
- Top speed about 1 block/tick. Steering grows with speed (no turning in place, reversed when backing up).
- Grip 0.6, so it drifts a little.
- 2 seats (driver + passenger), no fuel.
- Front wheels turn by up to 30°. The driver sees their own steering; other players get it from how fast the jeep turns.
- Wheels spin from the distance actually driven.

**Client side**
- **RhinoRenderer:** `turret` turns, `barrel` tilts and recoils, `mg` tilts with the barrel. It shows only one of `track_0`..`track_3`, changing every 0.25 blocks driven (pivoting also rolls the tracks). The tracks keep the damage tint.
- **MuleRenderer:** `steer_fl`/`steer_fr` turn, `wheel_*` spin.
- **ShellRenderer:** draws the `skyforce:shell_projectile` model pointed along the flight path. If the model is missing it draws nothing instead of crashing.
- **Engine loops** (`tank_engine` / `car_engine`): pitch and volume rise with speed.
  - Both sounds are set to streaming in `sounds.json`, and Minecraft only has about 8 streaming channels.
  - So a loop only exists while the engine runs within 32 blocks of the player. It stops when the vehicle is far, the engine is off, or the vehicle is gone.
- **Tank HUD** (bottom-left, `skyforce:rhino_hud`): reload bar ("Canon prêt" / reloading), shells and rounds ("∞" in creative), a small hull drawing with a turret pointer and the angle, and a controls reminder line.
- Driving keys are IA's mirror of the vanilla movement keys. Shift does not dismount (IA already blocks it); R gets out.

## 4. New lang keys
```json
{"hud.skyforce.rhino.ready": ["Canon prêt", "Cannon ready"],
 "hud.skyforce.rhino.reloading": ["Rechargement…", "Reloading…"],
 "hud.skyforce.rhino.ammo": ["Obus : %s  •  Balles : %s", "Shells: %s  •  Rounds: %s"],
 "hud.skyforce.rhino.turret": ["Tourelle : %s°", "Turret: %s°"],
 "hud.skyforce.rhino.controls": ["Clic G : canon  |  Clic D : mitrailleuse", "LMB: cannon  |  RMB: machine gun"]}
```
IA's own "out of ammo" message (`immersive_aircraft.out_of_ammo`) is reused.

## 5. Registry and integration requests
- No new registry objects. I used `SkyEntities.RHINO`/`MULE`/`TANK_SHELL`, `SkyItems.RHINO`/`MULE`/`TANK_SHELL`, `SkySounds` and `SkyConfig.SHELL_POWER`.
- **Network channel:** I use my own channel, `skyforce_ground:main`, not `skyforce:main`. Message numbers on a shared channel depend on the order each module registers, so my own channel avoids that risk.
- **Assets agent:** the code needs these model names:
  - Models: `skyforce:rhino`, `skyforce:mule`, `skyforce:shell_projectile`.
  - Rhino groups: `turret`, `barrel`, `mg`, and root groups `track_0`..`track_3`.
  - Mule groups: `steer_fl` (containing `wheel_fl`), `steer_fr` (containing `wheel_fr`), `wheel_rl`, `wheel_rr`.
  - `shell_projectile` must not contain a group named `lod0` or `lod1`. The shell renderer passes no vehicle to IA's model renderer, and those two names are the only case where that crashes.
- **Data agent:** recipes and the lang keys above.
- **Weapon agent:** I only handle my own vehicles (`GroundVehicleEntity` / `RhinoEntity`) in the click events.
- **Vehicle JSONs:** both have `weaponMounts: []`, so IA's right-click weapon firing does nothing on these vehicles.
  - Rhino: 2 upgrade slots, 1 boiler, 4×3 storage, one seat at (0.4, 1.55, −0.6).
  - Mule: 2 upgrade slots, 1 dye slot (no visual effect), 3×2 storage, seats (±0.45, 0.55, 0).

## 6. Risks and what to check in game
1. **Tank, flat ground:** Z/S/Q/D drive it. It should turn in place, feel heavy (about 0.39 blocks/tick) and climb a 1-block step.
   - Expected: tracks visibly cycle frames, hull stays level, engine loop rises in pitch.
   - Check the track-frame direction looks right going forward vs backward.
2. **Turret:** turn the view in a full circle.
   - Expected: the turret follows smoothly with a slight lag, the barrel tilts −10..+20°, and the player rides round with the hatch.
   - Check the turn and tilt directions match the model (signs follow IA's Warship code). The model pivots must match contract §4 (turret (0,1.35,−0.2), barrel (0,1.75,0.7), mg (−0.5,2.05,−0.5)), or shots will not leave the visible barrel tip.
3. **Cannon:** left click with shells in the inventory.
   - Expected: one shell, a slight arc, an explosion on impact, recoil, flash and smoke, the reload bar fills over 3 s, and no block is broken in front of you.
   - With no shells: IA's out-of-ammo message. In creative: no ammo used.
   - Watch that the flash particle is not too large, and that the creative tank's shells do not delete other vehicles (they should explode normally).
4. **Machine gun:** right click held with gunpowder.
   - Expected: a stream of bullets from the roof gun and a sound pulse about every 0.9 s.
   - Check the sound rhythm, since I could not hear the file.
5. **Multiplayer, second player watching:** they should see turret movement, recoil and flash, hull tilt on slopes, rolling tracks, the jeep's steering wheels, and hear the engines.
6. **Slopes and stairs:** the hull should tilt smoothly. Against a 2-block wall the hull pitches up about 14°, which is a known limit of the ground sampling. Check it is not jittery on staircases.
7. **Jeep:** speed about 1 block/tick, light drift in turns, no turning while stopped, front wheels turn, wheels spin, a passenger can sit and use items, no fuel needed.
   - Check that hitting a wall at full speed does about 20% damage and that bumps do little.
8. **Engine sound channels:** park more than 8 tanks nearby with engines running. Only nearby ones should be heard, and music should still play.
9. **HUD:** shows only in the tank, bottom-left, and should not overlap IA's engine gauge or hearts. Check the "∞" sign renders.
10. **Remaining risks:**
    - Shells can hit and damage your own tank if fired point-blank into a wall.
    - Tuning numbers (speeds, grip, damage, reload) are calculated, not tested in game.

Skipped: two-crew tank (the contract has one seat), jeep dye tint, handbrake drift.