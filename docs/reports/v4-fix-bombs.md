## Branch and commit
- Branch: `worktree-wf_5c017846-abe-2`. Worktree: `C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_5c017846-abe-2`.
- Commit `a211b52` ("bombs V4 fixes: …"), on top of `0b2da80`.
- `compileJava`: BUILD SUCCESSFUL. The game was not launched. `build-log.txt` is gitignored and was not committed.

## Findings
All 8 findings were real. All 8 are FIXED.

**1. FIXED (major). An empty choice dropped the next type in stock, so a held C dropped a nuke.**
- `BombChoice.resolve` now returns the selected type only (always in creative), else -1. It never moves on to another type.
- `BombRack.serverFire`: when the choice is empty, nothing drops. The actionbar shows "message.skyforce.bomb.empty" (new key, red) and the HUD is resynced.
- Client: `BombClientState.effectiveChoice()` is removed. `next()` now cycles from the selected choice.
- `WeaponHud` always shows the selected type. When it is empty, the row reads "Bombes : Bombe nucléaire vide" in grey. The N / wheel hint now also shows when exactly 1 other type is in stock.
- `BombRack` javadoc updated.

**2. FIXED (major). Quick selections were dropped and the HUD could differ from the type that drops.**
- `SelectBombMessage` carries a sequence number. The server applies every valid selection in order and drops the 2-tick reject, so the last pick wins.
- The message is still sent at once (not batched), so a C press made after a scroll reaches the server after the selection.
- The server answers every selection from a rack gunner with `BombStock.send(force)`, so a refused pick is corrected straight away.
- `BombStock`:
  - records the last handled sequence number per player (`acknowledge`);
  - `BombStockMessage` now carries it (new `ack` field);
  - a forced send that finds the gunner's send for this tick already made is marked DIRTY and sent on the next tick, instead of being lost.
- Client: while its last pick is unacknowledged (`ack != sentSeq`, same vehicle, under 2 s), it keeps its own choice. An older stock message can no longer flip the HUD back. After 2 s it adopts the server's choice.

**3. FIXED (minor). The EMP fried every missile, ignoring owner and PvP.**
- Missiles are now handled inside the wave pass, which already goes through `BombRules.targets` (Detonate hook). The separate unfiltered `getEntitiesOfClass` loop is removed.
- New `fry()`:
  - spares the TV missile;
  - spares the owner's own missiles (`WeaponRules.gunner(missile) == owner`);
  - spares missiles whose gunner the owner may not harm (`BombRules.mayAffect`);
  - fries missiles whose gunner is unknown or offline.

