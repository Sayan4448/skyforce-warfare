All 4 findings were real and all 4 are fixed. `compileJava` passes (BUILD SUCCESSFUL) and the fixes are committed. Nothing was run in game.

## Branch and commit
- Branch: `worktree-wf_f2747da0-270-3`
- Commit: `cf1bfcd`, on top of `657a623`. Message: "weapon V2 fixes: early lock kept as pending (real-time seek clock), seek age bound, persisted beacon recharge tied to orbital cooldown config, non-abstract SkyWeapon.group (NONE)"
- Worktree: `C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_f2747da0-270-3`
- Files changed, all under `src\main\java\com\craftostudio\skyforce\weapon\`: `Targeting.java`, `LockTargetMessage.java`, `OrbitalBeaconRack.java`, `SkyWeapon.java`, `WeaponGroup.java`, `client\WeaponHud.java`, `client\WeaponInput.java`. Nothing outside the weapon module.

## Per finding

**1. Early lock packet dropped (LockTargetMessage / Targeting): FIXED.**
- Confirmed: `receive()` returned without storing anything when `seekDone` failed. Two causes:
  - a slow server: at 10 TPS, 20 client ticks are only 10 server ticks, under the 14 needed;
  - the seek and lock packets arriving close together after a stall.
- The client did not retry until its 20-tick refresh, so missiles fired in that window flew unguided.
- Fix: the new `Targeting.requestLock(vehicle, player, target)` replaces `setLock`, `holdsLock` and `seekDone`, which are removed. Nothing else used them.
- A lock with a matching seek is now stored at once as a pending lock. `lockedTarget` returns null for it, without removing it, until `seek.age >= lockTicks - 6`. Refreshes keep its timing.
- The seek age is the larger of server game ticks and real time (`Util.getMillis() / 50`). The client counts its lock time in real time, so a server below 20 TPS no longer delays a lock the client has earned. Both clocks are on the server, so the client cannot speed them up.

**2. Seek had no age limit (Targeting): FIXED.**
- Confirmed: `seekDone` had no upper bound, so a seek sent once could be used for a lock at any later time.
- Fix: a new lock only counts if its seek is at most `lockTicks + SEEK_MAX_LAG` (30) ticks old, measured by the slower clock so a paused or lagging server does not expire a fair seek.
- With no matching seek, or one that is too old, the server starts a new seek timer from that request. The client's next refresh, 20 ticks later, then creates a pending lock that counts after the normal lock time. A pre-seek gives no advantage, and a legitimate client that lagged recovers on its own.
- Not done: the optional server-side cone check while a seek is pending. Server rotation lags behind the pilot, so this risks dropping fair seeks. A forged client still only needs the target inside the loose 35° cone at both ends of a window of about 1.7 to 3.5 s, where a legitimate client must hold it inside 12° the whole time.

**3. Beacon recharge was a vanilla item cooldown (OrbitalBeaconRack): FIXED.**
- Confirmed: vanilla item cooldowns are not saved and not copied on respawn, and the 600 was hard-coded.
- Fix:
  - The last release time is stored in the player's persisted data, under the `PlayerPersisted` tag (`Player.PERSISTED_NBT_TAG`), key `skyforce:beacon_released`. It uses the overworld game time, which every dimension shares. Forge saves this tag and copies it on respawn.
  - `canRelease` checks the time left. A release time later than the current game time (data from another world) counts as ready.
  - The length is `rechargeTicks() = max(600, orbitalCooldownTicks)`, so an admin who raises the remote's cooldown also slows the beacon. I did not add a new config key because the config class is outside the weapon module.
  - The item cooldown is kept only as the client and HUD mirror. When the server refuses a release, it re-sends the time left and shows the existing message `message.skyforce.orbital.cooldown` ("Satellite recharging: %s s").
  - A nested `OrbitalBeaconRack.RechargeSync` class (Forge event bus) re-sends the time left on login, respawn and dimension change, because the client loses item cooldowns in each case.
  - The HUD now uses `rechargeTicks()` instead of the constant.

**4. Abstract `SkyWeapon.group()` (SkyWeapon / WeaponGroup): FIXED.**
- `group()` is no longer abstract. It returns a new `WeaponGroup.NONE` by default: not a secondary, cooldown 0, lang key `hud.skyforce.none` (an existing key). NONE is added last, so the other groups keep their positions.
- `WeaponInput.collect` skips NONE, so a weapon without a group is never fired by the air input handler and does not activate the weapon HUD.
- Ground weapons need no change. A jet weapon written against the V1 API now compiles, but it must override `group()` to fire from an aircraft.

## New lang keys
None in this fix pass. The builder's list is unchanged. The beacon refusal reuses the existing `message.skyforce.orbital.cooldown` key.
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
The beacon rack description says "30 s". That is now the minimum: the recharge is longer if the server raises `orbitalCooldownTicks`.

## Remaining risks
- After a relog, respawn or dimension change in the middle of a recharge, the HUD bar is right, but the "N s" label overestimates the time left until the recharge ends. The client receives only the time left, while the HUD multiplies by the full recharge. This is cosmetic.
- Integrators: a `SkyWeapon` subclass with no `group()` override is silently never fired from an air vehicle.
- If the game is paused in singleplayer during a seek, the next lock may count about 1 s after the client shows LOCK (a new seek timer starts on resume).
- The orbital remote item still has the vanilla relog weakness. It is in the orbital module and was not touched.
- The beacon recharge is the same in creative (at least 600 ticks), as before.

## In-game checks (in addition to the builder's list)
1. **Lock timing:**
   - a normal target locks in about 1 s and a stealth target in about 2 s; the first missile fired right after LOCK homes;
   - with the server slowed below 14 TPS (for example during a large orbital strike), a missile fired just after LOCK still homes;
   - a stealth target still takes about 2 s to lock.
2. **Beacon recharge:**
   - drop a beacon, then disconnect and reconnect: on rejoin the HUD shows the beacon recharging;
   - right-click with the client mirror lost: the server refuses with "Satellite recharging: N s" and no beacon drops;
   - die and respawn mid-recharge: still recharging;
   - change dimension mid-recharge: still recharging;
   - set `orbitalCooldownTicks=1200`: the beacon recharge becomes 60 s; with 0 it stays 30 s.
3. **Regression:**
   - the jet gun, missiles, rockets, bombs, cluster bombs, flares and wheel switching behave as before;
   - the HUD shows no extra row.

