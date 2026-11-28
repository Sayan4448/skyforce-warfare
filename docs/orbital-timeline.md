# Orbital strike timeline

Source of truth: `orbital/OrbitalTimeline.java`. Ticks are counted from the right-click (20 ticks = 1 s).
The server syncs the age every tick; every client draws the same sequence from it, including players who arrive mid-strike.

| Ticks | Seconds | Phase | What you see / hear | Server effect |
|---|---|---|---|---|
| 0 | 0.0 | CHARGE | `orbital_charge` sound. Red target marker fades in on the ground (size = dome radius), with a small spinning reticle | — |
| 0, 9, 18, 27 | 0.0–1.35 | CHARGE | Rings 1–4 appear one after another, 26 / 32 / 38 / 44 blocks up. They are tilted 38–59°, spin in alternating directions and accelerate. Energy particles spiral inward | — |
| 18–56 | 0.9–2.8 | CHARGE | Energy core grows at 35 blocks up. The rings flatten (flat by ~70 % of their life), shrink and rise or sink toward the core, and turn white | — |
| 25–60 | 1.25–3.0 | CHARGE | Flickering red guide laser from the core to the target. White sparks rise from the blast-zone edge | — |
| 56–64 | 2.8–3.2 | CHARGE → BEAM | Rings collapse into the core, which flares to about 18 blocks wide, with a firework burst | — |
| 60 | 3.0 | BEAM | `orbital_beam` sound. The beam drops from 150 blocks up | — |
| 63 | 3.15 | BEAM | **Impact.** The beam lands at 1.6× width, with an explosion burst, a white flash (up to ~55 %), a strong camera kick and a scorch shockwave ring | Beam damage starts |
| 63–100 | 3.15–5.0 | BEAM | Pulsing beam: white core, cyan glow, blue haze, swirl and filament cylinders, with energy flowing down. Lava, flames, smoke and sparks at the base | Every 5 ticks, 20 damage plus 6 s of fire to everything within 3.5 blocks of the beam axis, from 4 blocks below the impact up to 150 blocks above (aircraft too). The crater (radius 4) is drilled progressively |
| 90–100 | 4.5–5.0 | BEAM | The beam collapses, the impact point swells white and energy gathers inward | — |
| 100 | 5.0 | DOME | **Burst.** `orbital_dome` sound plus a low boom. Full white flash, the strongest camera shake, explosion emitters and a ring of clouds | Dome kill starts |
| 100–140 | 5.0–7.0 | DOME | The dome expands to `orbitalRadius` (ease-out: half radius after ~4 ticks). Its rim is bright (fresnel) over a hex pattern, white-hot cooling to cyan, with a glowing edge on the ground. A ground shockwave races out to 1.7× the radius (ticks 100–130) | Every tick, each entity touching the dome takes 100 000 explosion damage with the owner as attacker. IA vehicles are destroyed. Dropped items and XP are spared. Blocks are removed shell by shell behind the dome front |
| 140–170 | 7.0–8.5 | FADE | The dome fades out and grows 6 %. A smoke column rises, embers glow in the crater and ash falls | Blocks continue to be removed if the budget lags |
| ≥ 170 | 8.5+ | DONE | Nothing is rendered | The entity removes itself once block work is done (hard cap: 2 minutes) |

## Block destruction
- Blocks are only removed when `orbitalBreakBlocks = true`.
- The area is a ball of radius `orbitalRadius` around the impact block. Removal runs from the centre outward, one integer shell after another.
- Removal never gets ahead of the visual front: the beam crater reaches radius 4, then the dome front takes over.
- Each tick costs at most `orbitalMaxBlocksPerTick` work units (visited positions). The default radius of 22 is about 45 000 positions, so it finishes during the dome expansion. Radius 64 is about 1.1 million positions and keeps going invisibly for about 15 s.
- These are skipped:
  - air;
  - unbreakable blocks (destroy speed < 0);
  - unloaded chunks (chunks are never force-loaded);
  - blocks outside the world border;
  - spawn-protected blocks when the owner is online.
- Container contents are cleared first (`Clearable`), so nothing drops and nothing can be duplicated.
- Inner shells skip neighbour updates, because their neighbours are removed too. The two outer shells update normally, so water flows in and sand falls at the crater rim.

## Screen effects
- Camera shake works from the impact out to `max(96, 6 × radius)` blocks and is scaled by the *Distortion Effects* slider.
- The white flash works out to `max(160, 8 × radius)` blocks and is reduced to 20 % by *Hide Lightning Flashes*.

## Capture tips
- **Rings:** the best shot is from about 40 blocks away, 20 blocks up, during ticks 30–55.
- **Beam landing:** tick 63.
- **Dome burst:** tick 100; record from 60–100 blocks away to see the whole dome.

## V4: power levels, far visuals, cinematic
- **Power level 1-5** (on the remote, sneak + wheel / sneak + right click; the orbital beacon always fires level 5).
  The charge is the same at every level (rings 0-60, beam lands at 63). Then:

  | level | radius (config 22) | beam ends (dome bursts) | dome full | gone | beam pulse | dome damage |
  |---|---|---|---|---|---|---|
  | 1 | 4.4 | 80 | 104 | 134 | 4 | 30 |
  | 2 | 8.8 | 85 | 113 | 143 | 8 | 60 |
  | 3 | 13.2 | 90 | 122 | 152 | 12 | 90 |
  | 4 | 17.6 | 95 | 131 | 161 | 16 | 120 |
  | 5 | 22 | 100 | 140 | 170 | 20 | 100 000 (kills) |

  Radius = `orbitalRadius` x level / 5 (at least 4). Shake and flash are scaled by 0.6 (level 1) to 1 (level 5).
- **Seen from far:** the strike entity is no longer drawn and no longer syncs its age. Every 10 ticks the server sends
  `OrbitalVisualMessage` (position, radius, level, age) to every player of the level within 512 blocks. Clients draw the
  strike, its particles, shake and flash from that (`orbital.client.OrbitalVisuals`), even far outside entity tracking
  range; a strike that stops sending (outside simulation distance) freezes after 15 ticks. Sounds also get fixed-range
  copies out to 512 blocks.
- **Cinematic** (shooter only, client option `cinematicOrbital`): space approach on the giant planet (age 0-22), rings
  forming and spinning up around the satellite (22-54), the shot down into the planet (54-64, white flash), then the
  ground view of the beam and dome until the fade.
