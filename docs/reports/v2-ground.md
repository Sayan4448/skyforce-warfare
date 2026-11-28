I built the Hydre and the Taureau and moved the Rhino onto a new shared turret base. `compileJava` passes and the work is committed (ac05291). Nothing was run in game.

## 1. Branch and worktree
- Branch: `worktree-wf_f2747da0-270-2`
- Worktree: `C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_f2747da0-270-2`

## 2. Files
All under `C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_f2747da0-270-2\src\main\`.

**New, in `java/com/craftostudio/skyforce/ground/`:**
- `TurretVehicleEntity.java`: the shared base (turret aim, mounts, seats, ammo sync, muzzle effects).
- `BuiltInGun.java`: base for built-in guns (IA fire paths do nothing, server checks rate and ammo, long-range sound helper).
- `FlakGun.java`, `SamLauncher.java`, `Howitzer.java`, `ShellRules.java`.

**New, in `ground/client/`:** `TurretVehicleRenderer.java`, `HydreRenderer.java`, `TaureauRenderer.java`, `TurretHud.java` (replaces `RhinoHud.java`, which is deleted).

**Rewritten stubs (public constructors unchanged):** `HydreEntity.java`, `TaureauEntity.java`, `ArtilleryShellEntity.java`.

**Refactored, Rhino behaviour unchanged:**
- `RhinoEntity`, `TankCannon` and `CoaxGun` now sit on the shared bases.
- `ShellEntity` gained overridable gravity, lifetime, power and trail, and remembers its gunner.
- `GroundVehicleEntity` gained engine-loop settings.
- `GroundFireMessage` now accepts any turret vehicle.
- `RhinoRenderer`, `GroundClientEvents`, `GroundClientSetup` and `GroundEngineSound` were updated to match.

**Data:** `resources/data/skyforce/aircraft/hydre.json` and `taureau.json`. Slots are the same as the Rhino: upgrades 0–1, boiler 2, inventory 3–14.

## 3. Design and controls
Both vehicles drive like the Rhino: ZQSD, turn on the spot, fuel in the boiler. The turret follows the mouse all the way round, and R gets out.

**Hydre** (about 0.41 blocks/tick, elevation −5..+85°, turret 8°/tick)
- **Left click, twin autocannon:** the two barrels fire in turn, 10 rounds/s, using `skyforce:jet_bullet` at speed 5.
  - Gunpowder: 1 = 25 rounds per barrel.
  - The server tracks its own rounds. When a round's last move passes within 3.5 blocks (plus half the target's width) of an air target, it bursts: 6 damage in a 3-block radius, no blocks broken, same PvP rules as weapon `WeaponRules`.
  - Rounds only arm after 3 ticks, so they never burst on top of the Hydre.
- **Right click, ground-to-air missile:** fired from the left and right rails in turn, one every 30 ticks, 1 `skyforce:missile` each, using `weapon.MissileEntity`.
  - It homes on the target only once the lock is complete; otherwise it flies straight.
- **Lock:** worked out on the server only, so no client message can choose the target.
  - Targets are airborne IA aircraft, players gliding on an elytra, and hostile flyers (phantom, ghast, blaze, vex, wither, ender dragon). `Targeting.isTargetable` (PvP and teams) and line of sight are required.
  - The cone is 12° in front of the guns, out to 160 blocks.
  - The lock takes 20 ticks, or 40 on a Corbeau.
  - Once locked, the cone widens to 24°, and a lost target is kept for 10 ticks.
  - Target and progress are synced for the HUD.
- **Sounds:** a seeker tick while locking, then a steady lock tone.
- **Radar:** spins while someone is aboard with the engine running.
- **HUD:** brackets around the target close in while locking, then turn red with "VERROUILLÉ" and the distance. A side panel shows missile reload, rounds and missiles, lock state, turret and elevation.

**Taureau** (about 0.30 blocks/tick, elevation 0..+60°, slow heavy turret)
- **Left click, howitzer:** 1 `skyforce:artillery_shell` per shot, 100-tick reload.
  - Muzzle speed 2.5, gravity 0.032, no drag: about 200 blocks at 45° on flat ground, 5.7 s of flight.
  - Explosion power is `shellPower × 2` (6 by default), capped at 12, through `SkyExplosions`, so the block-breaking setting applies.
  - Long smoke trail that stays visible from far away.
  - On the way down, the server plans a whistle that follows the shell and ends at the impact, heard within 64 blocks.
- **Long shots:** shells beyond the server's simulation distance stop being ticked. The Taureau notices this and finishes the flight at once (explosion at the predicted impact). Chunks that are not loaded are never loaded for this; the shell is just dropped.
- **Right click held:** zoom to 0.3× the field of view, client only, with a fine crosshair.
- **HUD:** reload bar, shell count, turret and elevation, predicted range and flight time.
  - The client runs the exact same flight step as the real shell.
  - Beyond the loaded terrain the range is shown as an estimate "≈" in orange.
  - A red diamond marks the predicted impact in the world.

**Shared and safety**
- `GroundFireMessage` sends only "left or right click". The server checks the sender is alive, is the gunner of that vehicle, and that the vehicle still exists.
- Each gun checks its own rate (rapid-fire guns get one tick of slack) and its ammo. Aim always comes from the server's turret state.
- Forged IA fire packets do nothing.

**Changes affecting the Rhino:**
- New `ShellRules`: tank and artillery shells now follow PvP and team rules, like weapon `WeaponRules` does for its projectiles. With PvP on, nothing changes. With PvP off, Rhino shells no longer hurt protected players or their vehicles.
- The overlay id is now `turret_hud` (was `rhino_hud`).

## 4. New lang keys
```json
{"hud.skyforce.hydre.sam_ready": ["Missile prêt", "Missile ready"],
 "hud.skyforce.hydre.ammo": ["Obus : %s  •  Missiles : %s", "Rounds: %s  •  Missiles: %s"],
 "hud.skyforce.hydre.controls": ["Clic G : canons  |  Clic D : missile sol-air", "LMB: autocannons  |  RMB: SAM missile"],
 "hud.skyforce.turret.elevation": ["Hausse : %s°", "Elevation: %s°"],
 "hud.skyforce.taureau.ready": ["Obusier prêt", "Howitzer ready"],
 "hud.skyforce.taureau.ammo": ["Obus d'artillerie : %s", "Artillery shells: %s"],
 "hud.skyforce.taureau.range": ["Portée : %s m", "Range: %s m"],
 "hud.skyforce.taureau.range_estimate": ["Portée : ≈ %s m", "Range: ≈ %s m"],
 "hud.skyforce.taureau.range_none": ["Portée : —", "Range: —"],
 "hud.skyforce.taureau.flight": ["Vol : %s s", "Flight: %s s"],
 "hud.skyforce.taureau.controls": ["Clic G : tirer  |  Clic D maintenu : zoom", "LMB: fire  |  Hold RMB: zoom"]}
