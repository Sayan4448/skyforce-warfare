## (1) Branch, checkout, commit
- Branch: `worktree-wf_02d9b2bc-9d4-4`
- Checkout: `C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_02d9b2bc-9d4-4`
- Commit: `4bdfc55`, on top of the architect's skeleton `74fab57`.
- `compileJava processResources` passes (BUILD SUCCESSFUL). The log is in `build-log.txt`. Nothing was run in game, and no server or client was started.

## (2) Files (all under `src/main/java/com/craftostudio/skyforce/space/`)
**Server (common code, no client class reachable from it):**
- `cannon/SkyFall.java` (new): shared by both weapons.
  - Start point of a fall from the sky.
  - Point on the straight path.
  - Chunk-safe `firstHit` along a segment: only loaded chunks are read, nothing outside the build height, nothing is ever loaded.
- `cannon/PlasmaBallEntity.java`: the whole server behaviour.
- `cannon/JupiterCannonRemoteItem.java`: `launch`, `blastRadius`, `launchedMessage`.
- `meteor/MeteorEntity.java`: behaviour plus the ground shockwave.
- `meteor/MeteorRemoteItem.java`: `launch`, `blastRadius`, `launchedMessage`.

**Client, shared helpers in `cannon/client/` (meteor reuses them):**
- `SyncClock.java`: smooth server-age clock (V4 orbital logic), with a free-running mode after impact.
- `FxDraw.java`: world quads, back-to-front smoke sorting, far-plane pull. It copies `bombs.client.BombDraw`, which is package-private.
- `ModelDraw.java`: bbmodel walker with IA's transform chain and lod0/lod1, flat per-face CPU shading, size measured from bounds, fallback boxes.
- `SceneKit.java`: space-scene drawing kit (stars, textured gas giant, blocky Minecraft planets and moons, clouds, atmosphere rim, shadowed ring annulus, sprites, ribbons, halos, models). Parts copied from `orbital.client.SpaceScene`, because orbital-anim is rewriting it.
- `SpaceTex.java`: effect textures with fallbacks, so a missing PNG never shows purple-black squares.
- `FollowSound.java`: client sound that follows the moving visual.

**Client, per weapon:**
- Cannon: `cannon/client/PlasmaVisuals.java`, `CannonScene.java`, `CannonCinematic.java`, `CannonClientSetup.java`.
- Meteor: `meteor/client/MeteorVisuals.java`, `MeteorScene.java`, `MeteorCinematic.java`, `MeteorClientSetup.java`.

## (3) Design and controls
**Controls:** unchanged base `SpaceRemoteItem` controls.
- Right click on a block within 256 blocks.
- Sneak + mouse wheel or sneak + right click: power 1-5.
- Recharge is persisted (survives relog), durability 8, creative players get the 20-tick anti double-click only.
- Shift skips a cinematic.

**Virtual sky path (both weapons):**
- The entity is spawned at the target and never moves. The remote already checked that entities tick at the target.
- Each tick it walks a virtual point from a start high in the sky down to the target. So the start can lie outside the simulation distance.
- The start is on the far side of the target as seen from the user, turned to a random side, so the fall crosses the sky in front of him.
- Each tick the server checks the tick's segment chunk-safely. A block with a collision shape or a fluid in the way makes it burst early at that point.
- On impact the server calls `SpaceBlast.start(level, at, owner, this, power, spec)`:
  - owner = `getOwner()`; offline = cosmetic only (SpaceBlast fails closed);
  - one veto, Detonate hook, PvP, BreakEvent with the owner's FakePlayer, shared block budget, no drops.
- Far visual (`SpaceVisualMessage`):
  - sent every 5 ticks to players within 512 blocks of the target;
  - fields: pos = target, dir = start − target, age, radius = crater radius, power;
  - the first message carries `FLAG_USER | FLAG_CINEMATIC` for the user;
  - `FLAG_A` = impact (pos = impact point); `FLAG_END` = killed or discarded before impact (a chunk unload sends nothing).
