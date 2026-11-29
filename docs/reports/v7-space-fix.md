Branch worktree-wf_7b056245-752-3, worktree C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_7b056245-752-3, commit b9e5a69. The build passes (`compileJava processResources`, BUILD SUCCESSFUL). I did not test in game.

Changes:
- **Mothership size and arrival** (MothershipTimeline, MothershipRemoteItem): the ship is 20% smaller, 54 to 80 blocks wide. The wormhole now opens low and right in front of the target, toward the user, with sideways spots as fallback. The script is shorter: a short glide, then a sudden 1.5 s charge, then fire. The whole run is now 319 ticks instead of 406.
- **Attack modes**: sneak + right click toggles the mode on the remote (tag `AttackMode`); the mouse wheel still sets the power. The tooltip shows the mode and a hint.
  - Precise: thin beam (0.65x), beam damage x1.5, a smaller, deep crater (radius 0.75x, squash 1, damage 100).
  - Wide: broad beam (1.5x) that sweeps across the target and back, inside the danger zone. Beam damage x0.6, full-radius crater that is wide and shallow (squash 1.8, damage 60).
  - The mode is saved on the entity and sent to clients as `FLAG_A`.
  - All damage still goes through `SpaceBlast.veto`/`targets`/`mayAffect`/`hurt`/`start`. The veto radius now covers the beam plus the sweep.
- **Hum fix**: the server no longer replays the hum. Each client plays it as a looped `FollowSound` that follows the ship and stops when the ship enters the wormhole or its visual ends. When no mothership is left (end flag, timeout or level change), the client also stops any leftover hum and beam sounds. The black hole gets the same safeguard for the singularity hum.
- **Jupiter cannon** (PlasmaBallEntity): each impact has a 20% chance to hit with 1.6x the radius (still capped at MAX_RADIUS). The owner sees it in the action bar, and the impact visual gets the bigger radius.
- **Black hole** (BlackHoleVisuals): the two plain arcs are replaced by lensed bands. A bright, thick band wraps over the shadow and a thin, dim one runs under it. Both join the disk at its ends, use the disk texture and are brighter on the approaching side. The photon rings are kept.
- **Wormhole** (WormholeEntity, new `space/wormhole/client/WormholeRenderer`): it opens and closes over 20 ticks each and lasts 30 s. Its size comes from the power. It is drawn as a disc facing the viewer: dark core, swirl, rim and glow. Its only sounds are one-shot open and close sounds. Its renderer replaces the placeholder at normal priority.

New lang keys:
```json
{"message.skyforce.mothership.mode":["Mode d'attaque : %s","Attack mode: %s"],"message.skyforce.mothership.mode.precise":["rayon profond et précis","deep precise beam"],"message.skyforce.mothership.mode.wide":["barrage large en balayage","wide sweeping barrage"],"tooltip.skyforce.mothership.mode_hint":["Accroupi + clic droit : changer le mode d'attaque","Sneak + right click: change the attack mode"],"message.skyforce.jupiter_cannon.overcharged":["Tir surchargé : impact x%s !","Overcharged shot: impact x%s!"]}
```

Risks:
- **Cannon danger zone**: the warning before launch still uses the normal radius, so a player near the edge can be hit by a 1.6x impact.
- **Sound cut-off**: the client stops these sounds by name, so a second mothership or black hole still running would also lose its leftover one-shots. Its looped hum keeps playing.
- **Cinematic timing**: the mothership cinematic has some fixed shot lengths, and with the shorter script they may no longer line up.
- **Aliens module**: the wormhole lifetime is fixed at 30 s. If the aliens module removes it early, it vanishes without the closing animation.
- **Mode on the remote**: on the mothership remote only, sneak + right click no longer cycles the power; the wheel still does.

I did not run `graphify update .` in this worktree.
