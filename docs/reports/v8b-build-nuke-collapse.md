The nuke changes and the new collapse are in, and `compileJava processResources` passes. Nothing was tested in game.

Branch `worktree-wf_20e854ec-367-2`, worktree `C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_20e854ec-367-2`, commit `aa2f90d`.

What changed:
- **Flattening (`bombs/NukeBehavior.java`):** once the crater is done, a budgeted column pass removes every breakable block within kill radius r, from ground zero up to 40 blocks high. It uses the same gates as the crater (`mayEdit` + FakePlayer, `remove` with no drops, loaded chunks only). The scorch step now runs after this pass, so the V7 wide shallow irradiated floor stays. Progress is saved in NBT (`FlatDone` / `FlatNext`). At the end it starts a collapse watch on the ring at r.
- **Look (`bombs/client/BombVisuals.java`):** the V7 cloud already had the rising fireball, toroidal cap, condensation rings, stem and dust skirt. I tuned it rather than rewrote it:
  - flash lasts longer, with a 3-tick white-out;
  - fireball stays visible 200 ticks instead of 160;
  - darker, sooty stem;
  - base surge goes out faster and farther (2.4 r).
- **Collapse (new `bombs/Collapse.java`):** a ring from radius−1 to radius+4 is scanned in memory, at most 400 checks per tick, also limited by BlockBudget and the heightmap. A block counts as hanging if it has air below and no solid horizontal neighbour with ground within 3 blocks under it. It cracks for 30 ticks (crack overlay, particles, sound), then falls as a FallingBlockEntity with `disableDrop()`. When one falls, the blocks above and beside it are checked again.
  - Gates: owner online (otherwise the job is dropped), `mayEdit` checked when it starts cracking and again before it falls.
  - Skipped: blast-proof blocks, block entities, fluids, leaves, unbreakable blocks.
  - Limits: 1500 falls per job, 16 jobs at once.

**Outside the files you named:** collapse has to start "after any SkyForce explosion", so I added one hook line each in `bombs/Crater.java` (all crater bombs, nuke wide crater included), `space/SpaceBlast.java` and `orbital/OrbitalStrikeEntity.java`. Each fires only when the crater actually finishes, so config/owner/veto gates are already passed.

No new lang keys:
```json
{}
```

Risks:
- Collapse jobs are not saved; a server restart drops pending ones.
- Cave roofs inside the ring can cave in and cascade (capped by the ring limit and 1500 falls).
- The nuke's wide ring at 3r (max nukeRadius 96 gives a 288-block ring) can take tens of seconds to scan.
- The longer camera flash also reaches far viewers.
- No automated test for `Collapse.hanging()`.
