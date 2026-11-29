# Integration TODO (after merging the V1 module branches)

## Security: weapon fire authorization (from automated review of weapon/SkyWeapon.java)
IA's `FireMessage.receive(Player)` only checks `player.getVehicle() instanceof InventoryVehicleEntity` and then calls
`vehicle.fireWeapon(slot, index, dir)` -> `getWeapons().get(slot).get(index).fire(dir)`:
- any passenger (not only the gunner of that slot) can fire the pilot's weapons;
- a forged slot/index throws on the server thread.
Fix plan:
1. skyforce weapons fire through our own `SkyFireMessage(slot, index, dir)`; its server handler gets the sender, requires
   `vehicle == sender.getVehicle()`, bounds-checks slot/index, requires `sender == vehicle.getGunner(weapon.getGunnerOffset())`
   (or the pilot for single-seat vehicles), normalises dir, then calls the weapon's real fire method.
2. `SkyWeapon.fire(Vector3f)` (the IA FireMessage entry point) becomes a no-op for skyforce weapons, so forged IA packets
   cannot reach them.
3. skyforce vehicles override `fireWeapon(int, int, Vector3f)` with bounds checks (null slot list / index out of range ->
   ignore) so forged IA packets cannot throw.
4. Ground vehicles: verify their own fire message validates the gunner too.

## V2 security: server-side lock seek must be a continuous track (automated review of weapon/Targeting.java)
`startSeek` stores only the start tick; `holdsLock` checks elapsed time, so a client can start a seek, leave the cone /
line of sight, and still claim a lock later. Fix: require line of sight on startSeek; client refreshes the seek every few
ticks; the server stores `lastValidated` and resets `since` if the target was out of cone or sight between refreshes;
remove the seek once a lock is set; `holdsLock` also requires `now - lock.time() <= LOCK_TIMEOUT`.

## Security: orbital strike must respect server protections (automated review of orbital/OrbitalStrikeEntity.java)
1. Fail closed: store the owner UUID; resolve via `server.getPlayerList().getPlayer(uuid)`. Owner unresolved (offline,
   no owner) -> no block breaking and no damage to players.
2. Block breaking: for each block post `BlockEvent.BreakEvent` with a `FakePlayerFactory.get(serverLevel, ownerProfile)`
   (claim/protection mods hook it) and skip cancelled positions; also `level.mayInteract(owner, pos)` + world border.
   Fire `ForgeEventFactory.onExplosionStart` once at dome start with a strike Explosion; cancelled -> no block damage.
3. PvP: before hurting a `Player` target, require server PvP enabled and `owner.canHarmPlayer(target)`; owner itself
   is not exempt (own risk) but creative/spectator players are skipped as vanilla does.
4. (round 2, automated review) Entity damage must use the same gate as blocks: fire the explosion-start veto once at
   BEAM_LAND (before any damage); vetoed or owner unresolved -> no entity damage at all. For each damage pass, build
   the candidate entity list and fire `ForgeEventFactory.onExplosionDetonate(level, explosion, entities, diameter)`
   so protection mods can remove protected mobs/vehicles; damage only what remains.

- V5 merge: BlackHoleEntity pull filter must exclude ANY entity carrying a player (carriesPlayer(Entity), not only VehicleEntity) - security review.
- V5 merge: check MeteorEntity/MothershipEntity debris goes through SpaceBlast.throwDebris (disableDrop since 5e8a762), no own FallingBlockEntity placing blocks - security review.
- V7 merge (flight-audio): evasiveRoll lock-break is client-triggered -> EVASIVE_COOLDOWN >= 100 ticks and roll the break chance once per missile (remember tested missile ids) - security review.
- V8 merge (launcher/LauncherFire): (1) menu.items must be be.items, count/consume ammo on the same container, abort if take() short, server stillValid checks BE identity; (2) CRUISE/MIRV respect SpaceRemoteItem recharge, per-player persisted launcher cooldown; (3) check cooldown/ammo before target chunk state, rate-limit requests, no loaded-chunk oracle (generic refusal) - security review.
- V8b merge (bombs/Collapse.hanging): charge the support flood per visited node to BlockBudget, defer when out of budget, cache per-tick results - security review.
