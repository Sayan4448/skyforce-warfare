## (1) Branch, checkout, commit
- Branch: `main`, worked directly in the checkout `C:\Users\Sayan\Desktop\test claude`.
- Commit: `74fab57`, "skeleton V5: …". The working tree is clean after it.
- Build: `.\gradlew.bat compileJava processResources --no-daemon` passes (BUILD SUCCESSFUL, exit 0). The log is `C:\Users\Sayan\Desktop\test claude\build-log.txt`, which git ignores.
- Nothing was launched: no game, no runServer or runClient, ports 25565 and 25575 untouched.
- Not done here: putting V4 into Prism Launcher. The user asked for it, but it is not part of this architect step, so it is still to do.
- There is no `graphify-out/` in this project, so `graphify update` does not apply.

## (2) Files
New, under `C:\Users\Sayan\Desktop\test claude\src\main\java\com\craftostudio\skyforce\`:
- `space\SpaceRemoteItem.java`
- `space\SpaceBlast.java`
- `space\SpaceVisualMessage.java`
- `space\SpaceEntity.java`
- `space\SpaceSetup.java`
- `space\client\SpaceVisuals.java`
- `space\client\SpaceClientSetup.java`
- Stubs: `space\cannon\{PlasmaBallEntity,JupiterCannonRemoteItem}.java`, `space\meteor\{MeteorEntity,MeteorRemoteItem}.java`, `space\blackhole\{BlackHoleEntity,BlackHoleRemoteItem}.java`, `space\mothership\{MothershipEntity,MothershipRemoteItem}.java`, `guided\{CruiseMissileEntity,MirvMissileEntity,WarheadEntity,CruiseMissileRemoteItem,MirvRemoteItem}.java`

Modified (architect-owned):
- `config\SkyConfig.java`, `config\SkyClientConfig.java`
- `registry\SkyItems.java`, `registry\SkyEntities.java`, `registry\SkySounds.java`
- `cinema\client\CinemaConfigScreen.java`
- `util\SkyExplosions.java`
- `C:\Users\Sayan\Desktop\test claude\src\main\resources\assets\skyforce\sounds.json`

Minimal edits outside my folders, for explosionScale and reuse:
- `bombs\{BombEffectEntity,ThermobaricBehavior,SingularityBehavior}.java`: scaled radii.
- `bombs\{BlockBudget,EllipsoidCursor}.java`: now public.
- `orbital\{OrbitalStrikeEntity,OrbitalRemoteItem}.java`, `orbital\client\OrbitalVisuals.java`: scaled radius, `MAX_RADIUS` raised to 128 on both server and client.
- `strike\AirstrikeRemoteItem.java` and `strike\client\AirstrikeCinematic.java`: scaled danger radius and nuke radius.
- `weapon\client\BBProjectileRenderer.java`: new public static `renderModel(BBModel, PoseStack, MultiBufferSource, int light, boolean near)`.

Docs:
- New: `C:\Users\Sayan\Desktop\test claude\docs\V5-CONTRACT.md`
- Committed: `C:\Users\Sayan\Desktop\test claude\docs\V5-RESEARCH.md`

## (3) Design and controls
Full signatures are in `docs/V5-CONTRACT.md` §0.

**Registered names**
- 6 items, durability 8, EPIC, glint, added to the creative tab after the airstrike remote.
- 7 entities. All are `updateInterval(1)` and `fireImmune`; size and tracking range:

| Entity | Size | Tracking range (chunks) |
|---|---|---|
| plasma_ball | 2×2 | 32 |
| meteor | 6×6 | 32 |
| black_hole | 2×2 | 32 |
| mothership | 8×4 | 32 |
| cruise_missile | 0.6 | 16 |
| mirv_missile | 1.4×6 | 32 |
| mirv_warhead | 0.6 | 24 |

- 12 sound events. In sounds.json they point at existing mod oggs for now (orbital_beam, thermobaric_blast, jet_flyby, nuke_blast, singularity_hum, big_explosion, orbital_charge, jet_afterburner, missile_launch, flare_launch), with `attenuation_distance` 96 to 512 and subtitles `subtitles.skyforce.<name>`.

**Config**
- Server, `[explosions]`: `explosionScale` (0.25 to 4.0, default 1.0).
- Server, new `[space]` section: `spaceCooldownTicks` (default 1200) and `spaceBreakBlocks` (default true; it also needs `explosionsBreakBlocks`).
- Client: `cinematicSpace` (default true), with a 4th toggle in Mods > SkyForce > Config.
- Helpers: `SkyConfig.explosionScale()`, `SkyConfig.scaled(float|double)`, `spaceCooldownTicks()`, `spaceBreaksBlocks()`, `SkyClientConfig.cinematicSpace()`, `screenShake()`.

**Where explosionScale is applied (modules must not re-apply it)**
- `SkyExplosions.explode` covers every normal bomb, bomblet, rocket, missile, TV missile, shell and artillery shell. Vanilla power is capped at 40.
- `BombEffectEntity.spawn` covers the 12 special bombs, nuke included.
- The fixed thermobaric and singularity craters.
- The orbital radius, its tooltip and its danger zone.
- The airstrike danger radius and the cinematic's nuke distance.
- `SpaceBlast.radius`.

**`SpaceRemoteItem`** (abstract `launch(ServerLevel, ServerPlayer user, Vec3 target, int power, boolean cinematic)` returning boolean, plus `blastRadius(int)` and `descriptionFallback()`)
- Power 1 to 5, default 3: sneak + mouse wheel stops at the ends, sneak + right click wraps. It goes through `RemoteSelectMessage`, so it also works while recharging.
- Action bar and tooltip show the power and radius.
- Right click aims with `RemoteTargeting`, range 256, capped by simulation distance. It refuses targets where entities don't tick, and charges nothing then.
- Recharge is kept per player and per remote in persisted data. It survives relog, death and dimension change; the vanilla cooldown is only its client mirror, re-synced on login.
- Creative gets 20 ticks and no durability cost.
- The danger zone (radius + 6) is decided before `launch()`. Inside it there is no cinematic, only the red DANGER line.
- The client shows "Recharging: N s" when the vanilla cooldown blocks use().
- The base charges recharge, durability and stat only when `launch()` returns true.
- `needsTarget()` is false for the cruise missile.
- Current placeholder `launch()`: each remote does a plain `SpaceBlast` on the target so the shared code can be tested. The cruise missile replies "Not available yet" and charges nothing.

**`SpaceBlast.start(level, center, owner, direct, power, spec)`**
- Spec builder: radius at power 5, then `damage`, `reach`, `knockback`, `squash`, `grow`, `noBlocks`, `nuclear`, `fire`, `debris`, `kind`, `style`, `sound`.
- Radius = r × power/5 (min 3) × explosionScale, max 160.
- Impact effects: near and far (512) sound and particles, plus a shared far visual drawn client-side: flash, one ground ring per power level, glow and camera shake (respects `screenShake` and the accessibility slider).
- One `onExplosionStart` veto. Then a damage wave that goes through Detonate, the PvP gate and the creative/spectator skip.
- Spherical or flattened crater carved inside the shared `BlockBudget`, with a BreakEvent from the owner's FakePlayer, `mayInteract` and world border on each block. No drops, containers emptied, blast-proof blocks kept unless `nuclear()`. Optional floor fire and falling-block debris.
- A missing owner or a veto disarms it completely.
- Running blasts are saved in SavedData `skyforce_space_blasts` and resume after a restart. They pause while their centre isn't simulated.
- Public helpers for continuous effects: `veto`, `targets`, `isTarget`, `mayAffect`, `source`, `hurt`, `push`, `away`, `distToBox`, `fake`, `mayEdit`, `breakable`, `blastProof`, `remove`.

**`SpaceVisualMessage`** (s2c on channel `skyforce_space`)
- Fields: kind, key, pos, radius, power, age, flags, dir, data.
- Kinds: BLAST=0, PLASMA_BALL=1, METEOR=2, BLACK_HOLE=3, MOTHERSHIP=4, CRUISE_MISSILE=5, MIRV=6.
- Flags: USER, END, CINEMATIC, A to D.
- `broadcast(...)` sends to players within range; `SpaceVisuals.register(kind, handler)` is the client dispatcher.

**`SpaceEntity`** (base of the stubs)
- Holds owner UUID (fail closed), synced power, target, cinematic flag, age.
- Never hurt or exploded; excluded from SpaceBlast via `ignoreExplosion`.
- Inflated culling box, 512-block render distance, op-only NBT, safety discard after 6000 ticks.
- `SpaceClientSetup` registers fallback NoopRenderers at HIGHEST priority; each module's normal-priority renderer replaces them.

**Controls**
- Sneak + mouse wheel or sneak + right click: power.
- Right click on a block: fire.
- The cruise missile keys (Z/S/Q/D, Space, F, Shift) are not implemented yet. They will reuse the TV missile pattern; no new SkyKeys are needed.

## (4) New lang keys
```json
{
"item.skyforce.jupiter_cannon_remote": ["Canon de Jupiter", "Jupiter Cannon"],
"item.skyforce.meteor_remote": ["Frappe planétaire", "Planetary Strike"],
"item.skyforce.black_hole_remote": ["Trou noir", "Black Hole"],
"item.skyforce.mothership_remote": ["Vaisseau-mère alien", "Alien Mothership"],
"item.skyforce.cruise_missile_remote": ["Missile de croisière piloté", "Piloted Cruise Missile"],
"item.skyforce.mirv_remote": ["Missile à têtes multiples", "MIRV Missile"],
"entity.skyforce.plasma_ball": ["Boule de plasma", "Plasma Ball"],
"entity.skyforce.meteor": ["Fragment de lune", "Moon Fragment"],
"entity.skyforce.black_hole": ["Trou noir", "Black Hole"],
"entity.skyforce.mothership": ["Vaisseau-mère alien", "Alien Mothership"],
"entity.skyforce.cruise_missile": ["Missile de croisière", "Cruise Missile"],
"entity.skyforce.mirv_missile": ["Missile balistique MIRV", "MIRV Missile"],
"entity.skyforce.mirv_warhead": ["Ogive MIRV", "MIRV Warhead"],
"subtitles.skyforce.jupiter_cannon_fire": ["Le canon de Jupiter tire", "Jupiter cannon fires"],
"subtitles.skyforce.plasma_impact": ["Impact de plasma", "Plasma impact"],
"subtitles.skyforce.meteor_entry": ["Un météore rugit dans le ciel", "Meteor roars overhead"],
"subtitles.skyforce.meteor_impact": ["Impact de météore", "Meteor impact"],
"subtitles.skyforce.black_hole_open": ["Un trou noir s'ouvre", "Black hole opens"],
"subtitles.skyforce.black_hole_collapse": ["Le trou noir s'effondre", "Black hole collapses"],
"subtitles.skyforce.portal_open": ["Un portail s'ouvre", "Portal opens"],
"subtitles.skyforce.mothership_hum": ["Bourdonnement du vaisseau-mère", "Mothership hums"],
"subtitles.skyforce.mothership_beam": ["Rayon du vaisseau-mère", "Mothership beam fires"],
"subtitles.skyforce.cruise_boost": ["Booster du missile de croisière", "Cruise missile boosts"],
"subtitles.skyforce.mirv_launch": ["Décollage d'un missile balistique", "ICBM launches"],
"subtitles.skyforce.mirv_split": ["Les ogives se séparent", "Warheads separate"],
"config.skyforce.cinematic_space": ["Cinématiques des armes spatiales", "Space weapon cinematics"],
"config.skyforce.cinematic_space.tooltip": ["Celui qui tire avec une télécommande spatiale la voit depuis l'espace, puis l'impact (jamais dans la zone d'explosion).", "The player who fires a space remote watches it from space, then the impact (never inside the blast zone)."],
"tooltip.skyforce.jupiter_cannon_remote.desc": ["Une station sur l'anneau de Jupiter charge et tire une boule de plasma géante sur la cible", "A station on Jupiter's ring charges and fires a giant plasma ball at the target"],
"tooltip.skyforce.meteor_remote.desc": ["Fait sortir de son orbite un énorme fragment de lune qui s'écrase sur la cible", "Pushes a huge moon fragment out of orbit onto the target"],
"tooltip.skyforce.black_hole_remote.desc": ["Ouvre un trou noir au-dessus de la cible : il aspire tout, puis s'effondre", "Opens a black hole above the target: it pulls everything in, then collapses"],
"tooltip.skyforce.mothership_remote.desc": ["Appelle un vaisseau-mère alien par un portail : il tire un rayon vert géant sur la cible", "Calls an alien mothership through a portal: it fires a giant green beam on the target"],
"tooltip.skyforce.cruise_missile_remote.desc": ["Lance un gros missile de croisière que vous pilotez depuis sa caméra de nez", "Launches a big cruise missile you pilot from its nose camera"],
"tooltip.skyforce.mirv_remote.desc": ["Un missile balistique rentre au-dessus de la cible et se sépare en un anneau d'ogives", "An ICBM re-enters above the target and splits into a ring of warheads"],
"tooltip.skyforce.space_remote.use": ["Clic droit sur un bloc (jusqu'à %s blocs)", "Right click on a block (up to %s blocks)"],
"tooltip.skyforce.space_remote.use_free": ["Clic droit : lancer (portée %s blocs)", "Right click: launch (range %s blocks)"],
"tooltip.skyforce.space_remote.power": ["Puissance : %s/5 (rayon %s blocs)", "Power: %s/5 (radius %s blocks)"],
"tooltip.skyforce.space_remote.power_keys": ["Sneak + molette ou sneak + clic droit : changer la puissance", "Sneak + mouse wheel or sneak + right click: change the power"],
"tooltip.skyforce.space_remote.recharge": ["Recharge : %s s", "Recharge: %s s"],
"tooltip.skyforce.space_remote.warning": ["Restez à plus de %s blocs de la cible !", "Stay more than %s blocks away from the target!"],
"message.skyforce.space.power": ["%s, puissance : %s %s/5 (rayon %s blocs)", "%s power: %s %s/5 (radius %s blocks)"],
"message.skyforce.space.launched": ["%s : cible verrouillée", "%s: target locked"],
"message.skyforce.space.cooldown": ["Recharge : %s s", "Recharging: %s s"],
"message.skyforce.space.no_target": ["Aucune cible à portée (%s blocs)", "No target in range (%s blocks)"],
"message.skyforce.space.danger": ["DANGER : vous êtes dans la zone d'explosion !", "DANGER: you are in the blast zone!"],
"message.skyforce.space.unavailable": ["Pas encore disponible", "Not available yet"]
}
```

## (5) Integration requests
- **data**: add the lang keys above. Add `models/item/<6 ids>.json` (item/generated → `skyforce:item/<id>`). Until then the 6 items show the missing texture. Add the recipes, and update `docs/RECIPES.md` and `docs/CONTROLES.md` (power selection, cruise missile keys).
- **textures**: the 6 item icons and `textures/effect/space/**`.
- **sound**: replace only the `"name"` of the 12 V5 entries in sounds.json. Keep `attenuation_distance` at 160 or more on the big events, because the far copies of `SpaceBlast` depend on it.
- **cannon-meteor, blackhole-mothership, missiles**:
  - Replace the PLACEHOLDER `launch()` in your remote: spawn your entity with `setup(pos, user, power, target, cinematic)`, then `level.addFreshEntity`.
  - Register a renderer for your entities in your own client setup, at normal priority.
  - Register `SpaceVisuals.register(kind, handler)` for your far visual and broadcast `SpaceVisualMessage` every 5 to 10 ticks.
  - Put your own c2s/s2c messages on your own channel (`skyforce_<module>`), never on `skyforce_space`.
  - Call `SpaceBlast` (or its `veto`/`targets`/`hurt`/`mayEdit` helpers) for anything that hurts or breaks.
  - Do not re-apply explosionScale.
- **missiles**: `MirvRemoteItem.blastRadius` must cover the ring plus one warhead radius. The cruise missile may be re-based on `TvMissileEntity`, keeping the `(EntityType, Level)` constructor.
- **orbital-anim**: nothing is needed from me. The strike radius can now reach 128 (explosionScale), so the cinematic danger guard (`radius + 4`) already uses the scaled value.
- **Known limit**: the client "Recharging: N s" readout is estimated from the full recharge. After a relog it shows a bit short until the server re-answers; the server check is the authority.

## (6) In-game checks and expected results
1. **Creative tab**: the 6 remotes appear after the airstrike remote, with a glint. Each tooltip shows the description, the use line, "Power: 3/5 (radius 12 blocks)" (Jupiter cannon at power 3), the keys, "Recharge: 60 s" and the red warning.
2. **Power**: hold the Jupiter cannon and sneak + scroll. The action bar shows "Jupiter Cannon power: ■■■■□ 4/5 (radius 16 blocks)" with a click sound, and it stops at 1 and 5. Sneak + right click wraps 5→1. It also works during the recharge.
3. **Placeholder blast** (survival, power 5, block 60 blocks away):
   - Blue flash, 5 staggered ground rings, a lingering glow.
   - A sphere-shaped crater about 20 blocks in radius, carved over about 10 ticks.
   - Damage and knockback on mobs; the plasma_impact (thermobaric) sound.
   - The action bar says "Jupiter Cannon: target locked", and durability drops to 7/8.
   - Right click again: "Recharging: 60 s", and nothing fires.
4. **Recharge across relog**: during the recharge, quit and rejoin. The cooldown overlay is back, and a right click still says it is recharging until 60 s after the shot.
5. **Danger zone**: fire at a block about 10 blocks away. The red bold DANGER line appears, the blast still happens, and the player can move.
6. **Meteor and black hole**: the meteor remote at power 5 gives a radius-30 crater, slightly flattened, with up to 48 surface blocks thrown out that land as blocks and drop nothing. The black hole gives a radius-14 crater with no knockback.
7. **Cruise missile remote**: right click shows "Not available yet". Nothing is charged: no cooldown, no durability loss.
8. **explosionScale**:
   - Set `explosionScale = 2.0` in `world/serverconfig/skyforce-server.toml`, then reload the world.
   - A normal bomb or missile crater is about twice as big.
   - Orbital power 5: tooltip radius 44, and the dome reaches 44.
   - Nuke: radius 80.
   - Jupiter cannon tooltip at power 5: radius 40.
   - At 0.25: everything is about four times smaller (space blasts never go below about 1 block).
9. **Protections**:
   - With `spaceBreakBlocks = false` or `explosionsBreakBlocks = false`: damage and visuals, but no crater.
   - Fired inside spawn protection or a claim (as a non-op): no blocks broken there.
   - PvP off: a second player in the blast is not hurt, while the shooter himself is.
   - A blast whose owner is offline after a restart: cosmetic only.
10. **Far visual**: a second player 300 to 500 blocks away (the shooter's area must be ticking) sees the flash and rings and hears a faint boom.
11. **Restart mid-crater**: fire the meteor at power 5 with explosionScale 4 and save/quit while it carves. After reload the crater keeps carving from where it stopped.
12. **Stub entities**: `/summon skyforce:mothership ~ ~10 ~` causes no crash and shows nothing (NoopRenderer). The entity removes itself after 5 minutes.
13. **Config screen**: Mods > SkyForce Warfare > Config has a 4th toggle, "Space weapon cinematics", saved to `skyforce-client.toml` as `cinematicSpace`. The Done button sits below it.
14. **Regression**: the orbital strike, airstrike and 12 bombs at scale 1.0 behave exactly as in V4.

