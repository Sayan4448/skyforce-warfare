The polish module V4 work is done: `compileJava` passes and everything is in one commit. Nothing has been tested in game yet.

**(1) Branch and worktree**
- Branch: `worktree-wf_e056d31f-20b-4`, commit `6fbb8e8`, on top of `3bbec21`.
- Worktree: `C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_e056d31f-20b-4`

**(2) Files**
New (all under `src/main/java/com/craftostudio/skyforce/`):
- `weapon/client/TracerRenderer.java`
- `weapon/client/TracerRenderTypes.java`
- `ground/client/GroundCamera.java`

Modified:
- `weapon/client/WeaponClientSetup.java` (`jet_bullet` now uses `TracerRenderer`)
- `weapon/Targeting.java`
- `weapon/TvMissileEntity.java`
- `weapon/client/TvMissileControl.java`
- `weapon/client/WeaponInput.java`
- `ground/GroundVehicleEntity.java`, `ground/TurretVehicleEntity.java`, `ground/MuleEntity.java`
- `ground/HydreEntity.java`

I did not touch `BombRack`, `WeaponHud`, registries, config, sounds or `util`. No new sounds were added.

**(3) Design and controls (no new keys)**

*Jet gun tracers.* `skyforce:jet_bullet` is used by the jet gun, the heavy gun and the Hydre flak. Before, it drew IA's 0.25-block sprite lit by world light, so Sayan couldn't see it. It now draws, full bright:
- a soft additive orange glow facing the camera;
- a hot yellow-white core;
- an orange streak along the flight path, up to 7 blocks long, that never reaches back past the muzzle.
- **Minimum size:** the glow radius is `max(0.35, distance × 0.011)`. A round seen along its path (from the cockpit, or from behind the jet in 3rd person) stays a clear dot as it flies away.
- **Close to the camera:** the tracer fades in over the first 3 blocks, so a round leaving the cockpit doesn't flash a huge disk.
- **Range:** visible up to 256 blocks, frustum-tested with a box that covers the streak.
- **Smoother flight:** the client only gets the round's position every 2 ticks, with speed capped at 3.9 per axis, so it stuttered. The head is now extrapolated from the last two positions the server sent (capped at 3 ticks ahead).
- **Render types:** position-colour, no texture, depth tested, no depth write, double-sided, drawn to the item-entity target (composites properly with Fabulous graphics).

*Tank 3rd-person camera* (Rhino, Hydre, Taureau, Mule). `GroundCamera` handles `ViewportEvent.ComputeCameraAngles` at HIGH priority:
- The camera orbits a pivot above the hull: hull height + 2.0 for the turret tanks, + 1.0 for the Mule (new `GroundVehicleEntity.cameraPivotHeight()`).
- Distance is the same as before: 4 + `getZoom()`.
- Past 12° of looking up, only the view turns. The camera stays behind the vehicle, so it no longer drops into the ground and ends up inside the hull.
- Terrain still shortens the distance (8-corner probe, like vanilla), pulling the camera towards the pivot, which is above the hull.
- A roof, tree or tunnel above the crew lowers the pivot to just under it.
- Front view (F5 twice) works the same way.
- The camera is moved through `Camera.setPosition` by reflection (`ObfuscationReflectionHelper`, SRG `m_90584_`). If that fails, it logs once and leaves the vanilla camera.

*TV missile.*
- **Detonate:** F or right click now sets DETONATE on every message from the press until the missile is gone. The server records it before the rate limit and the queue, and detonates at the first tick once armed. Pressing F during "ARMING" now detonates as soon as the missile is armed instead of doing nothing.
- **Release:** RELEASE is honoured before the rate limit, and the client repeats it for up to 10 ticks after leaving the camera.
- **Stall tolerance:** the `seq > lastSeq + 64` window is gone; only `seq > lastSeq` is required, and tokens still bound the rate. A server freeze no longer cuts the pilot off for good.