- Clients rebuild the path from start, target and the shared static timeline (`progress(age)`), so the motion is smooth at any distance.
- Entity renderers are `NoopRenderer` on purpose: the entity sits at the target, so `PlasmaVisuals` / `MeteorVisuals` draw the object on its path at `AFTER_PARTICLES`. They use the event pose with camera-relative positions; past the far plane, quads and the model are pulled toward the camera.
- Models are drawn through `ModelDraw`, not IA's `BBModelRenderer` with entity lighting: per-face shading lets the meteor's leading faces glow red-hot. The rest of the transform chain is identical. A missing model falls back cleanly (boxes).

**a. Jupiter cannon** (crater radius at P5 = 20 × explosionScale)
- Timeline:
  - 0-60 ticks: the station charges. In the world a star brightens high in the sky, with converging sparks, and the charge hum follows it.
  - 60-124: the ball falls along a diagonal path (230 up, 150 to the side), eased in, so faster and faster.
  - 124: impact, about 6 s after the click.
- The ball: white core, two counter-rotating `plasma` layers, a Fresnel rim, a flickering halo and lightning crawling over it.
  - Size 3.6-8 blocks radius, by power.
  - Long tapering `plasma_trail` ribbon, END_ROD and ELECTRIC_SPARK particles, blue light on the ground as it nears.
  - The `jupiter_cannon_fire` sound follows it.
- Impact: blue shock shell, ground ring and arcs on top of the shared blast visual; sound `plasma_impact`.
- Spec: damage 70, reach 1.4, knockback 1.8, squash 1.15, fire 0.04, `STYLE_PLASMA`.
- Cinematic:
  1. Long zoom from deep space onto the station on Jupiter's ring:
     - the ring lies in Jupiter's equatorial plane, tilted 15°, with Jupiter's shadow on it, drifting ring rocks, and energy pulses running along the ring into the station;
     - at the muzzle: rotating light rings, sparks and a growing `energy_core`.
  2. Behind the station, down the barrel: fire, flash, recoil.
  3. Chase across space to the blue planet (blocky continents, clouds, atmosphere); light-blue fade.
  4. World shot from the side, at a safe distance: the ball comes down and hits.
- Station model `skyforce:jupiter_station` is scaled to 70 units, front (+Z) = barrel. Fallback: a box station.

**b. Planetary strike** (crater radius at P5 = 30 × explosionScale)
- Timeline:
  - 0-40 ticks: the fragment leaves its orbit (a dim dot in the sky).
  - 40-220: slow entry along a 45° path (420 up, 400 to the side), slowly speeding up.
  - 220: impact, about 11 s after the click.
- The rock: `skyforce:meteor_rock` scaled to 12-24 blocks, tumbling, sunlit, with its leading faces glowing (dark red, then orange, then yellow-white). Fallback: blackstone boxes.
  - Shock-front bow plus glow, a `meteor_fire` trail, orange sky glow, light on the ground as it nears.
  - A `rock_dust` smoke trail stays in the sky and fades over about 16 s.
  - Lava, flame and smoke particles; the `meteor_entry` sound follows it.
- Impact: `SpaceBlast` with damage 90, reach 1.5, knockback 2.2, squash 1.3, fire 0.05, debris 40 + 36 × power (max 256, budgeted falling blocks), `STYLE_ROCK`, sound `meteor_impact`, plus `quake_rumble` with a far copy.
- Then the server ground shockwave, 30 ticks:
  - a ring from 1.2 to 2.6 × the crater radius;
  - one veto, Detonate hook, PvP via `mayAffect`, owner required;
  - hits each target once, only near ground level: light damage (8 at P5), thrown outward and up.
