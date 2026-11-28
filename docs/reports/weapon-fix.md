All six findings were real and are fixed, and integration tasks 1–3 are done. `compileJava` passes (BUILD SUCCESSFUL). Nothing was run in game.

- Branch: `worktree-wf_c2b12bed-79c-9`
- Commit: `bf8c63f`
- Worktree: `C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_c2b12bed-79c-9`

## Findings
1. **WeaponInput timers survive a world change — FIXED.**
   - `reset()` now sets `lastMissile`, `lastBomb` and `lastFlares` back to `Long.MIN_VALUE / 2`.
   - A new `elapsed(now, last, cd)` treats `now < last` as ready, and `groupCooldown` returns 0 in that case, so the HUD bars no longer stick.
2. **Projectiles bypass PvP and team rules — FIXED.** javap confirmed the claim: `ServerPlayer.hurt` only calls `canHarmPlayer` when the source entity is a Player, or an AbstractArrow with a Player owner. `Explosion.getIndirectSourceEntity` only returns a LivingEntity.
   - New `weapon/WeaponRules.java`:
     - Projectile owner = the gunner, so vanilla PvP and team checks apply and kills are credited.
     - A creative gunner is replaced by the vehicle as owner. This avoids IA deleting every vehicle hit by a creative player.
     - Every projectile also stores its gunner's UUID in `getPersistentData`.
   - Two FORGE-bus hooks, server side only, apply to missiles, bombs and `jet_bullet`:
     - `ProjectileImpactEvent`: sets `SKIP_ENTITY`, so a projectile flies through a protected target.
     - `ExplosionEvent.Detonate`: removes protected entities from `getAffectedEntities()`.
   - Protected means a Player the gunner may not harm (`gunner.canHarmPlayer`), or a VehicleEntity carrying one. If the gunner cannot be found (offline), players count as protected (fail closed). A gunner can still damage himself and his own aircraft.
   - `Targeting.isTargetable(vehicle, e, shooter)` uses the same rule:
     - Server: PvP setting and teams.
     - Client: teams only, because the PvP setting is not sent to clients.
3. **Lead pursuit is zero on the server — FIXED.** `MissileEntity` now measures the target's velocity from its own sample of the target centre each tick, smoothed (lerp 0.5), reset when the target changes and when a jump is larger than 8 blocks/tick. Client and server use the same code. It no longer uses `xo`.
4. **Key X clashes with vanilla's Load Hotbar Activator — FIXED.** javap confirmed `key.loadToolbarActivator` is bound to 88. The default is now `GLFW_KEY_Z`, as ADDON-GUIDE §9.3 suggests. It is free in vanilla and IA, and AZERTY keyboards show it as "W". The HUD hint reads the live key name.
5. **`jet_bullet` has no renderer and is unused — FIXED.**
   - `JetGun` spawns `SkyEntities.JET_BULLET`.
   - IA's `BulletEntityRenderer::new` is registered for it; I checked the class and constructor with javap.
6. **No line-of-sight check on the server lock — FIXED.**
   - `LockTargetMessage` now also requires `Targeting.hasLineOfSight`.
   - `lockedTarget` now requires the firing gunner's own lock, and the target in sight now or within the last 20 ticks.

## Integration tasks
1. **Secure fire path.**
   - New `SkyFireMessage(vehicleId, slot, index, dir)`. I added `vehicleId` to the signature in the task so `vehicle == sender.getVehicle()` is a real check.
   - It is registered on `skyforce:main` in `WeaponSetup`, the only place that registers weapon messages, in this fixed order: LockTargetMessage = 0, SkyFireMessage = 1.
   - The server handler checks, in order:
     - the sender is an alive ServerPlayer;
     - `sender.getVehicle()` is an InventoryVehicleEntity with that id and is not removed;
     - the slot exists and the index is within bounds;
     - the weapon there is a `SkyWeapon`;
     - the sender is `vehicle.getGunner(weapon.getGunnerOffset())`. This is IA's own rule from `clientFireWeapons`: the last passenger gets the first slot, and weapons beyond the passenger count go to the driver.
   - It then normalises the direction (null if not finite or zero) and calls `serverFire(sender, dir)`.
   - `SkyWeapon.fire(Vector3f)`, which IA's FireMessage reaches, is now a `final` no-op.
   - `clientFire` sends `SkyFireMessage`, so flares (G) take the same path.
2. **`jet_bullet`:** done, see finding 5.
3. **Renderers:**
   - `BBProjectileRenderer` no longer calls IA's `renderModel` with a null entity. It walks the bbmodel itself with the same steps as IA (origin, first animation at time 0, rotation, faces through `BBModelRenderer.renderFaces`). It picks `lod0`/`lod1` by camera distance under 32 blocks, the same threshold as `isWithinParticleRange`. A missing model renders nothing.
   - `SafeWeaponRenderer` skips the model when `MODELS.get(id) == null`. Weapon models always get a real vehicle, so lod groups work there.

## New translatable keys
`{}` — none. One existing text, owned by the data module, is now wrong: `item.skyforce.faucon.description` says "X ou molette" / "X or scroll". Suggested replacement: FR "molette (ou touche Arme secondaire suivante)", EN "scroll (or the Next secondary weapon key)".

## What to check in game
1. **Firing:** guns, missiles, bombs and flares still fire for the pilot of a Faucon.
   - A second passenger cannot fire the pilot's weapons.
   - A forged or old IA FireMessage on a skyforce weapon does nothing.
2. **Jet gun tracers:** smoother than before, with no client crash.
3. **PvP and teams:**
   - With `pvp=false`, or same team with friendly fire off: no lock on that player or their aircraft, bullets pass through, blasts do not hurt them or their vehicle. Mobs and empty vehicles still take damage.
   - With PvP on: kills are credited to the gunner.
   - A creative gunner does not instantly delete target vehicles.
4. **Lock:** a target behind terrain cannot be locked. A missile fired at a target that has just hidden still homes for a short time.
5. **Missiles:** they lead a player-flown jet on a dedicated server, with no visible snapping.
6. **Cooldowns after a world change:** fire a missile, leave, join a newer world. Missiles, bombs and flares fire at once and the HUD bars are green.
7. **Keys:** Z switches the secondary weapon, and the Controls screen shows no conflict on the default.

## Notes for other owners
- INTEGRATION-TODO item 3 is not done (jet module): skyforce vehicles should bounds-check `fireWeapon`, because a forged IA FireMessage with a bad slot can still throw on IA vehicles.
- Item 4: `GroundFireMessage` checks `sender.getVehicle()` and calls `RhinoEntity.serverFire`, which says it checks the gunner; I did not verify that.
- `util/SkyExplosions` is unchanged.