*Line of sight.* `Targeting.hasLineOfSight` now walks the blocks itself (`BlockGetter.traverseBlocks`, same per-block test as `clip`). An unloaded chunk counts as blocked, so it never loads chunks on the server thread. Same rule as `RemoteAim`.

*Lock range.* New `Targeting.lockRange(target, viewChunks)` and `searchRange(viewChunks)`:
- The range is `min(220, view distance × 16 − 12, highest tracking range of the target and its passengers × 16 − 12)`, never below 24.
- Air lock (`WeaponInput`) uses the client's `options.getEffectiveRenderDistance()`.
- The Hydre radar (server) uses the server view distance.
- The server's loose claim check (220 × 1.25) and the hold range of an existing lock are unchanged.
- Expected values: monsters about 116 blocks; jets and players about 148 at view distance 10; 220 only at view distance 15 or more.

**(4) New lang keys:** `{}`

**(5) Integration requests**
1. **Cinema module:** if your scene camera repositions the camera in `ComputeCameraAngles` while the player sits in a ground vehicle, register at NORMAL or LOW priority so it runs after `GroundCamera` (HIGH) and has the last word. If you switch the camera entity instead, `GroundCamera` skips on its own.
2. **Smoke blocks lock (when you wire `bombs.SmokeZones`):** the hooks are `Targeting.validClaim` / `hasLineOfSight` (server), `WeaponInput.candidates` (client) and `HydreEntity.tracks` / `targetsInCone`.
3. **Bombs module (`WeaponHud`):** if the HUD shows a lock range, use `Targeting.searchRange(mc.options.getEffectiveRenderDistance())`.
4. **Data module (`docs/CONTROLES.md`):** worth adding that F during ARMING detonates once armed, and that the lock range depends on view distance (about 148 blocks at view 10, up to 220).
5. No registry, config or sound changes are needed. `jet_bullet` can keep `updateInterval(2)`.

**(6) In-game checks and expected results**
1. Faucon in daylight, hold F, 1st person: a stream of bright orange-yellow dots with short streaks, still visible 100+ blocks out over sky and ground. No huge flash at the cockpit.
2. Same in 3rd person behind the jet: dots clearly visible receding ahead of the nose. The same at night (full bright).
3. Fire while turning, watching from the side (second player or F5 front view): streaks follow the flight path and move smoothly, with no 10 Hz stutter. Rounds hitting a wall disappear and are hidden behind terrain. Heavy gun and Hydre flak use the same tracer.
4. Rhino, Hydre and Taureau in F5: look straight up. The camera stays behind and above ground at about 10 blocks (Taureau about 11.5); you see the sky with the tank at the bottom of the screen and never the inside of the hull. Look down: camera above and behind. Back the tank against a wall or hill: the camera shortens towards a point above the turret, not inside the hull. Under a tree or roof: the camera sits under it.
5. Mule in F5 (driver and passenger): same behaviour at about 6.5 blocks.
6. F5 twice (front view) in a tank, looking up and down: no ground clipping. First person is unchanged, and the Taureau zoom on C still works.
7. Missile remote: launch, then press F immediately during "ARMING". It detonates by itself about 0.5 s later. Press F after arming: it detonates on the first press, every time, including on a server under load (e.g. `/tick`-heavy farms or a laggy world).
8. Missile remote, then Shift: "CAMERA OFF", and the missile flies straight on, every time.
9. Lock-on in a jet, view distance 10: a zombie or phantom locks only within about 116 blocks and a jet within about 148, with no flickering lock at the edge. A target behind a hill: no lock. Lock still takes 15 ticks (30 against the Corbeau), and H cycling works.
10. Hydre radar on an aircraft beyond about 148 blocks (view distance 10): no bracket or lock until it comes closer. The lock holds while it stays in sight.
11. Dedicated server: starts with no client-class errors, and locking or the TV missile near unloaded chunks causes no chunk-loading lag spikes.
