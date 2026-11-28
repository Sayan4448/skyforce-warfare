## Branch, commit, build
- Branch: `worktree-wf_02d9b2bc-9d4-5`
- Checkout: `C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_02d9b2bc-9d4-5`
- Commit: `378416f`, on top of the builder's `b0e6882`.
- Build: `compileJava processResources` passes (BUILD SUCCESSFUL, exit 0). Log: `C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_02d9b2bc-9d4-5\build-log.txt`.
- The game was not launched, no runServer/runClient was started, and ports 25565/25575 were not touched.

Files changed, all under `src\main\java\com\craftostudio\skyforce\space\`:
- `mothership\client\MothershipVisuals.java`
- `mothership\MothershipEntity.java`
- `mothership\MothershipRemoteItem.java`
- `blackhole\BlackHoleEntity.java`
- `blackhole\BlackHoleRemoteItem.java`
- `blackhole\client\BlackHoleCinematic.java`
- `blackhole\client\FxDraw.java`

## Findings
All five checked out as real; none rejected.

**1. Core glow hidden inside the hull (major): FIXED**
- **Confirmed:** `place()` centres the model on its bounding box, so the hull's lowest point is `bottom()` below the centre. The old core point (`bottom*0.95`) and the flat glow (`core+0.3`) were inside the depth-writing hull.
- **Fix:** `Ship.core(t)` is now `position - (MothershipModel.bottom(width) + 0.6)` (constant `CORE_GAP`). The flat core glow moved to `core - 0.2`.
- **Fallback saucer:** the core is now 0.12w + 0.6 below the centre, still under the lowest disc.
- **Server beam top:** left at `ship.y - width*0.12`. The server cannot read the client-only bbmodel. This value only bounds which entities the burn column hits, so a gap of a few blocks under a thin hull is harmless.

**2. Summoned mothership / black hole jump to the world origin (major): FIXED**
- **Confirmed:** `/summon` loads the entity data, with no target, before `moveTo`, so the target read as (0,0,0).
- **Fix, both entities:** a new `initialized` flag, saved as `Init`.
  - `init()` sets it to true.
  - On load: `Init` if present. Without it, the entity counts as set up if the data has `TargetX` (older saves, or a summon that gives an explicit target).
  - An entity summoned but never ticked is saved with `Init=false`, so it still sets itself up after a reload.
- **First server tick when not set up (`selfSetup`):**
  - Mothership: target = the summoned spot. The portal opens straight above it, at `hoverHeight + PORTAL_LIFT` (same column, so it keeps ticking). Hover height comes from the data or the power.
  - Black hole: target = the summoned spot. The core moves `coreHeight(pull)` above it, as with the remote. `collapseAt` is recomputed.
- **Defaults without data:** the mothership danger radius now comes from the new static `MothershipRemoteItem.dangerRadius(power)` (was 20). The black hole pull radius comes from `BlackHoleRemoteItem.pullRadius(power)` (was 12).
- **No owner:** visuals only, no damage, as before.
- In-game check 7 is now valid. Summon at ground level: the spot is the aimed point.

**3. Hull and effects pulled by different far-plane factors (minor): FIXED**
- **New in `FxDraw`:**
  - `pull(farthest)` gives the factor for a group of shapes.
  - `fix(scale)` / `unfix()` turn on a group mode where every quad uses that same factor.
  - A quad that still reaches past the limit is pulled on its own, as before. With no group factor set, behaviour is unchanged, so `BlackHoleVisuals` is unaffected.
- **`MothershipVisuals.draw()`** computes one factor per ship (`groupPull`) from the farthest drawn point of:
  - the hull: distance + 0.75 × width × size;
  - the core and rings: + 0.36w + 18;
  - the beam's ground glow: + 8.6 × beam radius + 2;
  - the portal planes and rims: + 1.6 × portal radius + 1.
- That one factor is used for the bbmodel transform and for every effect quad, so their depth order is kept.
- The portal's big soft glow sprites are not counted. If they reach past the limit they are pulled alone; they are additive and their depth hardly matters.

**4. Fallback saucer painted over by the portal (minor): FIXED**
- **Confirmed:** the smoke quads write no depth, and the opaque portal disc was drawn after them.
- **Fix:** with no model and the portal visible, the saucer is drawn in three passes around the portal plane:
  1. the saucer parts on the far side of the plane from the camera;
  2. the portal;
  3. the parts on the near side.
- From below, the part still inside the portal is hidden and the part already out is drawn over the vortex.
- `fallbackShip` gained `(splitY, side)`. Disc sizes and colours are unchanged.
- The bbmodel path still relies on depth (ship, then effects, then portal).

**5. Black hole danger zone smaller than the raised pull sphere (minor): FIXED, but not as suggested**
- **Confirmed:** at power 5, a user 30 blocks up and 20 out is 36.06 blocks from the target (outside the zone) but 25.9 blocks from the core (inside the 30-block pull).
- **Fix, server:** `BlackHoleRemoteItem` overrides `inDangerZone`. It is now true within (pull + 6) of the target OR within (pull + 6) of the core (`target + coreHeight(pull)`).
- **New statics:** `pullRadius(power)` (same formula as before) and `inDanger(pos, target, core, pull)`.
- **Fix, client:** `BlackHoleCinematic` checks the same thing, using the core position and radius sent with the visual.
- **Why not the suggested `blastRadius = pull + coreHeight`:** that would make the ground-level zone 13.5 blocks larger than needed at power 5 (49.5 instead of 36). `blastRadius` stays the pull radius, so the tooltip and action bar numbers are unchanged.

## New lang keys
None. Same JSON as the builder's report:
```json
{
 "message.skyforce.black_hole.launched": ["Trou noir en ouverture : éloignez-vous !", "Black hole opening: stay clear!"],
 "message.skyforce.black_hole.too_many": ["Trop de trous noirs ouverts à la fois : attendez qu'un s'effondre", "Too many black holes open at once: wait for one to collapse"],
 "message.skyforce.mothership.launched": ["Portail en ouverture : le vaisseau-mère arrive", "Portal opening: the mothership is coming"],
 "message.skyforce.mothership.too_many": ["Le ciel est occupé : attendez que l'autre vaisseau-mère reparte", "The sky is busy: wait for the other mothership to leave"],
 "hud.skyforce.cinema.black_hole.open": ["SINGULARITÉ", "SINGULARITY"],
 "hud.skyforce.cinema.black_hole.pull": ["ATTRACTION GRAVITATIONNELLE - PUISSANCE %s/5", "GRAVITATIONAL PULL - POWER %s/5"],
 "hud.skyforce.cinema.black_hole.collapse": ["EFFONDREMENT", "COLLAPSE"],
 "hud.skyforce.cinema.mothership.arrive": ["SIGNAL INCONNU - VAISSEAU-MÈRE ALIEN", "UNKNOWN SIGNAL - ALIEN MOTHERSHIP"],
 "hud.skyforce.cinema.mothership.portal": ["PORTAIL OUVERT", "PORTAL OPEN"],
 "hud.skyforce.cinema.mothership.charge": ["CHARGE - PUISSANCE %s/5", "CHARGING - POWER %s/5"],
 "hud.skyforce.cinema.mothership.fire": ["FEU", "FIRE"],
 "hud.skyforce.cinema.mothership.leave": ["DÉPART", "DEPARTURE"]
}
```

## Remaining risks
- **Near-terrain overlap at render distance 2-4:** this happens only when the ship group's farthest point is beyond 0.9 × the far plane while the camera is close to the hull. The whole ship is then pulled toward the eye, so a hull 20-30 blocks away can be drawn over a tree or hill in between. This is the trade-off for a consistent depth order. At normal render distances the pulled ship stays beyond all terrain.
- **Tooltip:** "Stay more than X blocks away" is exact at ground level only. An elevated user near the core now correctly counts as in danger, but the tooltip does not say so.
- **Fallback seen from above the portal plane:** the order is reversed there (below-plane parts, portal, above-plane parts). This is geometrically right but untested.
- **Summon cap:** a summoned mothership or black hole ignores the `MAX_ACTIVE` cap. `/summon` is op-only.
- **Untested in game:** none of the visuals have been seen in game (no game was launched).

## In-game checks to add or redo
- **Check 1 (black hole, power 3):** unchanged.
- **Check 2 (black hole, too close), add:** at power 5, stand about 30 blocks up and 20 blocks out from the target (36+ blocks from it). Expected: red DANGER line, no cinematic.
- **Check 5 (mothership):**
  - With the bbmodel: during the core-open and charge phases, the core glow disc and sprites show from under the hull.
  - With the fallback saucer: during the emerge (t 30-80) and the return (t 295-375), the saucer is visible coming out of and going back into the vortex, not painted over.
- **Check 7 (seen from far), now valid:** `/execute positioned <x> <ground y> <z> run summon skyforce:mothership ~ ~ ~`.
  - The portal opens straight above that spot and the beam hits the spot.
  - `summon skyforce:black_hole` opens the hole about 3 + 0.35 × pull blocks above the spot, and the collapse happens on the spot, not at (0,0,0).
  - With no owner, both are cosmetic.
- **Check 8 (low render distance 2-4), add:** from about 450 blocks away, the charge rings and core glow stay visible under the hull, and the portal disc does not cover the ship while it emerges.
- **Checks 3, 4, 6, 9, 10:** unchanged.
