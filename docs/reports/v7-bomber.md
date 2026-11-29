Branch `worktree-wf_7b056245-752-4`, worktree `C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_7b056245-752-4`, commit `89ae786`. `compileJava processResources` passes. I did not test it in game.

What changed (only files under `strike/**`):
- **Bomber run** (`StrikePlaneEntity`): the strike is now a carpet bombing. The load is up to `capacity(type)`: 3 for nuke and singularity, 5 for titan, bunker buster and thermobaric, 8 for the others. The bombs land in a line along the flight path, centred on the target, `spacing(type)` blocks apart (dangerRadius x 0.7, clamped to 6-18). Each bomb is steered to its own aim point at real ground height. Every bomb still goes through `HeavyBombEntity.drop` with the caller as owner, so the usual protection, PvP and budget rules apply.
- **Flight:** the bomber is slower (1.0-1.8 blocks per tick). The run-in and the ticking-chunk path check now cover the whole line. A synced bomb-bay flag opens the doors 1.5 s before the first bomb and closes them 1 s after the last (vanilla iron trapdoor sounds). If the bomber disappears mid-run, the bombs it had not dropped go back to the caller. `heavy()` is removed.
- **Remote** (`AirstrikeRemoteItem`): the load is every bomb of the selected type in the inventory, up to the capacity, and all of them are used (creative gets a full load for free). `inDangerZone` now takes the flight direction and half the line length and measures distance to the whole line. The server check and the client cinematic check both use it.
- **Message** (`AirstrikeCinematicMessage`): START now also carries half the line length and the load. RELEASE is sent once per bomb, with a flag on the last one.
- **Cinematic** (`AirstrikeCinematic`), three shots:
  1. Arrival seen from about 70 blocks to the side of the path; the bomber crosses the frame.
  2. Under the belly: the bay opens and the bombs stream out. It cuts at the first impact.
  3. A wide side view that pans from impact to impact along the line, then holds (longer for the nuke).
- **Renderer:** draws model `skyforce:heavy_bomber` at 3x scale and falls back to `corbeau` while that model does not exist yet. Bones whose name starts with `bay_door` swing up to 80° about their own origin on the Z axis: "left" in the name turns one way, any other name the other way.
- **Engine sound:** lower pitch. It still stops when the bomber is removed.

New lang keys (I used new keys because the old text changed or gained an argument; the old keys are no longer used):
```json
{"message.skyforce.airstrike.inbound_carpet":["Appui aérien en approche : %s x%s, impact dans %s s","Air support inbound: %s x%s, impact in %s s"],
 "tooltip.skyforce.airstrike_remote.use_carpet":["Clic droit sur un bloc (jusqu'à %s blocs) : un bombardier lourd tapisse la zone avec la bombe choisie","Right click on a block (up to %s blocks): a heavy bomber carpet-bombs it with the selected bomb"],
 "tooltip.skyforce.airstrike_remote.cost_carpet":["Utilise toutes vos bombes de ce type (une soute pleine au plus). Recharge : %s s","Uses all your bombs of that type (a full load at most). Recharge: %s s"],
 "hud.skyforce.cinema.airstrike.carpet":["SOUTE OUVERTE - %s x%s","BOMB BAY OPEN - %s x%s"]}
```

Risks:
- **Model contract:** the models module needs to know that `bay_door*` bone names drive the doors. The 3x scale and the camera offsets assume a body about 10 blocks long, so they may need tuning once the real model exists.
- **Message format:** the cinematic message format changed, so client and server versions must match.
- **Large carpets:** 3 nukes or 8 bombs at once stack explosion cost. The per-bomb rules apply, but server lag from a full carpet has not been tested.
- **Not checked:** bomb accuracy over hilly ground, and the timing of the cut to the impact shot.
