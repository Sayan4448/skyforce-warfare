Weapon V2 is built and committed. `compileJava` passes (BUILD SUCCESSFUL). Nothing was run in game.

## (1) Branch and worktree
- Branch: `worktree-wf_f2747da0-270-3`
- Commit: `657a623` — "weapon V2: rocket pod, heavy gun, cluster bombs, orbital beacon; secondary groups, stealth lock time (server-timed seek), HUD"
- Worktree: `C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_f2747da0-270-3`

## (2) Files
All paths are under `C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_f2747da0-270-3\src\main\java\com\craftostudio\skyforce\`.

**New, weapon module:**
- `weapon\WeaponGroup.java` — enum GUN / MISSILES / ROCKETS / BOMBS / CLUSTER / BEACON / FLARES, with each group's cooldown and lang key.
- `weapon\GunWeapon.java` — shared gun base, factored out of V1 `JetGun` (same token bucket and burst-sound logic).
- `weapon\HeavyGun.java`, `weapon\RocketPod.java`, `weapon\ClusterBombRack.java`, `weapon\OrbitalBeaconRack.java`
- `weapon\FallingOrdnance.java` — base for bomb, bomblet and beacon, factored out of V1 `BombEntity`.

**Stubs replaced** (public constructors unchanged): `weapon\RocketEntity.java`, `weapon\BombletEntity.java`, `weapon\BeaconEntity.java`.

**Modified:**
- `weapon\SkyWeapon.java`: new abstract `group()` and a `soundPitch()` hook.
- `weapon\JetGun.java`: now extends `GunWeapon`, same values as V1.
- `weapon\BombRack.java`: hooks `ammo()`, `canRelease()`, `onReleased()`, `createStore()`.
- `weapon\BombEntity.java`: extends `FallingOrdnance`, plus a synced cluster flag.
- `weapon\MissileLauncher.java`, `weapon\FlareLauncher.java`: `group()` only.
- `weapon\Targeting.java`: stealth checks and the server-timed seek.
- `weapon\LockTargetMessage.java`: now `(int targetId, boolean locked)`.
- `weapon\WeaponRules.java`: covers rockets, bomblets and beacons; heavy-round burst hook; new helpers `inherit()` and `gunner()`.
- `weapon\WeaponSetup.java`: registers the 4 new weapons.
- `weapon\client\BBProjectileRenderer.java`: model chosen per entity with a fallback, optional light function.
- `weapon\client\WeaponClientSetup.java`, `weapon\client\WeaponInput.java`, `weapon\client\WeaponHud.java`

**Outside my ownership:** `jet\Stealthy.java`. It was missing on my branch, so I created it as a marker interface (`public interface Stealthy {}`) as the task allowed. My code only uses `instanceof`, so the integrator can keep the jet module's version and delete mine.

## (3) Design and controls
**Controls** (any non-ground IA vehicle carrying skyforce weapons):
- **Left click:** every gun the player mans (`jet_gun` and `heavy_gun`).
- **Right click:** the selected secondary group. Groups: missiles → rockets → bombs → cluster bombs → orbital beacon, listed only when mounted.
- **Wheel / Z (next-weapon key):** switch group. Wheel up goes to the previous group. Works only with 2 or more groups.
- **G:** flares (unchanged).
- Lock-on runs only while missiles are selected.

**heavy_gun** (FRONT):
- 1 round per tick (20/s), 1 gunpowder = 30 rounds, `jet_bullet` tracer at 5.5 b/t plus vehicle speed, spread 1.4, direct damage 6.
- `cannon_burst` at pitch about 0.62, volume 2.2, at most once every 18 ticks.
- Each round bursts on impact, run from `WeaponRules.onImpact` after the PvP check lets it through:
  - explosion and smoke particles, block debris, a quiet crack about 30 % of the time;
  - splash of 3 damage within 1.6 blocks on mobs and vehicles, through a vanilla `Explosion` object with KEEP, so no blocks break;
  - the splash skips the shooter's own vehicle and crew, and riders of vehicles;
  - Forge `onExplosionStart` and `onExplosionDetonate` fire, so protection mods and our PvP filter apply.
- Hurt cooldown: a mob takes a round every 3 ticks instead of every 10. Players keep the vanilla cooldown.

**rocket_pod** (FRONT):
- One click starts a salvo of 6 rockets, 1 every 2 ticks from 6 tube positions; 40 ticks between salvos; 1 `skyforce:rocket` per rocket.
- The salvo continues in the weapon's server tick. Each rocket re-checks ammo and that the gunner is still this weapon's gunner.
- The first rocket uses the client's aim (checked within 20°); the rest use the mount axis at launch time.
- Several pods alternate salvos, like missiles.

**RocketEntity:**
- Launch speed 4 b/t plus vehicle speed, spread 1.2, no drag, direct damage 6.
- Explosion power = 0.7 × `missilePower` (about 2.45 by default), through `SkyExplosions`.
- Bursts in the air with no damage after 80 ticks.
- Smoke and flame trail, model spins 20°/tick.
- The nose follows position deltas on the client, not velocity: vanilla clamps each synced velocity axis to 3.9 b/t, so a rocket from a fast jet would otherwise point the wrong way.

**cluster_bomb_rack** (DROP):
- 1 `cluster_bomb` per drop, 20 ticks between drops.
- Releases a `BombEntity` in cluster mode (synced flag). It opens when the ground or water is within 12 blocks below, or 40 ticks after release, whichever comes first.
- It releases 10 bomblets with the carrier's velocity plus 0.25–0.6 b/t of sideways spread, with a pop sound.
- If it hits something before opening, the bomblets scatter upward from that point.

**BombletEntity:**
- Falls silently and ignores explosions, so blasts nearby do not push it out of the pattern.
- Explodes on contact with power = 0.4 × `bombPower` (2.0 by default).
- Gets its owner and gunner tag from the carrier (`WeaponRules.inherit`).

**orbital_beacon_rack** (DROP):
- 1 `orbital_beacon` per drop. It fires only on a fresh right-click press, so holding the key never calls a second strike.
- The 30 s recharge is the gunner's vanilla item cooldown on the rack item:
  - it is set only when a beacon really leaves the rack;
  - it is checked on the server in `canRelease`;
  - it survives taking the rack out of the slot and putting it back (a per-weapon timer would reset);
  - vanilla syncs it to the client for the HUD.
- The weapon's own client cooldown is only a 20-tick anti-double-click. A refused attempt (no ammo) therefore never blocks the rack for 30 s.

**BeaconEntity:**
- Red dust particles, light rendered full bright half of every 10 ticks, a beep every 10 ticks, `bomb_whistle` at pitch 1.35.
- Falls through entities.
- When it lands, it resolves the gunner from the server-only gunner tag among online players. If none is found, or the impact position does not tick entities (same rule as the remote), it fizzles and spawns no strike.
- Otherwise it calls `OrbitalStrikeEntity.spawn(level, pos, gunnerServerPlayer)`, so every orbital protection applies. The gunner then gets the existing `message.skyforce.orbital.locked` or `.danger` text.

**Stealth and lock timing:**
- `Targeting.lockTicks(target)` is 20 ticks, or 40 if the target or its root vehicle implements `Stealthy`.
- The client sends `LockTargetMessage(id, false)` when it starts on a new candidate (seek), then `(id, true)` once locked, then refreshes every 20 ticks.
- The server accepts a new lock only if the same player started a seek on that target at least `lockTicks − 6` ticks before. Without that check, a forged packet could lock instantly and stealth would mean nothing.
- Refreshes of an existing lock skip the seek check. Cone and line of sight are still checked as in V1.

**HUD** (bottom-right panel):
- One row per mounted secondary group, with a "> " marker on the selected one and a reload bar. The beacon row shows the remaining seconds and uses the synced item cooldown.
- Lock status, with "(STEALTH)" added on a stealthy target. The lock brackets close in over the real lock time.
- Beacon selected: blinking red "ORBITAL STRIKE ARMED" warning.
- For 5 s after a release the server confirmed: orange "BEACON AWAY".

**Renderers:**
- `SafeWeaponRenderer` (skips missing models) for `rocket_pod`, `heavy_gun`, `cluster_bomb_rack`, `orbital_beacon_rack`.
- `BBProjectileRenderer` for `rocket_projectile`, `bomblet_projectile` and `beacon_projectile`. The bomb uses `cluster_bomb_projectile` in cluster mode when that model exists, otherwise `bomb_projectile`.
- A missing model renders nothing.

**Unchanged:** the fire path (`SkyFireMessage` checks: vehicle, slot/index bounds, `SkyWeapon`, gunner), and message order (Lock = 0, Fire = 1, only the Lock payload changed). V1 bomb, missile, flare and jet gun behaviour is the same, and the bomb still samples nothing from `xo`.

## (4) New lang keys
```json
{"hud.skyforce.guns":["Canons","Guns"],
"hud.skyforce.rockets":["Roquettes","Rockets"],
"hud.skyforce.cluster_bombs":["Sous-munitions","Cluster bombs"],
"hud.skyforce.orbital_beacon":["Balise orbitale","Orbital beacon"],
"hud.skyforce.beacon.warning":["FRAPPE ORBITALE ARMÉE : larguez loin de vous !","ORBITAL STRIKE ARMED: drop it far from you!"],
"hud.skyforce.beacon.away":["BALISE LARGUÉE : frappe à l'impact","BEACON AWAY: strike on impact"],
"hud.skyforce.lock.stealth":["(FURTIF)","(STEALTH)"],
"message.skyforce.beacon.away":["Balise orbitale larguée !","Orbital beacon away!"],
"message.skyforce.beacon.lost":["Balise perdue : frappe annulée","Beacon lost: strike cancelled"],
"item.skyforce.rocket_pod.description":["Salve de 6 roquettes non guidées. Clic droit (molette pour choisir). 1 roquette par tir.","Salvo of 6 unguided rockets. Right click (wheel to select). 1 rocket per shot."],
"item.skyforce.heavy_gun.description":["Canon rotatif lourd, 20 obus/s, éclats explosifs. Clic gauche. 1 poudre = 30 obus.","Heavy rotary cannon, 20 rounds/s, explosive bursts. Left click. 1 gunpowder = 30 rounds."],
"item.skyforce.cluster_bomb_rack.description":["Bombe qui s'ouvre près du sol en 10 sous-munitions. Clic droit.","Bomb that opens near the ground into 10 bomblets. Right click."],
"item.skyforce.orbital_beacon_rack.description":["Largue une balise : frappe orbitale à l'impact. Recharge 30 s. Larguez loin de vous !","Drops a beacon: orbital strike where it lands. 30 s recharge. Drop it far from you!"]}
```
- `hud.skyforce.guns` is not displayed yet.
- Skip the four `.description` keys if the data module already wrote them.
- Existing keys reused: `message.skyforce.orbital.locked`, `message.skyforce.orbital.danger`, `hud.skyforce.switch_hint`.

## (5) Integration requests
1. **Jet module:**
   - `CorbeauEntity` must `implements com.craftostudio.skyforce.jet.Stealthy`. Keep the jet module's interface and delete mine if both exist.
   - Aircraft JSONs, every weapon slot with all three of ROTATING, FRONT and DROP:
     - Marteau `heavy_gun` slot: 1 FRONT mount at (0, 0.7, 3.6).
     - Rocket slot: 2 FRONT mounts at (±2.6, 0.5, 0.2); the pods alternate salvos.
     - Cluster slot: 2 DROP mounts.
     - Corbeau beacon slot: DROP at (0, 0.4, 0.0).
2. **Ground module (Hydre radar/SAM):** use `Targeting.lockTicks(target)` or `Targeting.isStealthy(target)` so radars take twice as long on stealth.
3. **Assets module:**
   - Weapon models `rocket_pod`, `heavy_gun`, `cluster_bomb_rack`, `orbital_beacon_rack` (origin = mount point).
   - Projectile models `rocket_projectile`, `bomblet_projectile`, `beacon_projectile`, plus an optional `cluster_bomb_projectile` for the dropped cluster bomb (falls back to `bomb_projectile`).
   - Nose +Z, no `lod0`/`lod1` groups in projectile models.
   - Rocket muzzles sit about (±0.1, −0.25 ± 0.12, 0.8) from the pod mount.
4. **Integrator (optional):** `rocketPower` and `bombletPower` config keys. For now they are 0.7 × `missilePower` and 0.4 × `bombPower`.
5. `LockTargetMessage` now carries `(int, boolean)`. Same channel and order; client and server must run the same build.

## (6) Exact in-game checks
1. **heavy_gun** (Marteau nose or any FRONT slot), gunpowder, hold left click:
   - about 20 tracers/s, a deep `cannon_burst` about once per second, small explosions where rounds land, no block broken, 1 gunpowder used per 30 rounds (none in creative);
   - a cow or zombie dies fast; your own plane takes no splash on low passes;
   - with `pvp=false`: no damage to another player or their vehicle.
2. **rocket_pod**, rockets in the inventory, right click with rockets selected:
   - 6 rockets in about 0.5 s with smoke trails and noses along the flight path, also from a fast jet;
   - medium explosion and crater on impact; next salvo after 2 s; 6 rockets used;
   - with 3 rockets left, the salvo stops at 3;
   - with 2 pods, they alternate.
3. **cluster_bomb_rack**:
   - dropped from about 40 blocks: the bomb opens about 12 blocks above the ground, and 10 small explosions spread over a few blocks;
   - dropped from high up: it opens after 2 s and the bomblets land spread wide;
   - nothing drops on the runway.
4. **orbital_beacon_rack**, beacon selected:
   - HUD shows the blinking red armed warning;
   - a fresh right click in flight drops a blinking red, beeping, whistling capsule; "Orbital beacon away!" and the orange HUD notice appear;
   - at impact, the strike starts there and the actionbar shows locked / impact in 3 s, or DANGER if within radius + 4;
   - holding the key does not drop another; the beacon row shows about 30 s counting down;
   - leaving and re-entering the plane, or swapping the rack out and back in, does not reset the recharge;
   - with no beacon ammo: out-of-ammo message, and the rack is not blocked for 30 s;
   - if the gunner disconnects before impact: smoke, no strike.
5. **Stealth:**
   - once Corbeau implements `Stealthy`: locking it takes about 2 s (HUD "(STEALTH)", brackets close more slowly) against about 1 s for a Faucon;
   - the missile homes once LOCK shows;
   - a normal target still locks in about 1 s, and missiles home (this checks that seek and lock timing match on a real network).
6. **Selection:**
   - with 3 or more groups, the wheel cycles both ways and Z goes forward; the "> " marker follows;
   - the hotbar does not move; the lock is cleared when you leave missiles.
7. **V1 regression:** jet gun, missiles with lock and flares, bombs and their whistle all behave as in V1.

