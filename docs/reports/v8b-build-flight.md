Branch `worktree-wf_20e854ec-367-1`. Worktree: `C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_20e854ec-367-1`. Commit `237fb3a`. `compileJava processResources` passes (BUILD SUCCESSFUL). Nothing was tested in game.

What changed:
- **`jet/JetEntity.java` controls:** Q/D now steer with the rudder: a flat yaw with no bank. Left/right arrows roll continuously and any bank holds, inverted included. Up/down arrows pitch like Z/S. Pulling while banked turns (lift vector); a banked jet with no pull turns gently, and one on its back slowly drops its nose. Wings level gently only after 2 s with no roll input and under 60° of bank.
- **B barrel roll:** `barrelRoll()` flies the 360° roll toward the held arrow (or Q/D), right by default. Double-tap is gone. Server lock-break cooldown and once-per-missile limit are unchanged (`JetRollMessage`). The V4 "roll back upright when inverted" behaviour is removed.
- **Auto-landing:** L asks the server (`JetAutoLandMessage`, pilot-validated, 40-tick cooldown). The new `jet/AutoLandSearch.java` searches loaded chunks only (`getChunkNow`, read-only), 3000 columns per tick, max 100 ticks. It looks for a 40x8 strip within 200 blocks: surface ±1 block, no leaves, logs, fluid or air. Your heading is tried first, then the cardinal axes. The result goes back by `JetAutoLandStripMessage` (s2c, through `DistExecutor`).
- **Autopilot (pilot's client):** lines up 110 blocks out, follows a 5° glide slope, forces the gear down, flares under 2.5 blocks, idles, brakes and stops. Any Q/D, Z/S, throttle, arrow, B or L input cancels it. It also stops after a 2400-tick timeout, or if the pilot switches to mouse mode. Not finding a strip shows an action-bar message.
- **Other files:** `JetHud` shows "AUTO-LAND N m". `JetClient` reads the new keys at tick START, using the physical key state so they still work with Shift or Ctrl held, and drops vanilla's advancements click on L. `JetSetup` registers the 2 messages. `client/SkyKeys` adds 6 keys. `docs/CONTROLES.md` flight section and the § 15 dodge section are updated. The cockpit camera code is untouched.

New lang keys:
```json
{"key.skyforce.roll_left":["Incliner à gauche","Roll left"],"key.skyforce.roll_right":["Incliner à droite","Roll right"],"key.skyforce.pitch_down":["Piquer","Pitch down"],"key.skyforce.pitch_up":["Cabrer","Pitch up"],"key.skyforce.barrel_roll":["Tonneau (esquive)","Barrel roll (evade)"],"key.skyforce.auto_land":["Atterrissage auto","Auto-land"],"message.skyforce.jet.autoland_search":["Recherche d'une piste…","Searching for a strip…"],"message.skyforce.jet.autoland_on":["Atterrissage auto : piste à %s m","Auto-land: strip at %s m"],"message.skyforce.jet.autoland_none":["Aucune piste plate trouvée (%s blocs)","No flat strip found (%s blocks)"],"message.skyforce.jet.autoland_cancel":["Atterrissage auto annulé","Auto-land cancelled"],"message.skyforce.jet.autoland_done":["Atterrissage terminé","Landing complete"],"skyforce.hud.autoland":["AUTO-LAND %s m","AUTO-LAND %s m"]}
```

Risks:
- Immersive Aircraft's "rocket boost" is also on B, so B fires a fitted booster too.
- The autopilot gains (turn, glide slope, throttle) are not tuned in game. It does not check for hills or trees along the approach path, only on the strip itself.
- The new turn feel (`LIFT_TURN`, `RUDDER_SCALE`, `BANK_SINK`) needs a flight test.
- No unit test was written for `AutoLandSearch`.
- `JetType.rollResponse` is no longer used.
- `build-log.txt` was included in the commit by `git add -A`.
