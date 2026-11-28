Branch: the worktree branch (HEAD f3f6c84, main commit deec8b0)
Worktree: C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_043b5bd1-7b3-2
Commits: deec8b0 "V6 models: detail pass on all 44 models…" and f3f6c84, which removes an empty stray file.

Changes:
- I added a detail pass in tools/blender/specs/detail_v6.py. Each spec module ends with `models = _v6.wrap(models)`. It only adds child cubes inside existing groups. No group, pivot, scale or existing element name changed. New elements are named `v6_*`. Nothing new starts with "glass", so the JetRenderer glass rule is unaffected.
- faucon / gerfaut: stepped radome and probe base, belly keel, dorsal hump, hollow intakes (lip ring, dark bore, splitter), leading-edge slab and trailing flap, pylons with braces and shoes, a 2-ring nozzle, and an emissive core cube in nozzle_glow. Gear has a torque link, oleo collar, rounded tyre, hub caps and doors.
  - Faucon only: dorsal ridge and a single fin fillet.
  - Gerfaut only: wide LERX, twin nozzles, twin fin fillets and fin-tip lights.
- marteau: armoured cockpit tub, chin armour, 6-barrel gatling with spindle, clamp and muzzle ring, nacelle lip ring, fan face, spinner, exhaust rings and emissive cores.
- corbeau: hump layers, recessed dorsal intakes, inner wing skin layers, sawtooth trailing edge, flush bay doors, soot trough and an emissive slit exhaust in nozzle_glow.
- frelon: exhaust stacks, stub-wing pylons, rotor blade grips, pitch links and a rotating swashplate half, tail rotor guard, chin-turret collar and ammo box.
- rhino / hydre / taureau / mule:
  - Tanks: stepped glacis, bolted skirts, rim and hub cap on every road wheel, periscopes, stowage crates.
  - hydre: SAM tube openings with stripes, radar rim, struts and drive (inside the existing `radar` group).
  - taureau: recoil sleeve, muzzle-brake baffles, spades.
  - mule: bull bar, mirrors, spare-wheel hub, wheel hubs.
- Weapons and racks: muzzle bores, sway braces, ejector shoes, warning stripes.
- All bombs and missiles: nose step, type-colour bands, fin ring, and a glow tail cube on the rocket and the missile. singularity has a halo ring, tesla coil rings, nuke/titan a drag ring.
- Space set: greebles and emissive window strips on mothership and jupiter_station, solar panel frames, and a lumpy meteor_rock.
- docs/previews/contact_sheet_v6.png is new (script: tools/blender/contact_sheet_v6.py). All previews, .blend files and .bbmodel files were rebuilt.

Checks:
- IA parser: all models load.
- UV check passes for the 38 classic models and, through check_uv_v5.py, for the 6 V5 models. The combined validate.ps1 still prints "UV CHECK FAILED (352)" because its check_uv.py does not handle V5 rotated elements; this is not new.
- gradlew compileJava processResources: BUILD SUCCESSFUL.

New lang keys: {}

Risks:
- textures/entity/*.png were regenerated with the current painters because the UV atlas changed. Whoever does textures must re-run tools/textures/paint.py on top of these specs after merging, or their textures will not match the new UVs.
- I did not touch these spec items:
  - Canopy glass bubbles: changing them risked clipping the seats.
  - Gerfaut fin cant: the rudder pivots are Java-animated.
  - Track link ridges.
  - New animated groups (rotor blur disc, gear retract): Java code is outside my files.
  - P0 item fixes: models/item is outside my files.
- I did not rerun preview_loadout, preview_cockpit or icons.py, and I did not test in game. I only looked at the faucon close-up and the contact sheet.
