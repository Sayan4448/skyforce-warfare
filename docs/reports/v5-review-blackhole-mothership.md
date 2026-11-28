{
  "findings": [
    {
      "file": "C:\\Users\\Sayan\\Desktop\\test claude\\.claude\\worktrees\\wf_02d9b2bc-9d4-5\\src\\main\\java\\com\\craftostudio\\skyforce\\space\\mothership\\client\\MothershipVisuals.java",
      "line": 97,
      "severity": "major",
      "title": "With the real bbmodel, the mothership core glow is drawn inside the hull and is hidden by depth",
      "evidence": "Ship.core(t) = position(t) - bottom(width)*0.95. MothershipModel.bottom() returns (boxCentreY - minY)*scale, so the core point is 5 % of the half-height ABOVE the hull's lowest point, inside the bounding box. draw() then puts the main 'core opens' glow, DRAW.flat(glow, core.add(0, 0.3, 0), w*0.22*coreOpen, ...) at line 252, even higher. The model is drawn first with entityCutout, which writes depth. The glow render types are depth-tested (LEQUAL, no depth write). From below, the hull's bottom faces are in front of that disc, so the disc never shows, and the camera-facing core sprites (lines 253-255) are cut roughly in half. The modeler brief describes a flat saucer whose beam leaves from the centre of the hull bottom, so the centre is the lowest point. During the CORE_END and CHARGE phases, the 'ouvre son cœur lumineux' visual mostly disappears as soon as mothership.bbmodel exists. Only the fallback saucer (bottom = 0.12w, discs no lower than -0.06w) shows it, because there the core sits below the discs.",
      "fix": "Put the core just below the hull: core = position - bottom(width)*1.0 - 0.6 (or bottom*1.04 + 0.5), and draw the flat glow at core - 0.2 instead of core + 0.3. Keep the server beam top (ship.y - width*0.12) consistent, or derive both from the same function."
    },
    {
      "file": "C:\\Users\\Sayan\\Desktop\\test claude\\.claude\\worktrees\\wf_02d9b2bc-9d4-5\\src\\main\\java\\com\\craftostudio\\skyforce\\space\\mothership\\MothershipEntity.java",
      "line": 90,
      "severity": "major",
      "title": "A summoned mothership (in-game check 7) teleports to world origin; a summoned black hole collapses at (0,0,0)",
      "evidence": "/summon runs EntityType.loadEntityRecursive. That calls readAdditionalSaveData with a tag holding only 'id', and moveTo comes after. SpaceEntity then reads TargetX/Y/Z as 0. MothershipEntity.readAdditionalSaveData reads Portal as (0,0,0) and keeps it, because distanceToSqr(target=(0,0,0)) is 0 < 512². Each tick does setPos(MothershipTimeline.shipPosition(portal, target + hover, t, width)), so on its first tick the ship jumps to about (0, 10, 0) and runs its whole script over the world origin. The visual is broadcast around (0,0,0). If that chunk is not entity-ticking, the entity freezes there and is saved there. BlackHoleEntity.implode (line 287) calls SpaceBlast.start(level, target=(0,0,0), ...), so the collapse sound, flash and BLAST visual happen at the origin, not under the hole. The report's check 7 ('/execute positioned ... run summon skyforce:mothership' to test the 512-block far view) therefore shows nothing at the summoned spot, and the test would wrongly fail.",
      "fix": "Save an 'Init' flag. On the first server tick, when the entity was not set up by its remote (flag missing), take target = position() (black hole: position() - coreHeight(pullRadius); mothership: position() - (0, hoverHeight, 0)) and portal = target + (0, hoverHeight + PORTAL_LIFT, 0). Otherwise remove check 7's summon instructions from the report."
    },
    {
      "file": "C:\\Users\\Sayan\\Desktop\\test claude\\.claude\\worktrees\\wf_02d9b2bc-9d4-5\\src\\main\\java\\com\\craftostudio\\skyforce\\space\\mothership\\client\\MothershipVisuals.java",
      "line": 235,
      "severity": "minor",
      "title": "When pulled toward the far plane, the depth-writing hull and the per-quad effects disagree: rings, core glow and portal mask break far away or at low render distance",
      "evidence": "The model is scaled by DRAW.focus(pos, w*size*0.6) = L/(d + 0.6w), with the extent added. Each effect quad (charge rings, core sprites, beam, portal discs) is scaled by FxDraw.put with L/its own farthest corner, a smaller extent, so it is pulled less. The hull writes depth and the effects are depth-tested against it. Example: render distance 8 (L = 461) and an observer 450 blocks away. The hull is pulled by about 0.92 and a ring 5 blocks below it by about 0.97, so the ring's pulled depth (~432) is behind the hull bottom (~414) and the ring is hidden. Likewise, near the portal (t 30-80 and 295-375), the portal disc's factor L/(D+73) is far smaller than the hull's, so at render distance 2-3 the disc lands in front of the hull part BELOW the portal and hides the ship as it emerges. This contradicts report checks 7 and 8 ('sees the whole show', 'not clipped').",
      "fix": "Pull every ship-attached effect (core glow, rings, beam top, portal) with the same factor as the model: compute scale = DRAW.focus(...) once per ship and give FxDraw a 'fixed scale' mode for those shapes. Or draw the model without depth write when scale < 1 and order the layers by hand."
    },
    {
      "file": "C:\\Users\\Sayan\\Desktop\\test claude\\.claude\\worktrees\\wf_02d9b2bc-9d4-5\\src\\main\\java\\com\\craftostudio\\skyforce\\space\\mothership\\client\\MothershipVisuals.java",
      "line": 243,
      "severity": "minor",
      "title": "The fallback saucer (the current state, since mothership.bbmodel does not exist yet) is painted over by the portal while it emerges and returns",
      "evidence": "fallbackShip draws BombRenderTypes.smoke quads, which never write depth (COLOR_WRITE). portal() is drawn after it (line 262) with an opaque dark disc (alpha 0.98) and vortex layers at alpha 0.97. Masking by depth works only for the depth-writing model, so for the fallback the portal overwrites the saucer wherever their screen footprints overlap, even when the saucer is below the portal and in front of it. At power 3 the saucer is at most 42 blocks in radius, the portal 52, and the saucer reaches 26 blocks under the portal at EMERGE_END. For viewers on the ground (the ArrivalShot camera included) the ship is largely invisible from t=30 to 80 and from 295 to 375. It appears to pop out from the portal's edge during the glide instead of coming out of it (spec: 'un vaisseau-mère ... en sort').",
      "fix": "Without the model, order by height: draw the fallback discs that are above portal.y first, then the portal, then the discs below portal.y. Or draw the portal before the fallback ship whenever the ship centre is below portal.y."
    },
    {
      "file": "C:\\Users\\Sayan\\Desktop\\test claude\\.claude\\worktrees\\wf_02d9b2bc-9d4-5\\src\\main\\java\\com\\craftostudio\\skyforce\\space\\blackhole\\BlackHoleRemoteItem.java",
      "line": 34,
      "severity": "minor",
      "title": "The black hole danger zone is centred on the target, but the pull sphere is centred on the core 3 + 0.35R above it: an elevated user outside the zone can be pulled during the cinematic",
      "evidence": "SpaceRemoteItem.inDangerZone tests distance(user, target) < blastRadius + 6, with blastRadius = pull radius R. BlackHoleEntity.pull uses SpaceBlast.targets(level, blast, core, r, ...) with core = target + coreHeight(R) (line 60; 13.5 blocks up at power 5). Outside-zone points satisfy dist(core) >= dist(target) - h, which is under R whenever h > 6, that is from power 3 up. Power 5 example: a user 30 blocks up a hill, 20 blocks out horizontally, is 36.06 blocks from the target (outside the zone, so FLAG_CINEMATIC is set). He is 25.9 blocks from the core, so for the last ~66 ticks he is inside the pull, while the cinematic holds him still. Because the client sends no position while the camera is the marker, the result is a server/client desync and a possible 'moved too quickly' rubber band after the cinematic. This contradicts the report's claim that 'a user outside the zone is never pulled in'.",
      "fix": "Make the danger radius cover the pull sphere: blastRadius(power) = pull + (float) BlackHoleEntity.coreHeight(pull). Keep the pull radius itself as SpaceBlast.radius(PULL_AT_MAX_POWER, power) for init(), and send the danger radius separately in the visual (e.g. in data, or derive it on the client) so the client check stays consistent."
    }
  ]
}
