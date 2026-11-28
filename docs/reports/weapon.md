The weapon module is built and committed. `compileJava` passes (BUILD SUCCESSFUL). Nothing has been tested in game, and I wrote no unit test because the MDK has no test setup.

## (1) Branch and worktree
- Branch: `worktree-wf_918910f3-3e5-3`
- Commit: `0e31e1a` — "weapon: jet gun, homing missiles with lock-on and flare decoys, bombs, flares, input, HUD, projectile renderers"
- Worktree: `C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_918910f3-3e5-3`

## (2) Files
All files are under `C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_918910f3-3e5-3\src\main\java\com\craftostudio\skyforce\weapon\`.

**Stubs replaced** (constructor signatures unchanged): `MissileEntity.java`, `BombEntity.java`, `FlareEntity.java`.

**New, common code:**
- `SkyWeapon.java` — base class for the four weapons.
- `JetGun.java`, `MissileLauncher.java`, `BombRack.java`, `FlareLauncher.java`
- `Targeting.java` — targeting rules plus the server's lock store.
- `LockTargetMessage.java` — client-to-server lock message.
- `FlightDir.java` — direction used to orient projectile models.
- `WeaponSetup.java` — mod-bus common setup.

**New, client code** (`client\`):
- `WeaponClientSetup.java` — weapon models, projectile renderers, keys X and G, HUD overlay registration.
- `WeaponInput.java` — forge-bus subscriber: controls, lock-on, cancelling vanilla clicks.
- `WeaponHud.java`
- `BBProjectileRenderer.java`

## (3) Design and controls
**When the controls are active:** the local player rides any `InventoryVehicleEntity` that is not a `GroundVehicleEntity`, and at least one skyforce weapon on it is assigned to that player (same gunner rule as IA).

**How double firing is avoided:**
- Our weapons only fire through `clientFire` when `WeaponInput` armed them this tick.
- IA's use key also calls `clientFireWeapons`, which reaches our weapons, but unarmed weapons do nothing. Armed ones are stopped by their own cooldown, because no weapon tick runs between the two calls.
- On ground vehicles our weapons keep IA's default single-key behaviour.
- IA's own weapons (rotary cannon and so on) still fire on IA's use key.

**What the server checks:** every `fire()` checks its own cooldown (2 ticks of slack), then ammo through `spentAmmo`, then the direction. A client direction more than 20° off the server's mount axis is replaced by the server's. Bombs and flares ignore the client direction entirely. The muzzle flash (`FireResponse`) goes only to players tracking the vehicle, not the whole level.

**Controls:**
- **Left click held: jet guns.**
  - Every `JetGun` the player mans fires about 10 rounds/s, using IA `BulletEntity` (5 b/t plus vehicle speed, spread 0.75, 4 damage).
  - Ammo: 1 gunpowder = 24 rounds; creative is free.
  - The server limits the rate with a small token bucket.
  - `cannon_burst` plays from the first gun of the slot, at most once every 18 ticks. IA's muzzle flash particles show.
  - Vanilla attack is always cancelled with `setSwingHand(false)`, so no block breaking.
- **Right click held: selected secondary.**
  - Works only with an empty main hand or a block in hand. Food, the orbital remote, bows and similar keep their normal use.
  - In those cases vanilla use is cancelled, so no block placing.
  - Missiles: one every 1.5 s, alternating launchers round-robin. Bombs: one every 0.5 s, also round-robin.
- **Wheel or X: switch secondary.** Only works when both missiles and bombs are fitted. The wheel event is cancelled so the hotbar doesn't move.
- **G: flares.** All flare launchers the player mans fire 2–4 `FlareEntity` each, with a 3 s cooldown. 1 flare cartridge = 1 salvo per launcher; `flare_launch` plays.

**Lock-on (client side):**
- Active while missiles are selected.
- Finds the best target: a LivingEntity or a VehicleEntity, never our own vehicle or crew. Riders are targeted through their vehicle.
- Range ≤ 160 blocks, inside a 12° cone off the nose, with line of sight.
- 20 steady ticks give LOCKED. A hi-hat tick plays every 4 ticks while acquiring, then `lock_tone` on lock.
- The client sends `LockTargetMessage(id)` and refreshes it every 20 ticks. The lock is lost after more than 10 ticks outside 24° or out of sight, and the client then sends −1.
- The server checks: the sender rides one of our vehicles and mans a missile launcher; the target is valid; it is within a loose 35° and 200 blocks.
- The server stores {target, player UUID, game time} per vehicle. When firing it re-checks that the lock is under 40 ticks old, the player is still aboard, the target is alive and within 50° and 224 blocks.

**Missile (`MissileEntity`):**
- Launches at 1.6 b/t plus vehicle speed and accelerates to 3.8 b/t.
- Flies straight for 4 ticks, then steers by lead pursuit at up to 6°/tick. Steering runs on both sides; the server is authoritative and the target id is synced.
- Explodes on impact, or when its last move passed within 2 blocks of the target, via `SkyExplosions` with `MISSILE_POWER`.
- After 8 s it bursts in the air with no damage.
- Each `FlareEntity` within 20 blocks and inside 60° ahead gets one 55% chance to steal the missile.
- Without a lock it flies straight.
- Trail: flame plus forced cloud particles, so it is visible from far away.
- On every client, the targeted IA vehicle's `EngineVehicle.mslWarning` (public int, checked in source) is held at ≥ 5. This drives IA's MSL cue.

**Bomb (`BombEntity`, ThrowableProjectile):**
- Gravity 0.05 and inherits the vehicle's speed.
- After falling more than 3 blocks it plays `bomb_whistle` as a sound attached to the bomb, so it follows the bomb on every client.
- Explodes on block or entity contact with `BOMB_POWER`; craters follow the config.
- Not allowed while the vehicle is on the ground.

**Flare (`FlareEntity`):** burns 60–80 ticks with forced flame, end-rod and smoke particles. It brakes hard (×0.93/tick), falls slowly, passes through entities and disappears on blocks.

**Rendering:**
- Weapon models use the item ids `skyforce:jet_gun`, `skyforce:missile_pod`, `skyforce:bomb_rack`, `skyforce:flare_launcher`. A missing model is skipped instead of crashing.
- Missiles and bombs use `skyforce:missile_projectile` and `skyforce:bomb_projectile` through IA's `BBModelLoader.MODELS` and `BBModelRenderer.renderModel`, oriented along the interpolated velocity. Missiles also roll 25°/tick.
- Flares are particles only (`NoopRenderer`).
- Missiles, bombs and flares are not saved with the world.

**HUD:**
- Bottom-right panel: selected secondary; missile, bomb and flare rows, each with a reload bar; lock status SEARCH / LOCKING % / LOCK; a hint for the switch key.
- Lock brackets: yellow brackets close in while acquiring; once locked they turn red, with "LOCK" above and the distance below. The box comes from projecting the target's bounding box with the camera matrices captured at `RenderLevelStageEvent.AFTER_WEATHER`.
- "MISSILE INCOMING" flashes for any pilot of an IA vehicle with `mslWarning > 0`, even without skyforce weapons.

## (4) New lang keys
```json
{"key.categories.skyforce":["SkyForce Warfare","SkyForce Warfare"],
"key.skyforce.next_weapon":["Arme secondaire suivante","Next secondary weapon"],
"key.skyforce.flares":["Leurres","Flares"],
"hud.skyforce.secondary":["Secondaire : %s","Secondary: %s"],
"hud.skyforce.missiles":["Missiles","Missiles"],
"hud.skyforce.bombs":["Bombes","Bombs"],
"hud.skyforce.none":["Aucune","None"],
"hud.skyforce.flares":["Leurres [%s]","Flares [%s]"],
"hud.skyforce.lock.search":["RECHERCHE","SEARCH"],
"hud.skyforce.lock.locking":["ACCROCHAGE %s %%","LOCKING %s%%"],
"hud.skyforce.lock.locked":["VERROUILLÉ","LOCK"],
"hud.skyforce.switch_hint":["%s / molette : changer d'arme","%s / wheel: switch weapon"],
"hud.skyforce.missile_warning":["MISSILE EN APPROCHE !","MISSILE INCOMING!"],
"item.skyforce.jet_gun.description":["Canon rapide. Clic gauche. 1 poudre = 24 obus.","Fast cannon. Left click. 1 gunpowder = 24 rounds."],
"item.skyforce.missile_pod.description":["Missiles guidés. Clic droit, verrouillage auto devant soi.","Guided missiles. Right click, auto lock-on ahead."],
"item.skyforce.bomb_rack.description":["Largue des bombes. Clic droit (molette/X pour choisir).","Drops bombs. Right click (wheel/X to select)."],
"item.skyforce.flare_launcher.description":["Leurres anti-missiles. Touche G.","Anti-missile flares. Key G."]}
```
Skip the four `.description` keys if the data module already has them.

## (5) Requests for other modules
- **Jet module, `faucon.json`:**
  - Put two FRONT mounts on the missile slot at (±1.9, 0.75, −0.6) so the launchers alternate.
  - Gun slot: FRONT at (−0.45, 0.95, 2.6).
  - Bomb slot: DROP at (0, 0.45, −0.2).
  - Flare slot: DROP near the tail.
  - Every weapon slot needs all three of ROTATING, FRONT and DROP.
  - Avoid cancelling the vanilla attack/use in a way that conflicts with ours (cancelling twice is harmless).
  - If you hide IA's overlay, IA's MSL beep may stop. Our HUD still shows the text warning.
- **Assets module:** none of the six models (`jet_gun`, `missile_pod`, `bomb_rack`, `flare_launcher`, `missile_projectile`, `bomb_projectile`) may use `lod0`/`lod1` groups. The projectile renderer passes a null entity, and IA reads those groups from a vehicle.
- **Optional new registry object:** `skyforce:jet_bullet`, `EntityType<BulletEntity>`, built `EntityType.Builder.<BulletEntity>of(BulletEntity::new, MISC).sized(0.25f,0.25f).clientTrackingRange(10).updateInterval(2).fireImmune()`. IA's `BULLET` syncs only every 10 ticks, and the motion packet caps each axis at 3.9, so tracers from a 3 b/t jet look slow and jumpy on clients. Hits are server-side and correct.
- **Network:** `LockTargetMessage` uses the `skyforce:main` channel, whose message ids depend on registration order. Every module must register its messages in common setup, never in a client-only class.

## (6) Risks and in-game checks
1. **Guns:** fly a Faucon with `jet_gun` and gunpowder, hold left click.
   - Expected: about 10 tracers/s with a muzzle flash; `cannon_burst` once per second; no arm swing; no block broken when aiming at the ground; gunpowder goes down by 1 per 24 rounds (none used in creative).
   - Also check that right click with an empty hand on an IA biplane with a rotary cannon still fires the cannon.
2. **Lock and missiles:** missiles selected, a cow or another vehicle ahead within 160 blocks.
   - Expected: yellow brackets closing in plus ticking for about 1 s, then red LOCK, distance and `lock_tone`.
   - Right click: a missile leaves every 1.5 s, alternating pods, with a smoke and flame trail, and curves onto the target. Explosion on hit or near miss.
   - Without a lock it flies straight and bursts after 8 s.
   - Second player in an IA plane being chased: "MISSILE INCOMING" flashes and IA's MSL cue lights.
3. **Flares:** the chased player presses G.
   - Expected: 2–4 bright flares fall behind the plane. Most missiles (about 55% per flare) turn toward a flare and blow up there. G is ignored for 3 s after a salvo.
4. **Bombs:** X or the wheel switches to bombs (the hotbar does not change), right click in level flight.
   - Expected: a bomb drops every 0.5 s, keeps the plane's forward speed with its nose following the arc, whistles after 3 blocks, makes a crater (if `explosionsBreakBlocks`), and nothing drops while landed.
5. **Visual risks:**
   - Check the models' nose sign and size; they must point along +Z.
   - Check that the lock box lines up with the target in first and third person, and with camera roll.
   - The vanilla trail puts a bubble half a block above the missile; I used `BUBBLE` so it should be invisible, but check.
6. **Gameplay tuning:** at missile 3.8 b/t vs jet about 3 b/t, the missile closes slowly on a jet in a tail chase; tune `MAX_SPEED`/`TURN_RATE` in `MissileEntity`. Direct-hit damage on IA vehicles is not tested.
7. **Known limits:** ammo cannot be shown in the HUD because the vehicle's ammo slots and the server's ammo counter never reach the client. `fire()` cannot check which passenger sent the fire packet, since IA doesn't pass the sender.