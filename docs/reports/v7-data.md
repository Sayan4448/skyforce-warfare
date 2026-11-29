Data work is done, the build passes and it is committed.
Branch: worktree-wf_7b056245-752-7
Worktree: C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_7b056245-752-7
Commit: 476feec "V7 data: ..."
Build: `compileJava processResources` returned BUILD SUCCESSFUL. The log is in build-log.txt in the worktree; it is not committed.

What changed:
- Item model `assets/skyforce/models/item/alien_invasion_remote.json` (handheld).
- New texture `textures/item/alien_invasion_remote.png` (16x16). It is a hue shift of our own `mothership_remote.png`, so no outside or generated asset.
- Recipe `data/skyforce/recipes/alien_invasion_remote.json` with pattern ESE/XCX/ETE:
  - E = echo shard
  - S = sculk catalyst
  - X = ender eye
  - C = skyforce:orbital_core
  - T = skyforce:targeting_computer
- The item is added to the recipe-unlock advancement `advancements/recipes/skyforce.json`.
- 8 new keys in each of en_us and fr_fr, appended without changing existing keys. The append was checked to parse as valid JSON.
- `docs/CONTROLES.md`: title moved to V7, an intro line, and a new § 15 covering dodge, attack modes, invasion remote and cockpit muffle (`cockpitMuffle`).
- `docs/RECIPES.md`: Invasion alien entry.

```json
{"item.skyforce.alien_invasion_remote":["Invasion alien","Alien Invasion"],
 "item.skyforce.alien_invasion_remote.description":["Clic droit sur un bloc (jusqu'à 256 blocs) : un trou de ver ... tripodes ... drones ...","Right click a block (up to 256 blocks away): a wormhole ... tripods ... drones ..."],
 "tooltip.skyforce.alien_invasion_remote.desc":["Ouvre un trou de ver : des tripodes et des drones aliens envahissent la zone visée","Opens a wormhole: alien tripods and drones invade the target area"],
 "entity.skyforce.alien_tripod":["Tripode alien","Alien Tripod"],
 "entity.skyforce.alien_drone":["Drone alien","Alien Drone"],
 "entity.skyforce.wormhole":["Trou de ver","Wormhole"],
 "config.skyforce.cockpit_muffle":["Cockpit insonorisé","Muffled cockpit"],
 "config.skyforce.cockpit_muffle.tooltip":["Dans un avion ou un hélicoptère vu en 1re personne, les bruits extérieurs ... étouffés","In a plane or helicopter seen in first person, the outside sounds ... muffled"]}
```

Risks:
- **Keys are from main only.** I took translatable keys from the architect commit on main. Keys the aliens, flight-audio, space-fix and bomber modules add in parallel (for example `message.skyforce.alien_invasion.*`) are not covered. Grep their branches after merge and add them.
- **No toggle uses the cockpit-muffle keys yet.** `CinemaConfigScreen` (not in my ownership) has no toggle for `config.skyforce.cockpit_muffle`. The docs give the `.toml` route first.
- **Docs describe planned behaviour.** § 15 follows the spec (double-tap Q/D roll that can break a missile lock, two mothership modes "profond et précis / large et dispersé", engine start-up noise gone). Check it against what the modules actually build.
- **Description text is the same kind of guess.** The item description talks about the tripod heat ray and drone escorts. Align it with the aliens module's real `launch()`.
- **Line endings.** The lang and advancement files were written with LF line endings; git warns it will convert them to CRLF. This is cosmetic.

