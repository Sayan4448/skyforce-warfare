**(1) Branch, checkout, commit**
- Branch: `worktree-wf_02d9b2bc-9d4-6`
- Checkout: `C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_02d9b2bc-9d4-6`
- Commit: `edd1f81`, on top of the architect skeleton `74fab57`.
- `compileJava processResources` passes with no errors or warnings. The log is in `build-log.txt` (gitignored).
- Nothing was tested in game: no runClient or runServer, ports untouched.

**(2) Files** (all under `src/main/java/com/craftostudio/skyforce/guided/`, only my folder)

Stubs replaced, public constructors kept:
- `CruiseMissileEntity.java`, `CruiseMissileRemoteItem.java`
- `MirvMissileEntity.java`, `MirvRemoteItem.java`, `WarheadEntity.java`

New, common code (server-safe):
- `GuidedSetup.java`: channel `skyforce_guided`, fixed message order: 0 = `CruiseControlMessage` (c2s), 1 = `CruiseViewMessage` (s2c), 2 = `MirvCinematicMessage` (s2c).
- `CruiseControlMessage.java`, `CruiseViewMessage.java`, `MirvCinematicMessage.java`
- `GuidedPhysics.java`: move sweep (blocks, fluids, entities) that never loads a chunk, ground height, turn helper.

New, client code (`client/`):
- `GuidedClientSetup.java`, `CruiseMissileControl.java`, `CruiseMissileHud.java`, `CruiseEngineSound.java`
- `GuidedRenderers.java`, `GuidedDraw.java`, `GuidedVisuals.java`, `GuidedCinematics.java`

Client classes are only reached through `DistExecutor` lambdas, as in `SpaceVisualMessage`.

**(3) Design and controls**

*Cruise missile* (`cruise_missile_remote`, `needsTarget` = false, range 256)
- **Launch conditions:** on foot, feet on the ground, one missile in flight per player, and a clear launch path (the first ~5 blocks along the launch direction). If any check fails, a message says why and nothing is charged.
- **Launch:** the missile leaves your eyes with the nose at least 20° up. It flies a 30-step booster phase (faster, half turn rate, big flame and smoke), then cruises at 2.4 b/t.
- **Keys (same scheme as the TV missile):**
  - Z/S (forward/back): pitch.
  - Q/D (left/right): turn.
  - Space: boost (4.4 b/t, turns less, 120 steps of fuel shown as a gauge).
  - F (`SkyKeys.FIRE_PRIMARY`) or right click: detonate.
  - Shift: abort (harmless self-destruct).
- **Arming:** the missile arms after 12 steps (about 20 m). F pressed before that is kept and fires as soon as it is armed. A hit before arming is a dud: no explosion.
- **Netcode:** copied from the TV missile with its V4 fixes:
  - sequence numbers, sender must be the pilot, token bucket, input queue of 4;
  - DETONATE and ABORT are sticky and honoured before the rate limit;
  - no `+64` sequence window;
  - the client predicts with the same `Steer` code.
- **Fail closed:** all of these end in a harmless pop with smoke, never an explosion: no input for 2 s, pilot offline, dead, mounted or in another level, out of signal range, unloaded chunk ahead, world border, 45 s lifetime.
- **Signal range:** `min(256, (min(view, simulation distance) − 1) × 16 − 8)`.
- **Not saved:** the missile is not saved with the world.
- **Warhead:** `SpaceBlast.spec(12)` (radius 12 at power 5, × explosionScale), damage 50, fire 0.05, 24 debris. Owner = pilot.
- **Camera:** banks into turns and widens a little while boosting. The vanilla crosshair, hand, clicks and mouse wheel are blocked while flying.
- **HUD:**
  - pitch ladder that rolls with the bank, and a compass tape;
  - time left, speed, altitude, distance, signal %, warhead power and radius;
  - BOOSTER / BOOST / ARMING states;
  - static and "SIGNAL WEAK" near the edge of the range;
  - a red border when your body is hit;
  - a screen giving the reason when the flight ends.
