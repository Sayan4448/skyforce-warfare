Branch worktree-wf_f1e76e7f-403-3, worktree C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_f1e76e7f-403-3, commit 50ef871. `compileJava processResources` passed (BUILD SUCCESSFUL). No Java touched.

Changed:
- src/main/resources/data/skyforce/recipes/missile_launcher.json: shaped `IRI/TMT/IRI` (I = iron_block, R = redstone_block, T = skyforce:targeting_computer, M = skyforce:missile). Result: `skyforce:missile_launcher`.
- lang fr_fr/en_us: 16 new keys (below). `item.skyforce.strike_remote.description` now says "salvo 1-12, left click" instead of "6 missiles".
- docs/CONTROLES.md: strike remote section has the left click 1-12 line. New "## 16. Nouveautés V8" section covers launcher GUI use (pick missile, X/Z fields or mini-map click, Fire), strike remote count, and TACZ install (jar in mods, `.zip` packs unzipped-free in `<game>/tacz`, server + clients).
- docs/RECIPES.md: launcher recipe added after the strike remote one.

```json
{"block.skyforce.missile_launcher":["Lance-missiles","Missile Launcher"],
"block.skyforce.missile_launcher.description":["Pose-le, puis clic droit : choisis ton missile, entre les coordonnées X/Z de la cible ou clique sur la mini-carte, puis Tirer. Utilise les missiles placés dans le lance-missiles.","Place it, then right click: pick your missile, type the target X/Z or click the mini-map, then Fire. Uses the missiles loaded in the launcher."],
"container.skyforce.missile_launcher":["Lance-missiles","Missile Launcher"],
"gui.skyforce.missile_launcher.missile":["Missile : %s","Missile: %s"],
"gui.skyforce.missile_launcher.next":["Missile suivant","Next missile"],
"gui.skyforce.missile_launcher.x":["X cible","Target X"],
"gui.skyforce.missile_launcher.z":["Z cible","Target Z"],
"gui.skyforce.missile_launcher.map_hint":["Clique sur la carte pour viser","Click the map to aim"],
"gui.skyforce.missile_launcher.fire":["Tirer","Fire"],
"gui.skyforce.missile_launcher.distance":["Distance : %s blocs","Distance: %s blocks"],
"message.skyforce.missile_launcher.fired":["Missile lancé vers %s, %s","Missile launched at %s, %s"],
"message.skyforce.missile_launcher.no_missile":["Aucun missile de ce type dans le lance-missiles","No missile of this type in the launcher"],
"message.skyforce.missile_launcher.out_of_range":["Cible hors de portée (%s blocs max)","Target out of range (%s blocks max)"],
"message.skyforce.missile_launcher.cooldown":["Lance-missiles en recharge : %s s","Launcher reloading: %s s"],
"tooltip.skyforce.missile_launcher.use":["Clic droit sur le bloc : choisir le missile et la cible (coordonnées ou mini-carte)","Right click the block: pick the missile and the target (coordinates or mini-map)"],
"tooltip.skyforce.strike_remote.count":["Clic gauche : nombre de missiles (1 à 12)","Left click: number of missiles (1 to 12)"]}
```

Risks:
- `missile_launcher` is not registered in this worktree. The recipe only loads once the block module merges with that exact id.
- I guessed the GUI and message key names. The integrator must match the Java keys to them, or rename them here.
- The doc describes launcher behaviour I could not check: missiles loaded in slots, range limit, cooldown, missile leaves the block. Fix the V8 section if the Java differs.
- TACZ steps come from my own knowledge of TACZ. I did not check them against its official page.
- `tooltip.skyforce.strike_remote.count` is not used by the current Java.