- Client aftermath: shockwave ring, red-hot crater floor, a 28-puff dust ring rolling outward, a dust column, signal smoke, lava and stone chips.
- Cinematic:
  1. By the blocky grey moon of the blue planet: the fragment breaks off (flash, dust, debris).
  2. Alongside it as it falls, the planet growing ahead.
  3. Close behind through the atmosphere, burning, shaking; orange fade.
  4. World shot from afar: the meteor crossing the sky, the impact, the dust rising.

**Danger zone (deliberate tuning).** The base zone is `blastRadius + 6`, but SpaceBlast damage reaches 1.3-1.5 × the crater and the shockwave 2.6 ×. A user who gets the cinematic is held still, so he could be hurt. So `blastRadius()` now returns the full hurt zone:
- cannon: crater × 1.4 → 5 / 11 / 16 / 22 / 28 blocks for P1-P5;
- meteor: crater × 2.6 → 15 / 31 / 46 / 62 / 78 blocks for P1-P5.

The client re-checks with the same factor (`dangerRadius`). The tooltip and action-bar "radius" therefore show this zone.

## (4) New lang keys
```json
{
 "message.skyforce.jupiter_cannon.launched": ["%s : la station charge, impact dans %s s", "%s: the station is charging, impact in %s s"],
 "message.skyforce.meteor.launched": ["%s : un fragment de lune quitte son orbite, impact dans %s s", "%s: a moon fragment leaves its orbit, impact in %s s"],
 "hud.skyforce.cinema.cannon.charge": ["CANON DE JUPITER - CHARGE - PUISSANCE %s/5", "JUPITER CANNON - CHARGING - POWER %s/5"],
 "hud.skyforce.cinema.cannon.fire": ["FEU", "FIRE"],
 "hud.skyforce.cinema.cannon.cross": ["PLASMA EN APPROCHE", "PLASMA INBOUND"],
 "hud.skyforce.cinema.cannon.impact": ["IMPACT", "IMPACT"],
 "hud.skyforce.cinema.meteor.orbit": ["FRAPPE PLANÉTAIRE - PUISSANCE %s/5", "PLANETARY STRIKE - POWER %s/5"],
 "hud.skyforce.cinema.meteor.drift": ["HORS ORBITE", "OUT OF ORBIT"],
 "hud.skyforce.cinema.meteor.entry": ["ENTRÉE ATMOSPHÉRIQUE", "ATMOSPHERIC ENTRY"],
 "hud.skyforce.cinema.meteor.impact": ["IMPACT", "IMPACT"]
}
```

## (5) Integration requests
1. **textures:** names used are `plasma`, `plasma_trail`, `meteor_fire`, `rock_dust`, `jupiter_ring`, `energy_core`. Each one falls back if missing (bombs glow / flame / puff, the effect beam, cinema white and flare). Expected layouts:
   - `plasma`, `energy_core`: round glow with alpha; drawn rotated.
   - `plasma_trail`, `meteor_fire`: U across the ribbon, V along it, tail at V = 0 and head at V = 1, tileable in V (it scrolls).
   - `rock_dust`: soft grey or white puff with alpha, tinted by vertex colour.
   - `jupiter_ring`: U = radius (inner to outer), V = around, tileable in V. Without it, procedural bands with a gap are drawn.
2. **modeler-3d:**
   - `meteor_rock`: any size (scaled from its measured bounds), centred automatically, lod0/lod1 optional.
   - `jupiter_station`: barrel / front +Z, top +Y. The ball leaves at its front (max Z).
3. **sound:**
   - `meteor_entry` plays as a following client sound at volume 6, so its range is 6 × `attenuation_distance`. Keep about 128-192, `stream: true`, roughly 8-12 s.
   - `jupiter_cannon_fire` follows the falling ball at volume 5 (about 3 s) and also plays as a UI sound in the cinematic: it should be a fire / roar.
   - `plasma_impact` and `meteor_impact` go through SpaceBlast with far volume 3 / 4: keep `attenuation_distance` ≥ 160.
   - Existing `orbital_charge` and `quake_rumble` are reused.
