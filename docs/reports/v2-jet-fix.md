JET V2 FIXER REPORT

Both findings were real and both are fixed. `compileJava` passes (BUILD SUCCESSFUL in 16s). The game was not launched.

## Branch and commit
- Branch: `worktree-wf_f2747da0-270-1`
- Commit: `e452069` "jet V2 fixes: twin-nozzle flame licks share the single-nozzle budget (alternate on DECREASED), rudder_left/rudder_right hooks for twin fins". Its parent is the builder's `3dc78c2`.
- Worktree: `C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_f2747da0-270-1`
- Files changed:
  - `src/main/java/com/craftostudio/skyforce/jet/JetEntity.java`
  - `src/main/java/com/craftostudio/skyforce/jet/client/JetEffects.java`
  - `src/main/java/com/craftostudio/skyforce/jet/client/JetRenderer.java`
- `build-log.txt` is gitignored and was not committed.

## Findings

**1. Twin-nozzle flame budget doubles on DECREASED: FIXED**
- Confirmed: `Math.max(1, 1/2)` gave 1 lick per nozzle, so a twin jet made 2 licks per tick against the Faucon's 1.
- Fix: `JetEffects.afterburnerFlames(jet, random, nozzle, back, nozzleIndex, nozzleCount)` now splits a per-tick total over the nozzles. The total is 2, or 1 on DECREASED:
  ```java
  int count = total / nozzles + (Math.floorMod(nozzleIndex - jet.tickCount, nozzles) < total % nozzles ? 1 : 0);
  if (count == 0) return;
  ```
- `JetEntity.emitNozzleParticles` now loops by index and passes `i`.
- Results:
  - Twin jet on ALL: 1 + 1 licks.
  - Twin jet on DECREASED: 1 lick per tick, alternating between the two nozzles with `tickCount`.
  - Faucon (1 nozzle): count equals the total, as before. Random calls happen in the same order; the early return comes before any random call and never fires for one nozzle.

**2. Only one `rudder` hinge is hooked; the twin-fin jets need two: FIXED**
- Checked against IA bytecode. `ModelPartRenderHandler` holds a `HashMap<String, ModelPartRenderer>`, and `animate(name, ...)` looks each group up by its own name, so each hooked group rotates about its own pivot.
- The finding holds: one centreline `rudder` group holding both surfaces would swing them in an arc around x=0.
- Fix: added hooks `rudder_left` and `rudder_right` with the same Y rotation as `rudder` (shared private method `rudder(e, pose)`). The class javadoc is updated.
- A missing group is never hooked, so the Faucon (`rudder`) and the Corbeau (no rudder) are unaffected.
- I did not rely on two groups both named `rudder`. It would work in IA, but Blockbench may rename duplicate group names.

## New lang keys
None from this fix pass. The builder's keys are unchanged:
{"entity.skyforce.gerfaut":["Chasseur lourd Gerfaut","Gerfaut heavy fighter"],"entity.skyforce.marteau":["Avion d'attaque Marteau","Marteau attack jet"],"entity.skyforce.corbeau":["Bombardier furtif Corbeau","Corbeau stealth bomber"],"skyforce.hud.stealth":["FURTIF","STEALTH"],"skyforce.hud.altitude_msl":["ALT. MER %s m","MSL %s m"]}

## Integration request update (assets module)
- **Gerfaut and Marteau (twin fins):** name the rudder groups `rudder_left` and `rudder_right`. Pivot each on its own fin's hinge line, at x of about ±0.9 for the Gerfaut. Do not use one centreline `rudder` group holding both surfaces.
- **Faucon:** keeps a single `rudder`.
- **Corbeau:** no rudder group.
- **All groups:** still need `"visibility": true`.

## Remaining risks
- **Rudder groups:** if the assets module still ships one centreline `rudder` group on a twin-fin model, the surfaces will arc off their fins.
- **Distance cut-off:** the 32-block cut-off is checked per nozzle. If only one nozzle is in range on DECREASED, that jet shows a lick every other tick only. The effect is negligible.
- **Sign conventions:** gear fold, elevator/elevon direction, rudder side and canopy direction are still unconfirmed on the new models.
- The builder's other risks are unchanged: the 1.6× real/simulated roll factor, and the weapon module's `Stealthy` integration still pending.

## In-game checks (in addition to the builder's list)
1. **Gerfaut afterburner, Particles = Decreased:** one flame lick per tick in total, alternating between the two nozzles. Total density matches the Faucon.
2. **Gerfaut afterburner, Particles = All:** one lick per nozzle per tick, two in total, the same as the Faucon.
3. **Faucon:** flame licks look the same as in V1 on All and on Decreased.
4. **Gerfaut and Marteau yaw input:** each rudder swings about its own fin hinge, the same direction on both fins, and stays attached to its fin.
5. **Faucon yaw input:** the single rudder works as before.
6. **Corbeau:** nothing breaks; it has no rudder groups.
