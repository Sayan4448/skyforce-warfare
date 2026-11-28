The work is done and committed: `compileJava` passes (BUILD SUCCESSFUL). Nothing has been run in game.

## (1) Branch and worktree
- Branch: `worktree-wf_e056d31f-20b-3`, commit `6790d55`
- Worktree: `C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_e056d31f-20b-3`

## (2) Files
All paths are under `C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_e056d31f-20b-3\`.

**New in `src\main\java\com\craftostudio\skyforce\cinema\`:**
- `CinemaSetup.java`: registers the network messages on channel `skyforce_cinema`.
- `RemoteSelectMessage.java`: client-to-server message for the sneak selection. The server checks it.
- `SelectableRemote.java`, `RemoteTargeting.java`: the shared remote aiming, moved out of `OrbitalRemoteItem`.
- `client\`: `CinematicDirector.java`, `Shot.java`, `Cinematic.java`, `CameraState.java`, `SceneRenderer.java`, `ShotMath.java`, `CinemaRenderTypes.java`, `CinemaConfigScreen.java`, `CinemaClientSetup.java`, `RemoteSelectInput.java`

**`orbital\`:**
- Rewritten: `OrbitalTimeline.java` (one timing set per power level), `OrbitalStrikeEntity.java`, `OrbitalRemoteItem.java`
- New: `OrbitalVisualMessage.java`
- `client\`:
  - `OrbitalStrikeRenderer.java` is renamed to `OrbitalEffectRenderer.java`.
  - New: `OrbitalVisual.java`, `OrbitalVisuals.java`, `OrbitalCinematic.java`, `SpaceScene.java`
  - Updated: `OrbitalClientEvents.java`, `OrbitalClientSetup.java` (the strike entity now uses `NoopRenderer`), `OrbitalParticles.java`, `OrbitalRenderTypes.java` (draws into the weather target)

**`strike\`:**
- `AirstrikeRemoteItem.java`, `StrikePlaneEntity.java` (both were stubs before)
- New: `AirstrikeCinematicMessage.java`
- `client\`: `StrikePlaneRenderer.java`, `StrikeClientSetup.java`, `StrikeClientEvents.java`, `AirstrikeCinematic.java`

**Textures and docs:**
- `src\main\resources\assets\skyforce\textures\effect\cinema\`: `jupiter.png`, `stars.png`, `io.png`, `europa.png`, `flare.png`, `white.png`. They are made by `docs\cinema-textures.py`.
- `docs\orbital-timeline.md`: new V4 section.

## (3) Design and controls

**Cinematic camera**
- The camera is a client-only Marker entity, like vanilla spectating. I gave it the player's eye height so the view does not slide up or down when it switches.
- Each shot sets the exact pose for every frame. There are short fades in black or white, letterbox bars and a caption.
- "Maj : passer" (Shift: skip) fades out and gives the view back.
- While a cinematic plays:
  - Movement, clicks, the wheel, item drop, hand swap and F5 are blocked, and the player's head is held still.
  - The hand and every other HUD overlay are hidden.
- The scene stops at once if the player is hurt, dies, mounts something, changes dimension or another camera takes over.
- It only starts if the player is on foot and on the ground, in water or on a ladder. While the camera is elsewhere the client sends no movement, so a player stuck "floating" could be kicked by the server's anti-flying check.

**Orbital strike**
- **Power level 1-5** is stored on the stack. The default is 5, which is the V3 strike.
  - Sneak + wheel changes it and stops at 1 and 5. Sneak + right-click cycles it and wraps.
  - Both go through the new message, so they also work while the remote is recharging.
  - The action bar shows the level as squares, plus the radius. The tooltip shows it too.
- **What scales with power:**
  - Radius = config radius × level / 5, at least 4 blocks.
  - Beam pulse damage = 4 × level. Dome damage = 30 × level; level 5 still kills everything.
  - The beam and dome last longer at higher levels. Shake and flash are 0.6× at level 1 up to 1× at level 5.
- **Visible from far:**
  - The strike entity no longer draws or syncs anything. Every 10 ticks the server sends a visual message to every player of the level within 512 blocks.
  - Clients draw the strike, its particles, the shake and the flash from that message, after the weather stage. That stage comes before the Fabulous compositing; I checked the order in the bytecode.
  - The sounds also get fixed-range copies out to 512 blocks.
- **Security** is unchanged: owner, protection veto, PvP and block budget.
- **Cinematic, for the shooter only**, timed on the strike's own age:
  - Space zoom on a banded Jupiter with a big red spot, glowing atmosphere, two moons and the satellite above it.
  - Rings form around the satellite and spin faster and faster, with motion blur.
  - The satellite fires its beam down into the planet, then a white flash.
  - Ground view of the beam and the dome until it fades.
  - I checked the space framing with an offline raytrace that uses the same camera math as the game. The bands face the camera and the red spot is in view.
  - The red spot is in the northern belts, unlike real Jupiter, so the cameras see it.

**Airstrike**
- Right-click on a block, up to 300 blocks and within simulation distance.
- Cost and limits:
  - Uses one bomb of the selected type (free in creative) and 1 durability.
  - 45 s recharge, kept in the player's saved data so it survives relog and death. Creative: 2 s.
  - Every check is done on the server.
- Sneak + right-click or sneak + wheel picks the next bomb type among those in the inventory. In creative all 12 are available.
- **Bomber flight:**
  - It comes from behind the caller and flies over the target at least 60 blocks above it, higher if the terrain needs it.
  - It drops the bomb at the computed lead point with `HeavyBombEntity.drop(...)`, owner = the caller.
  - It then corrects the falling bomb's horizontal speed slightly each tick so it lands on the target.
  - Then it climbs, turns away and disappears.
  - It only flies where entities tick, and it is never saved. If it vanishes before the drop, the bomb goes back to the caller.
- **Looks and sound:**
  - Corbeau model for nuke, titan, bunker buster, thermobaric and singularity; Faucon otherwise. Gear hidden, translucent canopy, glowing nozzle.
  - It plays `jet_flyby` and a looping `jet_engine` roar.
- **Cinematic:**
  - Plane arriving, seen from beside its path.
  - Close-up following the bomb down.
  - White-flash cut to the impact seen from afar (farther and longer for the nuke).

**Config screen**
Mods > SkyForce Warfare > Config has three ON/OFF buttons (orbital cinematic, airstrike cinematic, screen shake) with tooltips. They save as soon as they change. The orbital shake now respects the screen shake option.

No new sounds were generated. Only existing SkySounds and vanilla sounds are used.

## (4) New lang keys
```json
{"message.skyforce.orbital.power":["Puissance orbitale : %s %s/5 (rayon %s blocs)","Orbital power: %s %s/5 (radius %s blocks)"],
"tooltip.skyforce.orbital_remote.power":["Puissance : %s/5 (rayon %s blocs)","Power: %s/5 (radius %s blocks)"],
"tooltip.skyforce.orbital_remote.power_keys":["Maj + molette ou Maj + clic droit : régler la puissance","Sneak + mouse wheel or sneak + right click: change the power"],
"message.skyforce.airstrike.no_bombs":["Aucune bombe dans l'inventaire","No bombs in your inventory"],
"message.skyforce.airstrike.selected":["Bombe : %s (%s/%s) x%s","Bomb: %s (%s/%s) x%s"],
"message.skyforce.airstrike.cooldown":["Appui aérien en réarmement : %s s","Air support rearming: %s s"],
"message.skyforce.airstrike.no_target":["Aucune cible à portée (%s blocs)","No target in range (%s blocks)"],
"message.skyforce.airstrike.no_airspace":["Pas de place pour l'approche du bombardier (zone autour de la cible pas assez chargée)","No room for the bomber's run (load more of the area around the target)"],
"message.skyforce.airstrike.danger":["DANGER : vous êtes dans la zone de l'explosion !","DANGER: you are in the blast zone!"],
"message.skyforce.airstrike.inbound":["Appui aérien en approche : %s, impact dans %s s","Air support inbound: %s, impact in %s s"],
"tooltip.skyforce.airstrike_remote.use":["Clic droit sur un bloc (%s blocs max) : un bombardier y largue la bombe choisie","Right click on a block (up to %s blocks): a bomber drops the selected bomb on it"],
"tooltip.skyforce.airstrike_remote.bomb":["Bombe choisie : %s","Selected bomb: %s"],
"tooltip.skyforce.airstrike_remote.bomb_auto":["la première de l'inventaire","first one in your inventory"],
"tooltip.skyforce.airstrike_remote.select":["Maj + molette ou Maj + clic droit : bombe suivante","Sneak + mouse wheel or sneak + right click: next bomb type"],
"tooltip.skyforce.airstrike_remote.cost":["Utilise une bombe de ce type. Recharge : %s s","Uses one bomb of that type. Recharge: %s s"],
"hud.skyforce.cinema.skip":["%s : passer","%s: skip"],
"hud.skyforce.cinema.orbital.link":["LIAISON SATELLITE ÉTABLIE","SATELLITE UPLINK"],
"hud.skyforce.cinema.orbital.charge":["CHARGE - PUISSANCE %s/5","CHARGING - POWER %s/5"],
"hud.skyforce.cinema.orbital.fire":["FEU !","FIRE"],
"hud.skyforce.cinema.orbital.impact":["IMPACT","IMPACT"],
"hud.skyforce.cinema.airstrike.inbound":["APPUI AÉRIEN EN APPROCHE - %s","AIR SUPPORT INBOUND - %s"],
"hud.skyforce.cinema.airstrike.release":["BOMBE LARGUÉE","BOMB AWAY"],
"hud.skyforce.cinema.airstrike.impact":["IMPACT","IMPACT"],
"config.skyforce.title":["SkyForce Warfare : paramètres","SkyForce Warfare: settings"],
"config.skyforce.cinematic_orbital":["Cinématique de la frappe orbitale","Orbital strike cinematic"],
"config.skyforce.cinematic_orbital.tooltip":["Celui qui tire voit le satellite se charger dans l'espace, puis l'impact.","The player who fires sees the satellite charge in space, then the impact."],
"config.skyforce.cinematic_airstrike":["Cinématique de la frappe aérienne","Airstrike cinematic"],
"config.skyforce.cinematic_airstrike.tooltip":["Celui qui appelle la frappe voit l'avion arriver, la bombe tomber et l'impact.","The caller watches the plane arrive, the bomb fall and the impact."],
"config.skyforce.screen_shake":["Tremblement de l'écran","Screen shake"],
"config.skyforce.screen_shake.tooltip":["La caméra tremble près des grosses explosions.","The camera shakes near big explosions."],
"entity.skyforce.strike_plane":["Bombardier d'appui","Support bomber"]}
```
Two existing keys are no longer used: `tooltip.skyforce.orbital_remote.status` (its text "Maj + clic droit : état du satellite" is now wrong) and `message.skyforce.orbital.ready`.

## (5) Integration requests
1. **data:** add the keys above, remove `tooltip.skyforce.orbital_remote.status`, and update `docs/CONTROLES.md`:
   - Sneak + wheel or sneak + right-click: orbital power 1-5, or next airstrike bomb.
   - Shift: skip a cinematic.
   - Mods > Config.
2. **bombs:**
   - `drop()` must return the entity. `owner` can be null when the caller is offline, and the bomb should then do no damage (fail closed).
   - The bomb must move by its delta movement, because the bomber's guidance adjusts its horizontal velocity while it falls.
   - If you write your own bomb collision, ignore `StrikePlaneEntity`. It has no hitbox and cannot be hurt.
   - Your screen shake should respect `SkyClientConfig.SCREEN_SHAKE`.
3. **All modules:** no other renderer should be registered for `orbital_strike` or `strike_plane`. `CinematicDirector.active()` is public, so other modules can check it and pause their own camera code during a cinematic.
4. **polish:** `BeaconEntity` still calls `OrbitalStrikeEntity.spawn(level, pos, owner)`, which now fires a full-power strike with no cinematic. Nothing to change.

## (6) In-game checks
1. **Config screen:** Mods > SkyForce Warfare > Config shows 3 ON/OFF buttons with tooltips. Toggle one, press Done and reopen: the value is kept, and `config/skyforce-client.toml` has changed.
2. **Orbital power:**
   - Holding the orbital remote, sneak + wheel shows the power line in the action bar, stops at 1 and 5, and does not scroll the hotbar.
   - Sneak + right-click cycles 1, 2, 3, 4, 5, 1, one step per click, even while recharging.
   - The tooltip shows "Puissance x/5 (rayon N blocs)".
   - Level 1: dome radius about 4, dome bursts at about 4 s. Level 5 behaves exactly like V3.
3. **Visible from far:** run `/execute positioned ~400 ~ ~ run summon skyforce:orbital_strike ~ ~ ~`.
   - From 400 blocks away you should see the rings, then the beam, then the dome, and hear the sounds faintly.
   - It has no owner, so there is no damage or crater.
   - The animation plays fully and does not repeat.
4. **Orbital cinematic:** stand on the ground and fire the remote at a block 60-120 blocks away.
   - You should see bars, the "LIAISON SATELLITE" zoom on the banded orange planet with its red spot, rings forming and spinning faster ("CHARGE - PUISSANCE n/5"), "FEU !" with the beam into the planet and a white flash, then the beam and dome from the ground ("IMPACT"). Then a fade to black and back to your own view, at the same spot and facing the same way.
   - During it, the HUD and hand are hidden and the player does not move.
   - Shift skips it early.
   - Getting hit (zombie, or standing in the dome) returns your view at once.
   - Jumping when firing, setting the option OFF, or using the beacon from a plane: no cinematic, but the strike still works.
5. **Airstrike, survival:** `/give @s skyforce:airstrike_remote`, plus `skyforce:napalm_bomb 4` and `skyforce:nuke_bomb`.
   - Sneak + wheel shows "Bombe : … (1/2) x4" in the action bar. With no bombs: "Aucune bombe dans l'inventaire".
   - Right-click on the ground about 80 blocks away. Expected:
     - The bomb is removed from the inventory, the remote loses 1 durability, and a 45 s cooldown starts.
     - Clicking during the cooldown shows "réarmement N s", and the cooldown is still there after a relog.
   - The bomber flies past, roaring:
     - It comes from behind you at about target altitude + 60.
     - It is a Faucon, or a Corbeau for the nuke.
   - It drops the bomb about 120 blocks before the target, climbs, turns and vanishes. The bomb should land within about 2 blocks of the target.
6. **Airstrike, creative:** all 12 types can be selected, nothing is consumed, and the cooldown is 2 s.
7. **Airstrike cinematic:**
   - The plane arrives from the side ("APPUI AÉRIEN EN APPROCHE - …").
   - Close-up following the bomb ("BOMBE LARGUÉE").
   - White cut to the impact seen from about 50 blocks; for the nuke about 110 blocks, longer, with the camera tilting up ("IMPACT").
   - Then back to your view.
8. **Multiplayer:** a second player sees the plane, the bomb and the orbital effects normally, and gets no cinematic.

## Limits
- With F1 (hidden HUD) the bars and fades are not drawn; the space scene still is.
- Far camera shots can show some chunk pop-in at the edges.
- The bomb guidance only works if the bomb moves by its delta movement.
- If the server stops ticking a strike (outside simulation distance), clients keep animating it for 15 ticks, then it freezes.
