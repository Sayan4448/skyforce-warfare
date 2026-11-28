{
  "findings": [
    {
      "file": "src/main/java/com/craftostudio/skyforce/orbital/client/OrbitalCinematic.java",
      "line": 37,
      "severity": "minor",
      "title": "The impact aftermath is mostly hidden by the white fade, and the preview overstates what is seen",
      "evidence": "IMPACT_SHOT_END = (int) SpaceScene.IMPACT + 1 = 64. ImpactShot.tick() ends the shot as soon as strike.age() >= 64. CinematicDirector then runs a 4-tick white FADE_OUT (fadeOutTicks 4, colour 0xFFFFFF), so the overlay is about 37% white at age 65.5 and about 75% at age 67. SpaceScene.impactShock() animates over 14 ticks (IMPACT..IMPACT+14), so only about 1 tick of the shockwave shows unobstructed before it washes out. docs/orbital-v5-preview.py render() draws the letterbox bars but no fade overlay, so its frames 'impact 64 / 65.5 / 67' show a clear expanding ring that the game will not show. In-game check #4 ('Flash, shake, a shockwave spreading over the surface... then a white fade') promises more than will be visible.",
      "fix": "Hold the impact shot a few ticks after the hit, for example IMPACT_SHOT_END = IMPACT + 3 with fadeOutTicks 3, and tighten the shockwave to about 6 ticks so its spread happens before the fade. Alternatively, make the preview apply the director's fade alpha so the framing check is honest. The GroundShot still starts while the beam burns (beamEnd >= 80)."
    },
    {
      "file": "src/main/java/com/craftostudio/skyforce/orbital/client/OrbitalCinematic.java",
      "line": 146,
      "severity": "minor",
      "title": "Spec visibility: the core's formation and its departure from the ring are each on screen for well under half a second",
      "evidence": "Sparks gather from age 0.5 to 11 (SpaceScene sparks: s0 = 0.5 + 5.5*h1). RingShot.fadeInTicks() = 8 is a black fade, about 50% black at age 4, so the 'something starts to form' moment Sayan asked for is visible for only about 0.3-0.4 s before ignition at 11. At the other end, RELEASE = 56 and RING_SHOT_END = 57 with fadeOutTicks 0: the core is seen leaving the ring for exactly 1 tick (50 ms) before the hard cut. The contract asks for 'sortie par raccord Hermite vers la petite planète bleue', and Sayan asked for 'il quitte l'anneau et file vers la petite planète'. The straight flight is only seen in the 6-tick ImpactShot.",
      "fix": "Shorten the black fade-in to about 3 ticks. Hold the ring shot 2-3 ticks past RELEASE (RING_SHOT_END = RELEASE + 3), with the aim easing from WIDE_LOOK toward corePos(age) so the departure reads. Or release a few ticks earlier and keep the same exponential profile, giving a longer flight; BLUE is recomputed from EXIT_SPEED*(IMPACT-RELEASE) automatically."
    },
    {
      "file": "src/main/java/com/craftostudio/skyforce/orbital/client/OrbitalClientEvents.java",
      "line": 63,
      "severity": "minor",
      "title": "The world HUD flash now fires about 3 ticks before the impact the space scene shows",
      "evidence": "CinematicDirector.onOverlay (line 359) lets ORBITAL_FLASH_ID draw during cinematics. renderFlash uses OrbitalTimeline.flash(age), which ramps 0.55*smoothstep(CHARGE_END=60, BEAM_LAND=63). The camera marker is at the shooter's eyes. With default radius 22 at power 5 and the shooter 60 blocks away, falloff is about 0.54, so the screen washes to about 17% pale white at age 62 and about 24% at 63, plus the vignette. Closer shooters (radius + 4) get about 35%. In V4 this matched the FireShot (the beam fired at 60). In V5 the ImpactShot shows the core still in flight at 60-63, and its scene flash happens at 63, so the HUD wash arrives before the hit and dulls it.",
      "fix": "Skip the orbital flash overlay while CinematicDirector shows a scene shot, for example a static CinematicDirector.sceneActive() checked at the top of renderFlash. Or start the shooter's flash at BEAM_LAND. OrbitalClientEvents is not an orbital-anim file, so file this as an integration request."
    },
    {
      "file": "src/main/java/com/craftostudio/skyforce/orbital/client/OrbitalCinematic.java",
      "line": 137,
      "severity": "minor",
      "title": "New caption keys are still missing in the data worktree, so French players see English captions",
      "evidence": "RingShot.caption() uses hud.skyforce.cinema.orbital.form and hud.skyforce.cinema.orbital.laps with English fallbacks. The data worktree (wf_02d9b2bc-9d4-10, commit 18eed5b) already rewrote skyforce.config.cinematic_orbital.tooltip for the V5 cinematic. But its fr_fr.json and en_us.json still contain only .link, .charge, .fire and .impact (lines 362-365), with no .form and no .laps. Sayan plays in French and would see 'JUPITER'S RING - CORE FORMING' and 'CHARGING - POWER 5/5 - LAP 3' in English.",
      "fix": "At integration, add \"hud.skyforce.cinema.orbital.form\": \"ANNEAU DE JUPITER - LE CŒUR SE FORME\" / \"JUPITER'S RING - CORE FORMING\" and \"hud.skyforce.cinema.orbital.laps\": \"CHARGE - PUISSANCE %s/5 - TOUR %s\" / \"CHARGING - POWER %s/5 - LAP %s\" to fr_fr.json and en_us.json, as the builder requested."
    }
  ]
}