**4. FIXED (minor). Tesla lightning powered rods and stripped copper oxidation.**
- I checked with javap: `LightningBolt.tick` calls `powerLightningRod` with no visualOnly check.
- New `TeslaBehavior.boltSpot()`: when the strike block (the bolt's `getStrikePosition`, y − 1e-6) is a lightning rod or `WeatheringCopper`, the bolt is raised 1.001 above it (up to 4 tries). If no clear spot is found, no bolt spawns. The damage still applies either way.

**5. FIXED (minor). Craters ignored blast resistance.**
- New `BombRules.BLAST_PROOF = 1200` and `blastProof(state)`.
- `Crater` now skips blast-proof blocks, except in a crater marked `.nuclear()`. Only the nuke's craters are marked: by design it "destroys everything", so it still removes obsidian and reinforced deepslate, but never blocks with destroy speed below 0.
- Result: the bunker buster's radius-7 crater keeps the obsidian layer that stopped it. Titan, thermobaric and singularity craters keep obsidian, netherite and ancient debris.
- The bunker buster's stop constant now uses `BLAST_PROOF`. Seismic fissures stop at blast-proof blocks too.

**6. FIXED (minor). Flattened craters skipped block updates at the floor and ceiling.**
- `Crater.rim(dx, dy, dz)` is an exact test: it is true when any of the 6 neighbours is outside the crater (`h² + k²·dy² >= shells²`). It replaces `shell >= shells - 2`.
- Filtered (partial) craters always use `RIM_FLAGS`, because their neighbours stay. This covers the thermobaric glass/leaves crater.

**7. FIXED (minor). Smoke zones were never cleaned up and carried over between singleplayer worlds.**
- `SmokeZones` now stores zones in one synchronized `WeakHashMap<Level, List<Zone>>` for both sides.
- A new world or a restarted server starts with no zones, and each zone's end time is always that level's game time.
- Expired zones are pruned in `add()` and on every query; empty entries are removed.
- `clientClear()` drops all client-level entries. The public API is unchanged.

**8. FIXED (minor). Far bomb visuals were cut off by the far plane.**
- `BombDraw.flush(..., far)`: a quad that reaches past 90 % of the far plane is scaled toward the camera as a whole quad. A scaling centred on the eye keeps every vertex on the same screen pixel, so shape, size and texture are unchanged; only the depth moves.
- A huge quad that would come within 16 blocks of the camera has only its far corners pulled in.
- Pulled quads still sit beyond all terrain, which ends at 1 render distance while the far plane is 4×, so occlusion holds.
- `BombVisuals.farPlane()` reads the far plane from the event's projection matrix, with exact handling of view bobbing (P·M). It falls back to `GameRenderer.getDepthFar()` (checked with javap).

## New lang keys {key: [fr, en]}
```json
{
"message.skyforce.bomb.empty":["%s : plus en stock, choisissez une autre bombe","%s: none left, pick another bomb"]
}
```
- Add it to the 31 keys from the builder report.
- In the builder's in-game check list, test 1 step "When a type runs out, the next type in stock drops" is now wrong. Replace it with: "When a type runs out, nothing drops; the actionbar says '… : plus en stock…', the HUD row turns grey '… vide', and N / wheel switches."

## Remaining risks
- The protocol changed: `SelectBombMessage` gained a seq varint and `BombStockMessage` an ack varint. Client and server must run the same build (normal for this mod).
- Tesla bolts still emit the vanilla `LIGHTNING_STRIKE` game event, so sculk sensors can react. Bombs already emit explosion game events, so this is accepted.
- Inside a crater, a block skipped for protection or blast resistance gets no neighbour update from the inner removals around it. Example: a torch on a protected wall next to the hole. This is the same as before and minor.
- The far-plane fix assumes our quads are drawn with the event's pose and projection, which is the case today. With mods that move the far plane by mixins on `getDepthFar`, the matrix read still gives the right value.
- With the nuke uncapped, it removes reinforced deepslate (ancient cities) and obsidian. Cap it too if that is unwanted: drop `.nuclear()` in `NukeBehavior`, lines 79 and 143.

## In-game checks for the integrator
1. Faucon with `bomb_rack`, 2 normal bombs and 1 nuke.
   - Hold C: 2 normal bombs drop, then the red "Bombe : plus en stock…" message. No nuke drops.
   - The HUD shows "Bombe vide" plus the N / wheel hint.
   - N, then C: the nuke drops.
2. Scroll the wheel fast through 3+ types and press C right away. The type that drops is the one the HUD shows, and the HUD does not snap back.
3. EMP with PvP off near a friend's missile in flight: the missile survives. Your own missiles survive. An unowned or offline-gunner missile is fried.
4. Tesla over lightning rods and weathered copper: the rods emit no redstone and the copper keeps its oxidation.
5. Bunker buster over an obsidian layer: it stops on the obsidian, the crater forms above, and the obsidian stays. A Titan crater over obsidian leaves the obsidian. A nuke still removes it.
6. Titan crater next to water or sand: the floor and ceiling edges update, so water flows and sand falls. No floating torches or plants on the edge.
7. Smoke bomb, then quit and create a new world with lower game time: `SmokeZones.blocksLock` is false at the same coordinates.
8. At 8 chunks render distance, nuke at 550–600 blocks: the mushroom cloud, rings and fireball stay visible with no clipping. No visual change up close.