```
Existing keys reused: `hud.skyforce.rhino.reloading`, `hud.skyforce.rhino.turret`, `hud.skyforce.lock.locked/locking/search`, `immersive_aircraft.out_of_ammo`.

Suggested item descriptions for the data module:
- `item.skyforce.hydre.description`
  - FR: "Char anti-aérien. ZQSD : rouler · Souris : tourelle · Clic gauche : canons (poudre) · Clic droit : missile sol-air (verrouillage auto)."
  - EN: "Anti-aircraft tank. WASD: drive · Mouse: turret · LMB: autocannons (gunpowder) · RMB: SAM missile (auto lock)."
- `item.skyforce.taureau.description`
  - FR: "Artillerie automotrice. Clic gauche : obus d'artillerie · Clic droit maintenu : zoom · Le HUD indique la portée."
  - EN: "Self-propelled artillery. LMB: artillery shell · Hold RMB: zoom · The HUD shows the range."

## 5. Integration requests
- **Assets (exact group names the code uses):**
  - `skyforce:hydre`: `turret` containing `guns` and `radar`, plus root `track_0`..`track_3`.
  - `skyforce:taureau`: `turret` containing `barrel`, plus root `track_0`..`track_3`.
  - `skyforce:artillery_shell_projectile`, nose toward +Z. It is drawn with weapon's `BBProjectileRenderer`, which draws nothing if the model is missing.
  - Pivots must match V2-CONTRACT §4, or shots and missiles will not leave the visible barrels and rails.
- **Integrator, config (optional):** add `artilleryPower` (default 6.0) so I can use it instead of `shellPower × 2`.
- **Integrator, test datapack:** coal in slot 2; gunpowder, missiles or artillery shells from slot 3.
- **Jet module:** stealth is detected with `instanceof CorbeauEntity`. If you add a stealth API, tell me and I will switch to it.
- **Data module:** recipes, the lang keys above, and the descriptions.

## 6. What to check in game
1. **Rhino:** the same as V1 (cannon, coax gun, recoil, tracks, HUD, sounds).
2. **Hydre driving and aiming:** guns go up to 85° and down to −5°, and the radar spins with someone aboard.
3. **Hydre autocannon:** hold left click with gunpowder.
   - Bullets alternate between the two barrels with a small kick and flash.
   - Past a flying jet or a phantom, rounds burst near it (smoke puff plus a crack) and damage it.
   - No burst near ground targets, nor within about 12 blocks of the Hydre.
4. **Hydre lock and missiles:** put a flying aircraft in front of the guns.
   - Yellow brackets close in with a ticking sound; after about 1 s they turn red with "VERROUILLÉ", the distance, and a steady tone.
   - Right click: a missile leaves the rails left and right in turn, homes on the target, and that pilot sees "MISSILE EN APPROCHE".
   - With no lock, the missile flies straight.
   - A Corbeau takes about 2 s to lock.
   - With PvP off or the same team: no lock and no damage.
5. **Taureau range:** fire at 45° on flat ground. The impact should be about 200 m away, after about 6 s.
   - The HUD range and the red diamond should match where the shell lands.
   - Check the long smoke trail, the whistle on the way down, and a big crater (none if block breaking is off).
   - The 100-tick reload bar should fill.
6. **Taureau zoom:** hold right click to zoom in smoothly; release to zoom out. No block is broken and no item is used.
7. **Long shots on a dedicated server:** with simulation distance 10, fire at maximum range. The shell should still explode at the predicted point rather than hang in the air.
8. **Multiplayer:** a second player sees turrets, recoil and flashes, missile back-blast, radar spin, explosions, and hears the whistle.
9. **Known limit:** at high elevation while zoomed you mostly see sky, because the turret follows your view. Aim from the HUD numbers. Mouse sensitivity is not reduced while zoomed; that would need a mixin.

