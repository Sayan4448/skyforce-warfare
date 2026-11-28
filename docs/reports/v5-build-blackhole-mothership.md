Black hole and mothership are fully implemented. The build passes (`compileJava processResources`, BUILD SUCCESSFUL) and the work is committed. Nothing was run in game, as instructed, so the visuals are untested.

## 1. Branch, checkout, commit
- Branch: `worktree-wf_02d9b2bc-9d4-5`
- Checkout: `C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_02d9b2bc-9d4-5`
- Commit: `b0e6882` (on top of the architect's `74fab57`)
- Build log: `C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_02d9b2bc-9d4-5\build-log.txt` (git ignores it)

## 2. Files
All under `C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_02d9b2bc-9d4-5\src\main\java\com\craftostudio\skyforce\space\`.

Black hole (`blackhole\`):
- `BlackHoleRemoteItem.java` (modified)
- `BlackHoleEntity.java` (modified)
- `client\BlackHoleVisuals.java` (new)
- `client\BlackHoleCinematic.java` (new)
- `client\BlackHoleClientSetup.java` (new)
- Shared client helpers, new, public (other modules can reuse them):
  - `client\FxDraw.java`: immediate quad drawing, with the far-plane pull done per quad.
  - `client\FxClock.java`: smooth far-visual clock, same scheme as the V4 orbital fix.
  - `client\FxTextures.java`: space textures with fallbacks, cache cleared on resource reload.

Mothership (`mothership\`):
- `MothershipRemoteItem.java` (modified)
- `MothershipEntity.java` (modified)
- `MothershipTimeline.java` (new): one script used by both the server and the client.
- `client\MothershipVisuals.java` (new)
- `client\MothershipModel.java` (new)
- `client\MothershipSpaceScene.java` (new)
- `client\MothershipCinematic.java` (new)
- `client\MothershipClientSetup.java` (new)

## 3. Design and controls
**Controls** are the shared remote controls only:
- Sneak + mouse wheel, or sneak + right click: power 1-5.
- Right click a block: fire.
- Shift during a cinematic: skip it.

**Black hole** (`black_hole_remote`):
- **Danger zone:** `blastRadius` is the pull radius: 30 at power 5, 18 at power 3, 6 at power 1 (scaled by `explosionScale`). This is deliberate: a user outside the zone, who may be held still by the cinematic, is never pulled in.
- **Placement:** the core sits 3 + 0.35 × pull radius above the target. At most 4 black holes per dimension (`MAX_ACTIVE`); above that the launch is refused and nothing is charged.
- **Timeline:**
  - Opens in 30 ticks.
  - Pulls from tick 15 to the collapse, which is at 30 + 120 + 20 × power ticks (7 to 11 s of pull). The core and the pull radius grow from 55 % to 100 % over that time.
  - Is unstable for the last 40 ticks (electric arcs, light tremor).
  - The core shrinks for 8 ticks, then implodes: `SpaceBlast.start` on the target with crater 14 at power 5, `STYLE_VOID`, sound `BLACK_HOLE_COLLAPSE`, reach 1.4. The reach stays inside the pull radius.
  - The entity is removed 45 ticks later.
- **Pull:** a port of `SingularityBehavior` onto the public `SpaceBlast` rules:
  - one `veto` for the whole pull;
  - `targets` (Detonate hook) and the `mayAffect` PvP check each tick;
  - a swirl pull, capped at 64 entities per tick;
  - crush damage at the core every 10 ticks, `SpaceBlast.damage(12, power)`.
- **Torn blocks:** loose surface blocks (hardness ≤ 2, no block entity, no fluid) under `BlockBudget.take(8)`, each checked with `mayEdit` (BreakEvent with the owner's FakePlayer). They become display-only falling blocks that never land or drop, capped at 16 + 8 × power. Nothing is torn when `spaceBreaksBlocks()` is false.
- **Fail closed:** with no online owner, or a vetoed pull, nothing is pulled, hurt or torn, and the collapse is cosmetic.
- **Look**, drawn in `AFTER_PARTICLES` from the far visual: lensing halo, then the back half of the accretion disk, then the black core, then the front half of the disk, the lensed arcs above and below the core, and a double photon ring. The disk is tilted about 20° toward the viewer, has 3 bands turning at ω ∝ r^-1.5, and a fake Doppler (the side coming toward the viewer is brighter and bluer). Also infalling motes, near portal particles, the implosion flash and a shock ring at the core's height.
- **Cinematic**, 3 world shots: "SINGULARITY" (push in), "GRAVITATIONAL PULL" (orbit), "COLLAPSE" (wide shot that tilts down to the crater).

**Mothership** (`mothership_remote`):
- **Danger zone:** `blastRadius` is the damage reach, crater × 1.25 (32.5 at power 5). The blast uses `.reach(1.25)`, so the danger zone covers all of its damage.
- **Placement:** at most 2 per dimension.
  - The portal opens 46 blocks above the hover point. It is shifted 40 + 4 × power blocks sideways from the user's line, then toward the user, then straight above the target: the first spot that passes `isPositionEntityTicking`.
  - Ship width is 60 + 8 × power (68 to 100 blocks); hover height is 48 + 6 × power above the target.
- **Timeline** (`MothershipTimeline`, in ticks):

  | Phase | Ticks | Sound |
  |---|---|---|
  | Portal opens | 0-30 | `PORTAL_OPEN` |
  | Ship emerges | 30-80 | `MOTHERSHIP_HUM`, then every 60 ticks |
  | Glides over the target | 80-150 | |
  | Core opens | 150-175 | |
  | Charges (light rings) | 175-235 | |
  | Beam burns | 235-275 | `MOTHERSHIP_BEAM` |
  | Core closes | 275-295 | |
  | Rises back into the portal | 295-375 | |
  | Portal closes, then removed | 375-406 | `PORTAL_OPEN` at pitch 0.7 |

- **Beam:** one `veto` when it fires. Then every 4 ticks a pulse runs through `targets` + `hurt`: fire kind, damage `SpaceBlast.damage(10, power)`, sets targets on fire, applied in a column of radius `scaled(2.5 + 0.7 × power)` from the hull down to the target.
- **Blast:** at tick 240, `SpaceBlast` with crater 26 at power 5, `STYLE_ALIEN`, `BIG_EXPLOSION`, damage 80, fire chance 0.06, debris 40. If the beam was vetoed or the owner is offline, the blast is cosmetic.
- **Look:**
  - The client draws everything from the same script on the smooth clock, so the ship moves smoothly at any distance.
  - The `skyforce:mothership` bbmodel is measured once, centred and scaled to the ship width. Parts named `glow`, `light`, `lamp`, `emissive`, `core`, `engine` or `window` are full bright. Bones whose name starts with `ring`, `spin` or `rotor` turn. `lod0`/`lod1` work as in IA.
  - Fog is relaxed for the model so a far ship stays visible.
  - The ship grows out of the vortex (25 % to 100 % size) while it emerges and shrinks back when it leaves, so it seems to come through the portal from every angle.
  - An opaque dark disc is drawn after the ship and hides the part still inside the portal.
  - The portal tears open as a slit, then widens. It has dark and coloured vortex layers, a black centre, a pulsing purple/green rim, and a flash when it closes.
  - Under the ship: core glow, 4 charge rings with beads that turn faster as it charges.
  - The beam: 3 ribbons, rings running down it, a glow where it lands, and a light camera rumble while it burns.
  - If the model is missing, a fallback saucer is drawn instead (stacked discs with blinking rim lights), with no crash.
- **Cinematic**, 5 shots:
  - a space intro on the small blue planet: a vortex opens, the ship rushes out past the camera (whip pan) toward the planet;
  - "PORTAL OPEN": from beside the user;
  - "CHARGING": under the ship, looking up at the core;
  - "FIRE": the beam and the explosion from a safe distance;
  - "DEPARTURE": the ship rises into the portal, which closes.

**Shared behaviour:**
- **Far visuals:** both effects send their state to every player within 512 blocks every 5 ticks, and send an end flag when the entity is destroyed. The black hole sends the core position, the vector to the target, the danger radius and the collapse tick. The mothership sends the portal position, the vector to the target, the danger radius and the hover height.
- **Cinematic trigger:** a cinematic starts only when all of these hold:
  - the message is marked as the user's;
  - the server found the user outside the blast zone;
  - `cinematicSpace()` is on;
  - the client's own `withinDanger` check passes.
- **No entity renderer:** neither module registers one; the architect's no-op fallback stays, and everything is drawn from the far visual, near or far.

## 4. New lang keys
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
The item and entity names and the tooltip keys `tooltip.skyforce.black_hole_remote.desc` and `tooltip.skyforce.mothership_remote.desc` come from the architect's list.

## 5. Integration requests
**a. Architect, and the cannon-meteor and missiles modules (a real gap):** the danger zone (`SpaceRemoteItem.inDangerZone`) is `blastRadius` + 6. `SpaceBlast`'s default damage reach is 1.3 × the crater radius, which goes past radius + 6 once the radius is above 20. A user just outside the zone can then get the cinematic and still be hit. My two remotes avoid it: `blastRadius` returns the damage reach (mothership) or the pull radius (black hole). Other remotes should return radius × reach from `blastRadius`, or the base class should add the reach.

**b. modeler-3d, `mothership.bbmodel`:**
- Nose toward +Z. Any size works: it is measured and scaled to 68-100 blocks wide, centred on its bounding box.
- A flat saucer about 0.25-0.35 × its width in height reads best. The beam leaves from the centre of the hull bottom.
- Name lit parts with `glow`, `light`, `lamp`, `emissive`, `core`, `engine` or `window`. Name turning bones `ring…`, `spin…` or `rotor…` (they turn about their own vertical axis).
- `lod0`/`lod1` groups are optional.

**c. textures**, under `textures/effect/space/`:

| Texture | Drawn as | What to make |
|---|---|---|
| `accretion_disk` | Square over the whole disk (planar UV), additive, vertex tint near white | Black = transparent; keep the colour in the image |
| `lensing_ring` | Square sprite, alpha-blended, white at 55 % alpha | Transparent centre, thin bright ring, soft falloff |
| `portal_vortex` | Square spiral, used both alpha-blended (tinted dark purple) and additive (tinted purple/green) | Greyscale |
| `alien_glow` | Square soft radial glow, additive | |
| `alien_beam` | Strip: U across, V along and tiled, scrolled, additive | Bright centre line |

`energy_core` is not used by this module. Every texture has a fallback, so a missing file never shows the missing-texture checkerboard.

**d. sound:**
- `black_hole_open`: played once at spawn.
- `black_hole_collapse`: played by `SpaceBlast` at the implosion.
- `portal_open`: played at the opening and again at the closing (pitch 0.7).
- `mothership_hum`: replayed every 60 ticks, so a 3-4 s sample fits.
- `mothership_beam`: played once when the beam fires; the beam lasts 2 s.
- Keep `attenuation_distance` ≥ 192 for these: the 512-block far copies depend on it.

**e. data:** add the lang keys above. Nothing new for recipes or controls beyond the standard remote controls.

## 6. In-game checks
All checks assume `explosionScale` = 1 and are done in survival unless stated. Get the items with `/give @s skyforce:black_hole_remote` and `/give @s skyforce:mothership_remote`.

1. **Black hole, power 3, target 60+ blocks away on dirt or grass.**
   - Action bar: "Black hole opening".
   - Cinematic in 3 shots: SINGULARITY, then GRAVITATIONAL PULL, then COLLAPSE.
   - The hole opens about 9 blocks above the target: black core, glowing tilted disk (one side brighter), arcs over the core, thin bright ring, purple motes converging.
   - Mobs within about 18 blocks spiral in and take damage at the core.
   - Surface dirt, grass and leaves fly up, spiral and vanish. No items drop and no blocks land elsewhere.
   - Around 9 s: arcs and a slight tremor. Around 10.5 s: the core shrinks, white/violet flash, shock ring, then a crater of about 8 blocks with violet rings on the ground.
   - Recharge 60 s and durability −1. Neither is charged if a launch is refused.
2. **Black hole, too close.** Power 5, target about 20 blocks away (danger zone 36). Expected: red DANGER line, no cinematic, the user is pulled if he stays.
3. **Black hole, protections.**
   - PvP off: a second player inside the pull radius is neither pulled nor hurt.
   - Claimed or spawn-protected ground: no blocks torn, no crater.
   - `spaceBreakBlocks=false`: no torn blocks and no crater, but entities are still pulled.
4. **Black hole, launch refused.** Five holes at once: the 5th is refused with the "Too many" message and nothing is charged.
5. **Mothership, power 3, target 80+ blocks away.**
   - Cinematic: space intro (vortex opens, the ship rushes out toward the blue planet), then PORTAL OPEN, CHARGING, FIRE, DEPARTURE.
   - In the world:
     - a purple/green vortex tears open about 112 blocks above the target, to the side;
     - the ship (84 wide) grows out of it and glides over the target at about 66 blocks up;
     - its core glows, rings under it spin faster;
     - at about 11.75 s a thick green beam hits the target and burns entities in a 4.6-block column;
     - about 0.25 s later, a giant green explosion with a crater of about 15.6 blocks and thrown debris;
     - the ship rises and shrinks back into the vortex, which closes with a flash at about 20 s.
   - Sounds: portal, hum, beam, explosion.
6. **Missing assets.** Without the textures role's files and without `mothership.bbmodel`: fallback saucer and fallback textures, no purple-black squares, no crash.
7. **Seen from far.** Player B 300-500 blocks away sees the whole show smoothly and hears the far copies. Alone: `/forceload add` around a point 400 blocks away, then `/execute positioned … run summon skyforce:black_hole ~ ~ ~` (or `skyforce:mothership`). With no owner it is cosmetic: visuals only, no damage, no torn blocks.
8. **Low render distance (2-4 chunks).** Far beam, portal and disk are not clipped, and near parts are not drawn in front of the terrain.
9. **Low TPS (about 10).** The effects slow down smoothly, with no rewinding.
10. **Interruptions.** Shift skips a cinematic; getting hurt during one gives the view back at once.
