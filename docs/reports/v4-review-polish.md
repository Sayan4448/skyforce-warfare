{
  "findings": [
    {
      "file": "src/main/java/com/craftostudio/skyforce/ground/client/GroundCamera.java",
      "line": 65,
      "severity": "major",
      "title": "In 3rd person the crosshair no longer shows where the turret guns fire: rounds pass 5 to 10 blocks off the crosshair when the Hydre looks up",
      "evidence": "The turret aims along the gunner's look direction from the turret (TurretVehicleEntity.aimTurret uses gunner.getXRot/getYRot). In 3rd person, the only aiming aid for the Rhino and the Hydre is the vanilla crosshair at screen centre. TurretHud draws a projected marker only for the Taureau, and nothing cancels the CROSSHAIR overlay. Vanilla placed the camera on the view line through the eye, so the centre ray ran within about 1 block of the guns. GroundCamera places the camera at pivot - D*dir(max(pitch,-12)): the pivot is bbHeight+2 (Hydre 4.4, about 2 blocks above the barrels, TURRET_Y = 1.95) and D = 4 + TANK*4 = 10. Past 12 degrees the camera stays put while the view turns. The gun line then runs below the screen-centre ray by about D*sin(pitch-12) + 2*cos(pitch): 4.8 blocks at 30 degrees, 6.9 at 45, 9.6 at 80. The gun lines are parallel to the centre ray, so the error stays at that size at any range: about 8 degrees at 50 blocks. The Hydre is the anti-aircraft vehicle: MAX_ELEVATION is 85 and its flak fuse is FUSE_RADIUS 3.5 plus half the target width. A gunner who keeps a jet on the crosshair in 3rd person misses, and the proximity fuse never triggers. The radar cone is also centred on aimDirection(sam), not on the crosshair. The Rhino (elevation up to 20) gets the smaller part of this error, about 2 blocks even when aiming level.",
      "fix": "In 3rd person, give the turret gunner a reticle where the guns really point. Raycast from muzzle(gun) along aimDirection(gun) to the first block or entity (or to about 150 blocks). Project that point with TurretHud.project and draw it. Hide the vanilla crosshair for turret gunners while the camera is detached. Another option: keep the camera on the actual view line through a point near the guns, as vanilla does. Then deal with the ground clip by shortening the distance and raising the pivot, not by decoupling the placement pitch from the view pitch."
    },
    {
      "file": "src/main/java/com/craftostudio/skyforce/weapon/Targeting.java",
      "line": 178,
      "severity": "major",
      "title": "lockRange checks a horizontal tracking limit against the 3D distance, so lock range is cut well below what the client tracks for high targets (Hydre AA, jets attacking ground targets)",
      "evidence": "javap of ChunkMap$TrackedEntity.updatePlayer (47.3.0): it takes d = player.position - entity.position, compares only d.x*d.x + d.z*d.z against min(getEffectiveRange(), viewDistance*16)^2, and ignores Y. lockRange returns min(view*16-12, tracking*16-12), clamped to 24..220. All three callers compare that value with the 3D distance: Targeting.angleTo (WeaponInput.candidates line 357), HydreEntity.tracks line 402 and targetsInCone line 428. At view 10 the limit is 148 3D. A Hydre aiming at a jet 100 blocks above it can then lock only within sqrt(148^2-100^2), about 109 blocks horizontally. The gunner's client still tracks and shows that jet out to 160 horizontally. In V3 the server radar locked out to 220 3D. A jet 80 blocks above a Rhino can lock it only within about 124 horizontally, against 160 tracked. The contract asks for a lock range consistent with the tracking distance, and tracking is horizontal.",
      "fix": "Split the check. Require horizontal distance <= min(view*16, tracking*16) - TRACK_MARGIN, which is the tracking rule. Separately require 3D distance <= LOCK_RANGE. Add a helper, for example Targeting.inLockRange(Vec3 from, Entity target, int viewChunks), and use it in WeaponInput.candidates, HydreEntity.tracks (with the 1.1 factor on both terms) and HydreEntity.targetsInCone. Keep the search box at the full horizontal reach."
    },
    {
      "file": "src/main/java/com/craftostudio/skyforce/ground/client/GroundCamera.java",
      "line": 67,
      "severity": "minor",
      "title": "The 0.5-block minimum camera distance pushes the camera inside blocks under a low roof: x-ray through 1-block ceilings",
      "evidence": "freeDistance returns the hit distance of the 8 probe corners, as vanilla getMaxZoom does. Then `Math.max(MIN_DISTANCE, ...)` (MIN_DISTANCE = 0.5, line 39) moves the camera past the hit whenever the hit is closer than 0.5. Vanilla has no such floor. A roof lowers the pivot to 0.3 below the ceiling (line 60). When the gunner looks down, `away` points up and back: the top probe corners hit the ceiling at about 0.2/sin(pitch), which is 0.23 at 60 degrees. The camera is forced to 0.5, about 0.43 above the pivot, so about 0.13 inside the ceiling block. Inside an opaque block its own faces and the culled faces of the blocks around it are not drawn, so the player sees the rooms or players above. The same happens when the pivot falls back to the eye (room <= 0) next to a block.",
      "fix": "Do not floor the distance past a hit. Use the probe distance as vanilla does, minus a small epsilon. If you need a minimum, apply it only when the probes found no block within it. Otherwise fall back to the pivot or eye position."
    },
    {
      "file": "src/main/java/com/craftostudio/skyforce/weapon/client/TracerRenderer.java",
      "line": 111,
      "severity": "minor",
      "title": "Each tracer forces two batch flushes, so a burst of gunfire costs hundreds of draw calls per frame",
      "evidence": "render() asks for GLOW (line 111) and then CORE (line 113) for every round. Neither type is in the BufferSource fixed buffers. javap of MultiBufferSource$BufferSource.getBuffer: when the type differs from lastState and lastState is not a fixed buffer, it calls endBatch(lastState). So GLOW is flushed when CORE is requested, and CORE is flushed when the next round asks for GLOW. Each flush is a buffer end and upload, a shader and blend setup, and an item-entity framebuffer bind under Fabulous. JetGun fires one round every 2 ticks per gun and HeavyGun one every tick. A round lives about 50 ticks: AbstractHurtingProjectile inertia 0.95 from 5 blocks/tick until BulletEntity discards it at speed^2 < 0.1. One firing jet therefore keeps 50 to 100+ rounds alive, which means 100 to 200+ draw calls per frame. Several jets plus Hydre flak in a dogfight multiply that.",
      "fix": "Batch the tracers. One way: in render(), only record each round's head, axis, distance and fade, and draw them all in one RenderLevelStageEvent pass (for example AFTER_PARTICLES), with one getBuffer per type. Another way: draw glow and core with a single render type, so consecutive rounds share one batch."
    }
  ]
}