4. **orbital-anim:** no code dependency. I only read `textures/effect/cinema/{jupiter,stars,flare,white}.png`: please keep these names. A missing one falls back to white.
5. **architect:** `blastRadius()` of these two remotes now means the hurt zone (see the danger-zone note in section 3). If the tooltip should show the crater instead, `SpaceRemoteItem` needs a separate `dangerRadius()` hook.
   - My client setups also register `NoopRenderer` for `plasma_ball` and `meteor`, which is harmless with your fallback.
6. **data:** add the lang keys above. In `docs/CONTROLES.md`, explain that the zone shown is where you get hurt: cannon 1.4 × crater, meteor 2.6 × crater because of the shockwave.

## (6) In-game checks
Use explosionScale 1, a survival owner, PvP off for the multiplayer checks, and cinematicSpace on unless stated.

1. **Cannon, P3, target 60-120 blocks away:**
   - Action bar: "…charging, impact in 7 s".
   - A blue star brightens high in the sky (side-on, far side) for 3 s.
   - Then a 5-block blue-white sphere with a long trail and sparks falls diagonally, faster and faster, with a roar following it.
   - At impact: blue shell, ground ring and arcs, a crater of about 12 blocks, `plasma_impact`.
   - Cinematic:
     - zoom onto the station on Jupiter's ring: banded ring with Jupiter's shadow, rocks, light pulses running into the station, rings and a core at the muzzle, caption "CHARGING - POWER 3/5";
     - "FIRE" with flash and recoil;
     - chase to the blue blocky planet, light-blue fade;
     - world view from the side of the ball coming down and the impact.
   - Shift skips it.
2. **Cannon, P5, target 15 blocks away:** no cinematic, red DANGER line, you can run. The tooltip shows "radius 28", warning "more than 34 blocks". You take damage if you stay.
3. **Early hit:** fire the cannon at the far side of a tall hill so the path crosses the hill. It bursts on the hillside. The cinematic jumps to the world shot.
4. **Meteor, P5, target 100-180 blocks away:**
   - "…impact in 11 s".
   - A dim dot appears, then a 24-block tumbling rock glowing red, then orange, then white on its front, slowly crossing the sky with a fire trail and a smoke trail that lingers; the entry roar follows it.
   - Impact: crater of about 30 blocks, flattened; falling-block debris thrown from the rim; quake rumble; shockwave ring.
   - Mobs out to about 78 blocks are thrown outward a little.
   - Dust ring and dust column for about 15 s.
   - Cinematic: moon fragment breaking off, "OUT OF ORBIT", "ATMOSPHERIC ENTRY" with shaking and an orange fade, then the far world shot with the dust rising.
5. **Meteor, P5, user 50 blocks away (inside 84):** no cinematic, DANGER line. Thrown by the shockwave if you stay.
6. **cinematicSpace off:** no cinematic. Effects and sounds are identical.
7. **Protection:** in a claim or protected area (BreakEvent / ExplosionEvent veto), or with `spaceBreakBlocks` false, no blocks break. With a veto, nothing is hurt either; visuals still play.
8. **Owner offline:** log out during a meteor's fall. Visual only: no damage, no crater, no shockwave.
9. **Seen from far:** a second player 300-500 blocks away sees the star, ball or rock, trails, impact and dust, and hears the follow sounds faintly.
10. **Relog:** relog mid-fall. No cinematic restarts. The object reappears at the right point of its path within 5 ticks. The recharge is kept.
11. **`/kill @e[type=skyforce:meteor]` mid-fall:** the rock and its trail vanish at once. No impact.
12. **Missing assets:** remove `meteor_rock` / `jupiter_station`, or the space textures. No purple-black squares: blackstone boxes, a box station and fallback textures are used. No crash.
13. **explosionScale 2:** craters and danger zones double (cannon P5 crater 40, zone 56). Object sizes are unchanged.
