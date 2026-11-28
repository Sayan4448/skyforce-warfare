Branch worktree-wf_043b5bd1-7b3-5, worktree C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_043b5bd1-7b3-5, commit 2f615ad. compileJava + processResources pass (BUILD SUCCESSFUL). I did not launch the game, so nothing has been checked on screen.

What changed:
- jet/client/JetHud.java was rewritten:
  - Centre: a green pitch ladder that tilts with bank (dashed below the horizon, numbered every 10°), a fixed W waterline and a flight path marker.
  - Tapes: speed on the left (km/h, AB tag), altitude on the right (Y, with radar height under it, amber when low with the gear up), and heading on top (cardinals and a boxed 3-digit value).
  - Bottom-left panel with corner brackets: throttle bar, gear/mode/stealth, a G meter (current and max, worked out from the velocity change each tick) and attitude.
  - Warning boxes: stall, PULL UP (under 3 s to the ground) and damage (hull health under 30%).
- weapon/client/WeaponHud.java:
  - The panel now has a header strip, the selected slot highlighted with an accent bar, segmented reload bars and a low-bomb-stock blink.
  - A flash box snaps in on the target when a lock is gained.
  - Gun lead pipper: a diamond at the lead point, from the 5 b/t muzzle speed and both velocities.
  - Bomb/cluster CCIP: a fall simulation (drag 0.99, gravity 0.05, as in FallingOrdnance), recomputed once per tick, draws an impact cross and a dotted fall line.
- ground/client/TurretHud.java: azimuth compass ring with hull and arrow plus the gun line, elevation scale with a caret, dark panel, reload ring around the crosshair, zoom reticle with mil ticks, brackets and a shadow line, segmented reload bar.
- ground/client/GunSight.java: broken-circle pipper with a range readout under it.
- Minimap:
  - Sizes go from 96 to 90 px (small) and from 160 to 150 px (large).
  - The terrain is dimmed and translucent, at about alpha 0.55.
  - Added a bezel ring, range rings at 1/3 and 2/3, and a 30° compass rose that turns with the heading.
  - Blip colours: you white, hostiles red, missiles yellow, vehicles orange.
- Lang files were not edited. Every new text has a fallback, so no raw key will show.

New lang keys:
{"skyforce.hud.tape.speed":["KM/H","KM/H"],"skyforce.hud.tape.altitude":["ALT","ALT"],"skyforce.hud.radar_alt":["H %s","R %s"],"skyforce.hud.cardinal.n":["N","N"],"skyforce.hud.cardinal.e":["E","E"],"skyforce.hud.cardinal.s":["S","S"],"skyforce.hud.cardinal.w":["O","W"],"skyforce.hud.g":["G %s","G %s"],"skyforce.hud.g_max":["MAX %s","MAX %s"],"skyforce.hud.pull_up":["REDRESSEZ !","PULL UP!"],"skyforce.hud.damage":["AVARIE","DAMAGE"],"hud.skyforce.ccip":["CCIP","CCIP"],"hud.skyforce.panel.title":["ARMEMENT","WEAPONS"],"hud.skyforce.gunsight.range":["%s m","%s m"]}

Not done: the textures/gui/hud/** textures (the HUD is all drawn in code), spec items 6-7 (the slim remote action bar above the hotbar and the dashboard screens), and CinemaConfigScreen.

Risks:
- The ladder and flight path marker scale is height/FOV degrees. It assumes the camera looks along the nose, so it will be off in third person or with mouse-aim offsets.
- The damage warning assumes IA's getHealth() runs from 0 to 1.
- The lead pipper ignores bullet drop and takes the jet gun's muzzle speed for every gun.
- The CCIP counts any non-air block, such as grass, as the impact.
- Speed and altitude now show on the tapes instead of the old panel row, so the old keys skyforce.hud.speed and skyforce.hud.altitude are no longer used.
- The tapes are placed at centre ±110 px (narrower on small screens). They may sit close to the edges of IA's own instruments at 1280x720.