- **Impact view:** on a hit, the server sends the impact point. If the pilot is outside the blast zone and `CINEMATIC_SPACE` is on, a 3.5 s view of the impact plays after the camera returns.
- **Sound:** a looping engine sound follows every missile (existing `jet_afterburner`).

*MIRV* (`mirv_remote`)
- **Sizes:** `blastRadius` = ring + one warhead radius.
  - Ring = `scaled(8 + 4p)`: 12 blocks at P1, 28 at P5.
  - One warhead = `SpaceBlast.radius(9, p)`.
  - Warhead count = 4 + 2p (6 to 14).
- **Timeline:**
  1. The pad is 7 blocks to your right and 3 ahead, on the surface.
  2. IGNITION, 30 ticks: smoke, flame, `MIRV_LAUNCH` (with a copy heard up to 512 blocks).
  3. ASCENT: straight up, accelerating to 4.5 b/t, leaving a long `CAMPFIRE_SIGNAL_SMOKE` column, until build height + 48.
  4. SPACE, 24 ticks, hidden: it jumps above the target, only once the target area is ticking.
  5. REENTRY at 4 b/t, glowing, with a comet tail, plus a re-entry sound (`METEOR_ENTRY` reused).
  6. SPLIT at 130 blocks above the target, with `MIRV_SPLIT` and a flash.
  7. The bus releases one warhead every 3 ticks, in order around the ring, then burns up.
- **Warheads:** each steers onto its ring point (accelerating to 3.4 b/t, max turn 7°/tick, glow and trail ribbon) and is its own `SpaceBlast` owned by the user (damage 40, fire 0.04). The impacts form a chain. An unloaded chunk or the world bottom removes a warhead without a blast.
- **Saving:** the missile and the warheads are saved with the world and resume.
- **Cinematic** (`MirvCinematicMessage` is sent only when the server says you are outside the zone; the client checks the config and the zone again):
  1. Launch, seen from the ground behind the pad, zooming as it climbs.
  2. High above the target: the bus falls in and releases its warheads.
  3. From the ground outside the zone: the rain of fire.

*Models and visuals*
- `skyforce:cruise_missile`, `mirv_missile`, `mirv_warhead` are scaled from their measured bounds to fixed lengths, whatever unit size the modeler uses: 3.6, 10 (4 when shown as the re-entry bus, nose down) and 1.7 blocks.
- If a model is missing, `skyforce:missile_projectile` is used; if that is missing too, nothing is drawn.
- Glows use `BombRenderTypes` (additive). The ribbon uses `textures/effect/space/warhead_trail.png` if it exists, else the bombs glow texture.
- Far visuals: kinds `CRUISE_MISSILE` and `MIRV` are sent every 4-5 ticks. Within 512 blocks they draw a ghost that keeps moving between messages (only when this client does not have the real entity), with the smoke column for far players, scaled inside the far plane.

