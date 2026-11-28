## Branch and commit
- Branch: `worktree-wf_02d9b2bc-9d4-4`
- Checkout: `C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_02d9b2bc-9d4-4`
- Commit: `a917550`, on top of the builder's `4bdfc55`.
- Build: `compileJava processResources` passed (BUILD SUCCESSFUL, `:compileJava` ran). The log is `build-log.txt`, which git ignores.
- Nothing was launched: no game, no runServer or runClient, and ports 25565/25575 were not touched.
- I edited only module files: `cannon/JupiterCannonRemoteItem.java`, `cannon/client/FollowSound.java`, `cannon/client/PlasmaVisuals.java`, `cannon/client/SceneKit.java`, `meteor/MeteorEntity.java`, `meteor/MeteorRemoteItem.java`, `meteor/client/MeteorVisuals.java`.

## Findings

### 1. FollowSound range fixed at 1x (major): FIXED
- **Verified:** `javap -c SoundEngine` shows the hearing range is computed once, at start: `Math.max(getVolume(), 1.0F) * Sound.getAttenuationDistance()`, then `linearAttenuation` in the play lambda. Ticks only update gain, pitch and position. With the old fade-in start volume, meteor_entry was heard at 1x 256, the cannon fire at 1.25x 256, and orbital_charge at 1x 16 (never heard).
- **Fix:**
  - `FollowSound` now takes an explicit `int range` in blocks.
  - `resolve()` swaps the resolved `Sound` for a copy whose `attenuationDistance = range`. I checked the 1.20.1 constructor `Sound(String, SampledFloat, SampledFloat, int, Type, boolean, boolean, int)` with javap. `SoundManager.EMPTY_SOUND` and `INTENTIONALLY_EMPTY_SOUND` are never copied, because the engine tells them apart by identity.
  - The gain is clamped to 0-1 and still fades in from `full / fadeTicks`. Since `max(v, 1) = 1`, the range is exactly `range`, and there is no full-gain blip at start.
  - `range = 0` keeps the sounds.json distance.
- **Callers:**
  - meteor_entry: gain 1.0, range 896 (the fall starts about 580 blocks from the target).
  - jupiter_cannon_fire: gain 1.0, range 640 (about 275).
  - orbital_charge (world charge hum): its own gain 0.8 and range 576, so it is now audible.

### 2. Shockwave ignores the main blast's veto and disarm (minor): FIXED
- **Verified:** `SpaceBlast.start` runs `tick()` synchronously, which calls `armed()`. That asks the DESTROY veto at R, or disarms when the owner is offline, so `armed()` is already decided when `start` returns.
- **Fix:**
  - `blastArmed = SpaceBlast.start(...).armed()`.
  - `shockwave()` returns at once when `!blastArmed`, so an owner who comes back within the 30 ticks cannot trigger it.
  - The shockwave's own KEEP veto at 2.6R and the per-tick owner check are kept.
  - No save is needed: a reload after the impact discards the entity (the `impacted` flag).

### 3. Meteor debris lands in protected areas (minor): CONFIRMED; it is architect code, so raised as an integration request, with a mitigation
- **Verified:** `throwDebris` sets only `dropItem = false`, so the falling blocks are placed on landing. javap confirms 1.20.1 has `public void disableDrop()`, which sets `cancelDrop`: the block is then discarded instead of placed.
- I did not edit `SpaceBlast`.
- **Mitigation in the module:** meteor debris lowered from `min(256, 40+36p)` to `30 + 26p`, so 56 / 82 / 108 / 134 / 160 for P1-P5.

### 4. Ring texture UVs wrong (minor): FIXED
- **Verified the textures:**
  - `bombs/ring.png` is 64x256, a band along U peaking at u≈0.8 and flat along V. On a square sprite it is a straight line about 0.7r off-centre.
  - `effect/ring.png` is 128x16 with its profile along V. V4's `OrbitalEffectRenderer.annulus(radialU=false)` uses it with U around the ring.
