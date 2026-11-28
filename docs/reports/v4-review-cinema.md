{
  "findings": [
    {
      "file": "src/main/java/com/craftostudio/skyforce/orbital/OrbitalRemoteItem.java",
      "line": 107,
      "severity": "major",
      "title": "Orbital cinematic still plays when the shooter is inside the blast zone, then freezes him and hides the DANGER warning",
      "evidence": "`OrbitalStrikeEntity.spawn((ServerLevel) level, target, player, power(stack), true)` always asks for the cinematic. The danger test (`player.position().distanceToSqr(target) < danger * danger`, lines 114-116) only picks which action-bar text to send, and it runs after the spawn. On the client, `OrbitalVisuals.receive` -> `OrbitalCinematic.start` -> `CinematicDirector.play` checks only on-ground, not riding and camera == player.\n\nDuring the scene:\n- `CinematicDirector.onOverlay` (CinematicDirector.java:359) cancels every overlay except `cinema` and `orbital_flash`, so the action-bar line \"message.skyforce.orbital.danger\" is never seen.\n- `onMovementInput` and `holdStill` zero all movement.\n- The space shots alone last until strike age 64, then the ground shot is filmed from about 76 blocks away.\n\nAt level 5 the dome does `OrbitalTimeline.domeDamage` = 100000. Its first touch kills, so the \"abort when hurt\" check fires only after death. Without the cinematic the shooter has about 5 s after the warning to run.\n\nThis breaks V4-CONTRACT §3: \"le joueur reste en sécurité ... pas de dégâts pris injustement\".",
      "fix": "Work out the danger before spawning: `double danger = OrbitalTimeline.radiusFor(power, configRadius()) + 4`. Pass `cinematic = player.position().distanceToSqr(target) >= danger * danger` to `spawn`.\n\nAlso add a client guard in `OrbitalCinematic.start`: skip when the local player is within `strike.radius + 4` of the strike. Optionally abort the running scene when the growing dome nears the player."
    },
    {
      "file": "src/main/java/com/craftostudio/skyforce/strike/AirstrikeRemoteItem.java",
      "line": 196,
      "severity": "major",
      "title": "Airstrike cinematic starts even when the caller is in the blast zone: he is locked in place and blind to the warning until the bomb kills him",
      "evidence": "`AirstrikeCinematicMessage.start(server, plane, target)` is sent on every successful call. The `dangerRadius(type)` test just below (lines 198-201) only changes the action-bar text. That text is hidden during the cinematic, because `CinematicDirector.onOverlay` cancels every non-cinema overlay. The client starts `AirstrikeCinematic` whenever the player is on the ground.\n\nThe scene then holds the player still for:\n- the approach (up to 220 ticks),\n- the release shot (until the bomb vanishes, up to 200 ticks),\n- the impact shot.\n\nWith a NUKE (`dangerRadius` = NUKE_RADIUS + 8, 48 blocks by default) or any bomb aimed near your own feet, the caller stays frozen in the zone. The abort-on-hurt check only runs after the lethal hit. This is the same breach of the V4 §3 safety rule as for the orbital strike.",
      "fix": "Send `AirstrikeCinematicMessage.start` only when `player.position().distanceToSqr(target) >= danger * danger`; compute `danger` before the call. As defence in depth, `AirstrikeCinematic.start` can repeat the check on the client: skip the cinematic when the local player is within the bomb's danger radius of `target`."
    },
    {
      "file": "src/main/java/com/craftostudio/skyforce/orbital/client/OrbitalVisuals.java",
      "line": 62,
      "severity": "minor",
      "title": "Far-visual age sync stutters or freezes as soon as server TPS drops (sync every 10 ticks, drift tolerance 2, freeze after 15)",
      "evidence": "The server sends `OrbitalVisualMessage` every `VISUAL_SYNC_TICKS = 10` server ticks (OrbitalStrikeEntity.java:52). The client advances `v.age` once per client tick (20 per second, whatever the server TPS). On each message it snaps back when `Math.abs(v.age - age) > 2`.\n\nAt 15 TPS, the 10 server ticks between messages last about 13.3 client ticks, so the client is 3 ahead and the visual jumps back 3 ticks on every message. Rings, beam and dome visibly rewind about every 0.7 s.\n\nBelow about 13.3 TPS the gap exceeds `OrbitalVisual.FREEZE_AFTER = 15` client ticks. The strike then freezes before each message and jumps afterwards. The orbital strike's own block breaking is a typical cause of such TPS drops. The cinematic is timed on the same `strike.age()`, so its shots stutter too.",
      "fix": "Make the tolerance and the freeze limit scale with the sync period, for example drift > VISUAL_SYNC_TICKS / 2 + 2 and freeze after 2.5 × VISUAL_SYNC_TICKS. Better: keep a smooth local age and ease it toward the server age instead of snapping (for example `age += clamp(serverAge - age, -1, 1)` per tick on top of the normal step). Alternatively, send the server tick rate or the time of the last message with it."
    },
    {
      "file": "src/main/java/com/craftostudio/skyforce/orbital/OrbitalStrikeEntity.java",
      "line": 51,
      "severity": "minor",
      "title": "Report's in-game check #3 (summon a strike 400 blocks away) cannot pass: that strike never ticks, so no visual is ever sent",
      "evidence": "Visuals are sent only from `tick()` (`broadcastVisual` at line 155). `/execute positioned ~400 ~ ~ run summon skyforce:orbital_strike` puts the entity in a chunk far beyond the default simulation distance (10 chunks); that chunk is not even loaded. The entity is never ticked, so no `OrbitalVisualMessage` is sent and nothing is drawn. The tester will read this as \"far visuals broken\".\n\nIn real use, strikes only run within (simulation distance - 1) × 16 blocks of some player (`RemoteTargeting.serverRange`). The 512-block `VISUAL_RANGE` therefore only helps other players far from an active strike, not the setup described in the check.",
      "fix": "Change the check:\n- Player A fires near himself, which keeps the chunk ticking.\n- Player B watches from 300-500 blocks away (a second client, or spectate from far with forceload / a high simulation distance).\n- Alternatively, `/forceload add` the target chunk before summoning.\n\nState in the docs that the far range applies to watchers of a strike that is ticking."
    }
  ]
}