**(4) New lang keys**
```json
{"hud.skyforce.cinema.cruise.impact":["CIBLE TOUCHÉE","TARGET HIT"],
"hud.skyforce.cinema.mirv.launch":["LANCEMENT DE L'ICBM","ICBM LAUNCH"],
"hud.skyforce.cinema.mirv.rain":["IMPACT","IMPACT"],
"hud.skyforce.cinema.mirv.split":["SÉPARATION - %s OGIVES","SEPARATION - %s WARHEADS"],
"hud.skyforce.cruise.aborted":["MISSION ANNULÉE","MISSION ABORTED"],
"hud.skyforce.cruise.altitude":["ALT %s m","ALT %s m"],
"hud.skyforce.cruise.arming":["ARMEMENT","ARMING"],
"hud.skyforce.cruise.boost":["BOOST","BOOST"],
"hud.skyforce.cruise.boost_fuel":["BOOST","BOOST"],
"hud.skyforce.cruise.booster":["PROPULSEUR","BOOSTER"],
"hud.skyforce.cruise.distance":["DIST %s m","DIST %s m"],
"hud.skyforce.cruise.dud":["IMPACT AVANT ARMEMENT : PAS D'EXPLOSION","HIT BEFORE ARMING: NO DETONATION"],
"hud.skyforce.cruise.fuel":["PLUS DE CARBURANT","OUT OF FUEL"],
"hud.skyforce.cruise.hurt":["TU ES ATTAQUÉ","YOU ARE UNDER ATTACK"],
"hud.skyforce.cruise.impact":["CIBLE TOUCHÉE","TARGET HIT"],
"hud.skyforce.cruise.keys":["%s/%s tangage · %s/%s virage · %s boost · %s ou clic droit : détoner · %s : abandon","%s/%s pitch · %s/%s turn · %s boost · %s or right click: detonate · %s: abort"],
"hud.skyforce.cruise.signal":["SIGNAL %s%%","SIGNAL %s%%"],
"hud.skyforce.cruise.signal_lost":["SIGNAL PERDU","SIGNAL LOST"],
"hud.skyforce.cruise.signal_weak":["SIGNAL FAIBLE","SIGNAL WEAK"],
"hud.skyforce.cruise.speed":["VIT %s m/s","SPD %s m/s"],
"hud.skyforce.cruise.time":["TEMPS %s s","TIME %s s"],
"hud.skyforce.cruise.title":["MISSILE DE CROISIÈRE","CRUISE MISSILE"],
"hud.skyforce.cruise.warhead":["OGIVE %s/5 (%s m)","WARHEAD %s/5 (%s m)"],
"message.skyforce.cruise.blocked":["Pas de place pour le lancement : vise le ciel dégagé","No room to launch: aim at the open sky"],
"message.skyforce.cruise.busy":["Tu pilotes déjà un missile de croisière","You are already flying a cruise missile"],
"message.skyforce.cruise.dismount":["Descends du véhicule pour piloter le missile de croisière","Get out of the vehicle to fly the cruise missile"],
"message.skyforce.cruise.ground":["Reste au sol pour piloter le missile de croisière","Stand on the ground to fly the cruise missile"],
"message.skyforce.cruise.launched":["Missile de croisière lancé : tu le pilotes","Cruise missile away: you are flying it"],
"message.skyforce.mirv.launched":["ICBM lancé : %s ogives en approche","ICBM launched: %s warheads inbound"],
"message.skyforce.mirv.no_pad":["Pas de place pour le pas de tir ici","No room for the launch pad here"],
"tooltip.skyforce.cruise_missile_remote.keys":["Avant/arrière : tangage · Gauche/droite : virage · Saut : boost · F ou clic droit : détoner · Accroupi : abandon","Forward/back: pitch · Left/right: turn · Jump: boost · F or right click: detonate · Sneak: abort"],
"tooltip.skyforce.mirv_remote.warheads":["%s ogives sur un anneau de %s blocs","%s warheads on a ring of %s blocks"]}
```
The architect's shared keys (`tooltip.skyforce.<id>.desc`, `message.skyforce.space.*`, `tooltip.skyforce.space_remote.*`) and the entity and item names are still needed from the data module as already planned.

**(5) Integration requests**
1. **Data** (lang and `docs/CONTROLES.md`): add the keys above. In CONTROLES:
   - cruise keys: Z/S pitch, Q/D turn, Space boost with fuel, F or right click detonate (works once armed after ~20 m), Shift abort;
   - you must stand on the ground, one missile at a time, about 45 s of flight, signal range limited by the server view distance;
   - MIRV: 4 + 2 × power warheads on a ring, and the danger zone is ring + one warhead.
2. **Modeler-3d:** the size of the units does not matter (models are scaled from their bounds). Nose = +Z, centred. `mirv_missile` is also drawn nose down at 4 blocks as the re-entry bus. `lod0`/`lod1` groups are supported.
3. **Textures:** `warhead_trail.png` is used as a ribbon texture:
   - u runs along the trail (0 = head, 1 = tail);
   - v runs across (0 to 1, ideally bright in the middle and soft at the edges);
   - the code already fades alpha toward the tail.
