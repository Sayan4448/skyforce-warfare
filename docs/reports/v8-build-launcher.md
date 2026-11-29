The missile launcher is done and the build passes (compileJava processResources: BUILD SUCCESSFUL). It has not been tested in game.
Branch worktree-wf_f1e76e7f-403-2, worktree C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_f1e76e7f-403-2, commit a93e6ed.

What changed:
- Block `skyforce:missile_launcher` with a block entity holding 9 ammo slots. It saves its items and the time of its last launch. Breaking it drops its contents.
- Registration: new registry/SkyBlocks.java (block, block entity, menu). SkyItems.java gets one appended BlockItem line, so it shows in the creative tab. SkyForce.java gets three `register(bus)` lines.
- Ammo per type: salvo uses `skyforce:missile` (up to 6 per launch, one per missile). Cruise uses a `cruise_missile_remote` and MIRV a `mirv_remote`; both take their power from the stack. Each of the 13 bombs uses its own bomb item.
- Screen (launcher/client/LauncherScreen.java):
  - `<` / `>` to pick the missile, ammo count, X and Z boxes, distance, FIRE button.
  - A 160 px top-down map, north up, centred on the launcher. Click it to set the target. Zoom with +/- (0.5 to 26 blocks per pixel; the widest shows the whole 2000-block range).
  - The map reuses the minimap terrain texture through a new public bridge, hud/client/MinimapTerrainAccess.java. It shows the launcher, the target (held at the map edge when off-screen), a grid and the range circle.
- Server checks (LauncherFire.handle):
  - The player has this launcher's screen open and the menu is still valid.
  - Alive, not spectator, may build here (spawn protection and adventure mode respected), within 8 blocks.
  - Ordnance type valid, X and Z finite, inside the world border.
  - Target between 16 and 2000 blocks horizontally, in an area where entities are ticking.
  - 100-tick cooldown per block, ammo present, block above the launcher free.
  - Ammo is used only when the launch goes through. The firing player owns everything launched.
- How each type flies:
  - Every launch puts a smoke column and flames on the block and sends visible missiles straight up. These are owner-less warheads, which do no damage; they are removed after 40 ticks.
  - Salvo calls the existing `MissileStrikes.schedule`.
  - MIRV calls `MirvMissileEntity.launch` with the launch pad on top of the block.
  - Cruise: 40 ticks after launch, a guided `WarheadEntity` spawns 90 blocks above the target and dives on it.
  - Bombs: 40 ticks after launch, `HeavyBombEntity.drop` from 60 blocks above the target.
  - If the player has left or the target area stopped ticking by then, nothing comes down.
- Network: new channel `skyforce_launcher`, one client-to-server message, LauncherFireMessage.
- Assets: three 16x16 textures made with PIL, blockstate, block and item models, loot table, and a recipe (iron blocks + targeting_computer + dispenser).

New lang keys (all code uses fallbacks, except the block name):
```json
{"block.skyforce.missile_launcher":["Lance-missiles","Missile Launcher"],
"gui.skyforce.launcher.salvo":["Salve de missiles (x%s)","Missile salvo (x%s)"],
"gui.skyforce.launcher.cruise":["Missile de croisière","Cruise missile"],
"gui.skyforce.launcher.mirv":["MIRV (ICBM)","MIRV (ICBM)"],
"gui.skyforce.launcher.fire":["TIRER","FIRE"],
"gui.skyforce.launcher.ammo":["Munitions : %s","Ammo: %s"],
"gui.skyforce.launcher.distance":["Distance : %s / %s","Distance: %s / %s"],
"gui.skyforce.launcher.slots":["Emplacements de munitions","Ammo slots"],
"gui.skyforce.launcher.scale":["1 px = %s blocs","1 px = %s blocks"],
"message.skyforce.launcher.fired":["%s lancé sur %s / %s","%s launched at %s / %s"],
"message.skyforce.launcher.range":["Cible hors de portée (max %s blocs)","Target out of range (max %s blocks)"],
"message.skyforce.launcher.too_close":["Cible trop proche du lanceur (min %s blocs)","Target too close to the launcher (min %s blocks)"],
"message.skyforce.launcher.unloaded":["Zone cible non chargée : impact impossible","Target area not loaded: no impact possible there"],
"message.skyforce.launcher.cooldown":["Rechargement : %s s","Reloading: %s s"],
"message.skyforce.launcher.no_ammo":["Pas de munitions pour %s dans le lanceur","No ammo for %s in the launcher"],
"message.skyforce.launcher.blocked":["Lanceur bloqué : dégagez le bloc au-dessus","The launcher is blocked: clear the block above it"],
"message.skyforce.launcher.lost":["Tir perdu : la zone cible n'est plus chargée","Launch lost: the target area is no longer loaded"]}
```

Risks:
- The cruise option is not the real piloted cruise missile, because that one flies from the player's camera and takes no target. It is a single MIRV-style guided warhead (MIRV warhead blast, scaled by power) that dives from above the target.
- The map only has real terrain within about 144 blocks of the launcher, because that is all the minimap cache fills. Farther out it is grid only.
- Refusal messages go to the action bar, which sits under the open screen and may be hard to see.
- Lang files were not edited, and `graphify update .` was not run.
