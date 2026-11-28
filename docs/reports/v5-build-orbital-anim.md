## (1) Branch, checkout, commit
- Branch: `worktree-wf_02d9b2bc-9d4-3`
- Checkout: `C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_02d9b2bc-9d4-3`
- Commit: `baa0788` ("orbital-anim V5: orbital cinematic redone ...")
- `.\gradlew.bat compileJava processResources --no-daemon` gives BUILD SUCCESSFUL. Nothing was run in game. No server code changed.

## (2) Files
All paths are under the checkout above.
- `src\main\java\com\craftostudio\skyforce\orbital\client\SpaceScene.java`: rewritten. It is the V5 space scene.
- `src\main\java\com\craftostudio\skyforce\orbital\client\OrbitalCinematic.java`: rewritten.
  - It now has 3 shots: RingShot, ImpactShot and GroundShot. GroundShot is unchanged from V4.
  - `start(OrbitalVisual)` keeps the same signature and the same danger-zone guard.
- New textures in `src\main\resources\assets\skyforce\textures\effect\cinema\`:
  - `jupiter_ring.png`, 256x64. U is the radius, V goes around. Alpha is the density.
  - `energy_core.png`, 128x128
  - `spark.png`, 32x32
  - `trail.png`, 64x16
  - `mc_planet.png`, 128x16: an atlas of 8 block tiles (water, grass, sand, snow, stone, forest, ice, cloud)
- `docs\cinema-textures-v5.py` generates all 5 textures (numpy + PIL, fixed seeds). I looked at every texture.
- `docs\orbital-v5-preview.py` is the offline ray tracer. It uses the same constants, core path and camera math as the Java (keep them in sync).
- `docs\shots_v5_orbital_preview.png` is its output: 24 frames, from age 0 to 67.

## (3) Design
Everything is timed on the strike age (`OrbitalVisual.renderAge`). The server timeline is unchanged.

**Scene layout** (units are about blocks):
- Jupiter sits at the origin with radius 1000. Its poles and belts are tilted 15° with the ring.
- **The ring:**
  - Size: from 1.30 to 2.35 × Jupiter's radius, with 256 × 8 quads.
  - Look: textured, with a dusty inner ring, a dense ringlet ring, a dark gap, an outer ring with a thin gap, and an outer ringlet.
  - Light: the sunlit face shows at full brightness and the back-lit face at 55 %.
  - Shadows: Jupiter's shadow falls on the ring (per vertex). The ring's shadow falls on Jupiter: a ray goes from each vertex to the ring plane and uses `ringDensity()`, which mirrors the texture profile.
  - Render type: alpha blended. It is defined privately in `SpaceScene.Types`, because `CinemaRenderTypes` has no translucent type.
- Io and Europa are kept in the background.
- **The blue Minecraft planet** is made of real blocks:
  - About 7,000 visible block faces plus about 3,800 cloud faces, built once per session.
  - Terrain: 3D value noise gives oceans, grass, forest, sand coasts, stone and snow mountains, and ice caps. Clouds are a layer of blocks.
  - Faces are shaded from the sun. The tile texture uses nearest filtering.
  - There is a blue rim atmosphere glow.
  - From far away (less than 2° on screen) it is drawn as a smooth sphere with the same colours, plus a glowing dot halo.

**The core:**
- **Birth:**
  - 54 sparks gather from age 0.5 to 11. 40 spiral in from around the birth point; 14 slide in along the race track.
  - The core grows from age 4 to 11, then pops on ignition with a shockwave on the ring.
- **Laps:**
  - The race track is the ring's dark gap, at radius 1914.
  - The speed grows as ω0·e^(kt), from a first lap of about 12 ticks (0.6 s) to a last lap of about 3.4 ticks (0.17 s).
  - It runs exactly 7.25 laps between age 12 and 56, so it is born on the near side of the ring and leaves at angle 0.
  - Laps end at ages 24, 31.5, 37.7, 42.9, 47.5, 51.5 and 55.2.
- **Trail:** a camera-facing ribbon over the last 2 ticks of the path, so its length grows with the speed. Its brightness also grows with the speed.
- **Charged track:** a glow on the track that grows brighter lap after lap.
- **Core look:** spinning plasma body, halo, a streak stretched along the on-screen velocity, a hot centre, and a thin horizontal lens streak.
- **Release:** at age 56 the core leaves on the ring's tangent, at 3,582 units per tick.
  - It flies straight to the hit point, less than 1° off the tangent.
  - The hit point is on the planet's face that both Jupiter and the impact camera see.
  - The hit happens at age 63 (`OrbitalTimeline.BEAM_LAND`), the same moment the beam lands in the world.
- **Impact:**
  - Flash and camera shake.
  - A shockwave band spreads over the planet's surface and is hidden past the edge of the disc.
  - The trail collapses into the impact point.
- **Power 1-5** scales the core, the trail, the sparks and the flashes (0.91× at level 1 up to 1.15× at level 5).
- **Additive glows put their strength in the colour, with alpha 1.** The scene shader discards fragments below 0.1 alpha. Without this, faint glows would be cut off with a hard edge.

**Shots:**
1. **RingShot** (age 0 to 57, one continuous camera move):
   - Close on the birth point in the ring gap, with Jupiter's face behind.
   - From age 5 to 20, a constant-ratio pull-back. The aim moves from the core to the ring's centre.
   - Then a slow wide arc that shows the whole ring: 28° of azimuth, 22-27° of elevation, distance 5000 to 4400.
   - The core disappears behind Jupiter on each lap.
   - Fades in from black over 8 ticks, then a hard cut.
   - Captions: "JUPITER'S RING - CORE FORMING" before age 12, then "CHARGING - POWER n/5 - LAP x" with a live lap counter that ends at LAP 8.
2. **ImpactShot** (age 57 to 64):
   - The camera sits beside and slightly past the blue planet, which fills the left of the frame. Jupiter, with its ring edge-on, sits at the right.
   - The core streaks in as a light line from Jupiter and hits at 63, then shake, then a white fade.
   - Caption: "FIRE".
3. **GroundShot:** unchanged (beam, then dome; fades in from white).

**Kept from V4:**
- No cinematic when the shooter is within radius + 4 of the target. This is checked again on the client.
- Shift skips, and getting hurt aborts (CinematicDirector).
- The far visual in `OrbitalVisuals` is unchanged.
- The `cinematicOrbital` client config still turns the cinematic off.
- Shot caps are 150 and 40 ticks, so the space part stays whole on a server down to about 8 TPS.

## (4) New lang keys
```json
{"hud.skyforce.cinema.orbital.form": ["ANNEAU DE JUPITER - LE CŒUR SE FORME", "JUPITER'S RING - CORE FORMING"],
 "hud.skyforce.cinema.orbital.laps": ["CHARGE - PUISSANCE %s/5 - TOUR %s", "CHARGING - POWER %s/5 - LAP %s"]}