4. **Sound:**
   - `cruise_boost`: at launch (volume 4, far copy to 256 blocks) and at each boost start (volume 3). A short punchy sound works best.
   - `mirv_launch`: at the pad (volume 8, far copy to 512 blocks). A long sound is fine; use `stream: true`.
   - `mirv_split`: at separation (volume 10, far copy to 512 blocks).
   - `meteor_entry` is reused for the MIRV re-entry, `jet_afterburner` is the cruise engine loop, and `big_explosion` is the warhead impact.
5. **Architect and docs:** constants changed in my stubs:
   - `CruiseMissileRemoteItem.RADIUS_AT_MAX_POWER` 8 → 12, and `range()` = 256.
   - `MirvRemoteItem.RADIUS_AT_MAX_POWER` is now the radius of ONE warhead (9; it was 16 for the whole blast). The MIRV zone comes from `MirvRemoteItem.zoneRadius(p)` / `blastRadius(p)`.
   - No registry or config changes are needed. The real renderers replace the NoopRenderer fallbacks.

**(6) In-game checks and expected results**
1. Cruise remote, standing in the open, right click:
   - the missile lifts off ahead and at least 20° up, and the camera is in its nose;
   - the HUD shows BOOSTER for 1.5 s with a big flame, then a smoke puff where the booster drops off, then cruise;
   - the action bar says "Cruise missile away"; the recharge starts and 1 durability is used.
2. Z/S/Q/D steer smoothly; the camera banks into turns. Space shows BOOST, the fuel gauge empties, the missile is faster and turns less, and the view widens a little.
3. Press F at once (ARMING): it explodes by itself about 0.6 s later. Press F later: it explodes on the first press. The crater grows with power (P5 radius about 12 × explosionScale). If you are outside the zone, a short "TARGET HIT" view plays (unless `cinematicSpace` is off).
4. Fly into a wall right after launch: "HIT BEFORE ARMING: NO DETONATION", no damage, no crater.
5. Shift while flying: "MISSION ABORTED", a harmless pop, the view comes back.
6. Fly beyond the signal range (about 136 blocks at view/simulation distance 10): static and "SIGNAL WEAK", then "SIGNAL LOST" and a harmless pop.
7. Refused launches, with nothing charged:
   - in a vehicle: "Get out of the vehicle…";
   - in mid-air without allow-flight: "Stand on the ground…";
   - under a low roof or tree: "No room to launch…";
   - with one missile already flying: "already flying".
8. Someone hits your body while you fly: red border and "YOU ARE UNDER ATTACK"; you keep flying. Dying ends the flight harmlessly.
9. MIRV at P3 on a block about 150 blocks away (you outside the zone):
   - the ICBM lifts off 7 blocks to your right with a tall lasting smoke column;
   - cinematic shot 1 follows the climb;
   - shot 2 shows the bus falling in, glowing, and dropping 10 warheads one by one ("SEPARATION - 10 WARHEADS");
   - shot 3, from the ground, shows warheads with fire trails hitting a ring of about 20 blocks around the target, one after another.
10. MIRV aimed close to yourself (inside ring + warhead + 6): no cinematic, red DANGER line, the same chain of explosions.
11. Server config explosionScale 2.0: the MIRV ring and the warhead craters double, and so does the cruise crater (tooltip and action bar radius too).
12. A second player 300-500 blocks away (beyond view distance) sees the smoke column, the glowing bus, the warhead trails and the far blast flashes.
13. Protections, PvP off, owner offline: a claimed area or protection mod blocks craters and damage; PvP off spares other players. Log out while the MIRV is in the air: the warheads land without hurting or breaking anything.
14. Save and quit during the MIRV ascent or split, then reload: it resumes. A cruise missile in flight is not restored.
15. Dedicated server: it starts with no client-class errors on the `skyforce_guided` channel.
16. Missing models: before the modeler's bbmodels land, the missiles render as `missile_projectile` scaled to size, without a crash.
