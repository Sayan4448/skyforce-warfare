Branch `worktree-wf_7b056245-752-5`, worktree `C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_7b056245-752-5`, commit `fa35976`. `compileJava processResources` passes. Nothing was tested in game.

What changed:
- **Barrel roll (`jet/JetEntity`, new `jet/JetRollMessage`, registered in `JetSetup`):** the V4 double-tap Q/D roll is now faster (24°/tick, about 0.75 s). The plane also slides about 5.7 blocks sideways. The slide is a position offset in `move()` on the pilot's client only (SELF moves), because IA's `convertPower` would cancel a sideways velocity. When the roll starts, the client sends a message to the server (max one per 15 ticks, ignored on the ground). Every `MissileEntity` locked on the jet or a rider within 160 blocks then loses its lock with a 50% chance (`setTarget(null)`), and the pilot gets an action-bar message. Other players see the roll through the existing bank sync and position packets.
- **Start-up noise:** jets now override `getEngineStartSound` to EMPTY, so IA's piston crank no longer plays. The heli already did this.
- **Muffling (new `audio/CockpitMuffle`, client only, uses `SkyClientConfig.cockpitMuffle()`):** in a jet or Frelon in 1st person, outside sounds play at 0.35 volume and keep their hearing range. Only one-shot world sounds are wrapped. Looping sounds, relative sounds and the master/music/records/voice categories are left alone, so nothing can get stuck playing. Sounds within the own vehicle's width + 4 blocks are not muffled. The handler runs at LOWEST priority so SkyFx still reads explosion volumes first. The engine loops of other vehicles (`JetEngineSound`, `HeliRotorSound`) are scaled by `CockpitMuffle.factor()`, and both loops still stop when their vehicle is removed.
- **Nuke (`bombs/NukeBehavior`):** the wide shallow crater is unchanged. Radiation now builds up a dose per creature (1 to 4 per second, more near ground zero). Poison applies throughout; nausea starts at dose 6, weakness and hunger at 12, and wither II at 24, which kills anyone who stays. Players get an action-bar warning at nausea. All of it goes through `BombRules.targets` / `mayAffect`.
- **Nuke visuals (`bombs/client/BombVisuals`):** new `nukeCloud()`:
  - a white flash, then a rising fireball that cools from white to yellow, orange and red;
  - a rolling toroidal cap with a glowing underside, brownish while hot and white-grey once cooled;
  - a white condensation shell, plus condensation rings under the cap and around the stem;
  - a dust skirt funnelling into a stem that lasts the whole zone (about 60 s), and a cap that spreads out late.

  The old `mushroom()` is still used by the other bomb types. The radiation zone (glow, green particles, rising glow motes) now matches the server zone (3.3 R). Geiger clicks use the vanilla `COMPARATOR_CLICK` at high pitch, get denser near ground zero, and play even with particles turned off. Every client computes its own clicks and particles, so all players nearby see and hear them.

New lang keys:
```json
{"message.skyforce.jet.lock_broken":["Verrouillage missile rompu !","Missile lock broken!"],"message.skyforce.nuke.radiation":["Mal des rayons ! Quittez la zone.","Radiation sickness! Leave the zone."]}
```

Risks:
- Any mod that stops a one-shot sound by its instance will miss a muffled one. Records and music are excluded for this reason.
- If a server rejects the plane's movement during the sideways slide, it would snap back. The slide is at most 0.6 blocks per tick, so this should not trigger, but it is unchecked.
- Radiation doses are not saved; a server restart while the zone is active resets them.
- The cloud's look, the muffle strength and the click rate all need an in-game pass.
- I did not run `graphify update .`.