```
`hud.skyforce.cinema.orbital.link` ("SATELLITE UPLINK") is no longer used and can stay. `.fire` and `.impact` are reused.

## (5) Integration requests
- **data:** add the 2 lang keys above (fr_fr and en_us).
- **docs owner:** the "Cinematic" bullet in `docs/orbital-timeline.md` still describes V4 (approach 0-22, rings around the satellite). New text: "age 0-11 sparks gather into a core in Jupiter's ring gap; 12-56 7.25 laps around Jupiter, faster and faster; 56 released on the tangent; 57-64 hits the blue Minecraft planet at 63 (beam landing); then the ground shot."
- **textures role:** this cinematic does not use `textures/effect/space/jupiter_ring.png` or `energy_core.png`. It uses its own copies in `textures/effect/cinema/`, so it does not depend on that role.
- **architect (optional):**
  - `SpaceScene.Types.translucent(tex)` could move to `CinemaRenderTypes.translucent()`.
  - `SpaceScene.BluePlanet` (the voxel planet, package-private) could move to a shared `cinema/client` class, so cannon-meteor and others can reuse the same blue Minecraft planet.

## (6) In-game checks
1. `cinematicOrbital` on. Stand on the ground, at least radius + 4 blocks from the target. Right-click a block about 60 blocks away with `skyforce:orbital_remote`. Expected:
   - Black fade-in.
   - Close-up: Jupiter's banded face behind a receding ring plane. Cyan, white and gold sparks stream into one point of the dark gap, with the "CORE FORMING" caption.
   - At about 0.55 s, a flash and a small cyan shockwave on the ring as the core ignites.
   - The camera pulls back until Jupiter and the whole tilted ring are in frame, at about 1 s.
2. The caption becomes "CHARGING - POWER n/5 - LAP 1".
   - The blue-white core races around Jupiter in the dark gap with a light trail, passing behind the planet each lap.
   - The laps clearly speed up. The counter reaches LAP 8 at about 2.8 s.
   - The track glows brighter blue as it charges.
   - Jupiter's shadow darkens the ring on its far side, and the ring casts a dark band on the planet.
3. At about 2.8 s the core leaves the ring on its tangent and dives away. Hard cut.
4. Impact shot:
   - A large block planet at the left (blue oceans, green and dark-forest continents, sand coasts, grey and snow mountains, ice caps, block clouds). A tiny Jupiter with its ring edge-on at the right.
   - The core streaks in as a light line and hits the planet's visible right side at 3.15 s, the same moment the beam lands in the world.
   - Flash, shake, a shockwave spreading over the surface, "FIRE", then a white fade.
5. The ground shot is unchanged: beam, then dome, until it fades.
6. Shift skips at any moment, and taking damage stops the scene.
7. Firing within radius + 4 gives no cinematic and shows the red DANGER line.
8. Power 1 vs 5: the core, trail and flashes are visibly smaller at power 1.
9. `cinematicOrbital` off: no cinematic.
10. A second player 300-500 blocks away sees only the far visual, with no cinematic.
11. Performance: at most a short one-time hitch when the first orbital cinematic of the session starts (the block planet is built then). After that it should be smooth.

**Not verified in game:** the translucent ring render type, the voxel planet, and how the additive glows look on screen. They are only checked by compiling and by the offline preview.