- **Fix:**
  - PlasmaVisuals: the ring sprite is replaced by a rim-lit shell sphere, `DRAW.sphere(glow(SHELL), p, r*1.12, 8, 16, age*0.04, rim 1.0, 0.6, 0.85, 1.0, 0.9)`.
  - `SceneKit.halo`: U is now around the ring (`s*6/segments`) and V goes from 0 (inner) to 1 (outer).
  - `FxDraw.ring` with `bombs/ring.png` (U across) was already correct and is unchanged.

### 5. Tooltip and action-bar "radius" show the danger zone (minor): FIXED inside the module
- **What changed in both remotes:**
  - `blastRadius(int)` is the crater radius again.
  - New `public float dangerRadius(int)`: cannon crater × 1.4, meteor crater × 2.6.
  - `inDangerZone` is overridden to use `withinDanger(..., dangerRadius(power))`, so the server's cinematic decision is unchanged.
  - `appendHoverText` calls super, then replaces the line whose `TranslatableContents` key is `tooltip.skyforce.space_remote.warning` with `floor(dangerRadius) + 6`. Without this, the warning would show the crater + 6, which is unsafe.
- The client re-check still uses `PlasmaBallEntity.dangerRadius` and `MeteorEntity.dangerRadius` from the crater radius sent with the visual.

## New lang keys
None added by these fixes. The builder's set is unchanged:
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

## Updated integration requests
- **architect:**
  1. In `SpaceBlast.throwDebris`, add `block.disableDrop();` after `block.dropItem = false;` (line 440), or check `mayEdit` at the landing position.
  2. Add `public float dangerRadius(int power) { return blastRadius(power); }` to `SpaceRemoteItem`, used by `inDangerZone` and the tooltip warning. The two remotes already declare the same signature, so they become overrides. Their `inDangerZone` and `appendHoverText` overrides can then be deleted.
- **sound:** follow sounds no longer depend on `attenuation_distance`; the ranges are in code (meteor_entry 896, cannon fire 640, charge hum 576). Keep meteor_entry `stream: true`, about 8-12 s. `plasma_impact` and `meteor_impact`: keep `attenuation_distance` ≥ 160, as before.
- **data/docs (`CONTROLES.md`):** the tooltip "radius" is the crater. The "stay more than N blocks" warning is the hurt zone + 6: cannon 1.4 × crater, meteor 2.6 × crater (shockwave).

## Remaining risks
- Nothing was tested in game.
- The `Sound` copy depends on the 1.20.1 constructor (verified with javap).
- The tooltip fix matches on the translation key. If the architect renames that key, the warning silently falls back to crater + 6.
- Debris can still land in claims until the architect applies `disableDrop`.
- The Fresnel shell texture has a low base alpha (about 0.25), so the rim may look subtle; tune its alpha in game. It adds 128 quads per ball (32 balls maximum), which is negligible.

## In-game checks (changed items; the others are as in the builder report)
- **2. Cannon P5, target 15 blocks away:** tooltip and action bar show "radius 20". Warning "more than 34 blocks". No cinematic and a DANGER line inside 34.
- **4. Meteor P5:** tooltip shows "radius 30". Warning "more than 84". About 160 falling-block debris at most. The roar is heard from the start of the entry and gets louder as the rock comes down.
- **5. Meteor P5, user 50 blocks away:** no cinematic and a DANGER line (zone 84).
- **7. Protection veto on the meteor:** no crater, no damage, and no shockwave throw (mobs 1.2-2.6R away stay put).
- **8. Owner offline at impact, back within 1.5 s:** no shockwave.
- **9. Second player 300-500 blocks from the target:** hears the meteor roar, and the cannon fire faintly, near the end of the fall. The shooter, 60-120 blocks from the target, hears the charge hum from the star.
- **New, plasma ball:** a blue rim glows at the silhouette and no straight bright stripe sweeps across the ball.
- **New, cinematic:** the muzzle charge rings are soft bands with notches that rotate around them, with no hard edges.
- **13. explosionScale 2:** cannon P5 tooltip radius 40, zone 56, warning 62.
