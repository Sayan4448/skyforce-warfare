I checked all four findings and fixed all four. Finding 1 rests on a wrong premise, but the aiming problem it describes is real. `compileJava` passes (`BUILD SUCCESSFUL`, the task ran) and everything is in one commit. Nothing has been run in game.

**Branch and commit:** `worktree-wf_e056d31f-20b-4`, commit `3fa79d2`, on top of `6fbb8e8`. Worktree: `C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_e056d31f-20b-4`

**Findings**

1. **GroundCamera, 3rd-person aim (major): FIXED, with a correction.**
   - The premise is wrong. The 1.20.1 code (`Gui.renderCrosshair`, checked with javap) draws the crosshair only in first person. Immersive Aircraft and SkyForce draw none either. So there is no crosshair in 3rd person, before or after V4.
   - The real problem: with vanilla's camera the screen centre stayed within about a block of the gun line. GroundCamera moves it 5 to 10 blocks off (the finding's maths checks out), and there was no aiming aid at all.
   - Fix: new `ground/client/GunSight.java`. For the Rhino and Hydre gunner in 3rd person, it draws a small aiming dot with four ticks on the main gun's real line. The Taureau is left out (shells arc; it keeps its impact marker).
   - The dot sits on the gun line at the distance of the first block or entity in the way, up to 150 blocks. Shells and bullets are ignored, so the gun's own rounds never catch it. In open sky it uses the Hydre's radar target distance, otherwise 150. That distance is refreshed every tick and the dot is redrawn every frame.
   - New `TurretVehicleEntity.gunLine(partialTick)` gives the main gun's line, smoothed between ticks. The main gun is the first gun mounted (Rhino cannon, Hydre twin autocannons).
   - Nothing is hidden, since vanilla draws no crosshair in 3rd person.

2. **Targeting.lockRange, horizontal vs 3D (major): FIXED.**
   - Confirmed with javap: `ChunkMap$TrackedEntity.updatePlayer` compares only horizontal distance (x² + z²) against min(entity tracking range, view × 16).
   - New `Targeting.inLockRange(from, target, viewChunks[, factor])`: the horizontal distance must be within `lockRange` (tracking range − 12) and the 3D distance within `LOCK_RANGE` (220). The factor scales both.
   - Used in `WeaponInput.candidates`. Its search box is now ±searchRange horizontally and ±`LOCK_RANGE` vertically, and the angle is checked within `LOCK_RANGE`.
   - Also used in `HydreEntity.tracks` (factor 1.1 on both checks) and `targetsInCone`. The cone search box now extends along the aim to `min(LOCK_RANGE, reach / cos(steepest line in the cone))`.
   - Javadoc for `lockRange` and `searchRange` now says they are horizontal.

3. **GroundCamera MIN_DISTANCE (minor): FIXED.** The 0.5 minimum is removed; the camera uses the 8-corner probe distance as vanilla does. A minimum only ever applied when a block was hit closer than 0.5, which is exactly what pushed the camera into the ceiling.

4. **TracerRenderer, two batch flushes per round (minor): FIXED.**
   - Confirmed with javap: `BufferSource.getBuffer` calls `endBatch` on the previous type whenever the type changes.
   - `GLOW` and `CORE` are replaced by one type, `TracerRenderTypes.TRACER`, which blends premultiplied colours (src + dst × (1 − src alpha)). Glow vertices carry alpha 1/255, which makes them additive; the vanilla `position_color.fsh` (checked) throws away pixels with alpha 0. Streak and core blend exactly as the old translucent type did.
   - Consecutive rounds now share one batch. With Fabulous graphics the glow is now purely additive; the old additive mode wrote alpha and slightly darkened the background.

**New lang keys:** `{}`

**Remaining risks**
- The gun sight aims at what the gun line actually touches. When the line passes just beside a jet, the dot sits at the radar distance or 150 blocks, then snaps onto the jet once the line crosses it. No lead is computed.
- The dot is positioned from the gun mount; the twin autocannon barrels sit slightly to each side of it, which is negligible at range.
- `gunLine` relies on the main gun being mounted first in each `updateMounts` (true for Rhino, Hydre and Taureau).
- The single tracer type changes blending; colours should match except the Fabulous glow note above.
- Lock range is now longer for high targets: up to 220 blocks in 3D against about 148 horizontally at view 10. Worth adding to `docs/CONTROLES.md` (integration request 4 from the builder).
- The batching fix helps only when rounds are drawn one after another. They are, since entities are drawn in spawn order, but any other entity drawn between two rounds still forces a flush.

**In-game checks**
1. Rhino and Hydre in F5, as gunner: a white dot with four ticks marks where the gun points. Look up 45 to 80° in the Hydre: the dot sits below the screen centre and the flak passes through it. Put the dot on a jet and the proximity fuse bursts. Swing the turret: the dot trails the view as the turret catches up and moves smoothly. Facing a wall or hill, the dot sits on the surface where the rounds land.
2. Taureau in F5: no dot, impact marker unchanged. First person: no dot, vanilla crosshair. Mule: no dot.
3. Under a 1-block roof or tunnel in F5, looking down: the camera never goes inside the ceiling and you cannot see the rooms above.
4. Hydre at view distance 10, jet circling 100 blocks above: brackets and lock happen out to about 148 blocks horizontally (not about 109 as before). Jet attacking a Rhino from 80 blocks up: lock out to about 148 horizontally. Lock never starts on a target beyond 220 in 3D.
5. Tracers in daylight, at night and with Fabulous: same look as before (orange glow, yellow-white core, streak). Long bursts from several jets plus flak cost fewer frames than before (F3 or a profiler).
6. All of the builder's checks 1 to 11 still apply.

The user request relayed with this run (Jupiter zoom and ring-and-explosion animation, adjustable power while sneaking, existing sound effects instead of Eleven Labs) is outside this polish-fix step. Nothing here touches it; it still needs its own work.
