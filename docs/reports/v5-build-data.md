## data V5: report

The V5 data work is committed as `18eed5b` on top of the architect skeleton `74fab57`.
- `compileJava processResources` passes ("BUILD SUCCESSFUL in 14s").
- My validator prints "OK, no errors": FR and EN have the same 381 keys with the same `%` placeholders, there are no recipe collisions, and every key the code uses exists.
- I edited only files the data role owns: lang, item models, recipes and the recipe advancement, `docs/RECIPES.md` and `docs/CONTROLES.md`. No Java. No key was removed.
- The game was not launched.

### (1) Branch, checkout, commit
- Branch: `worktree-wf_02d9b2bc-9d4-10`
- Checkout: `C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_02d9b2bc-9d4-10`
- Commit: `18eed5b` ("data V5: ...")

### (2) Files
Paths under `src/main/resources/` unless noted.
- **Lang:** `assets/skyforce/lang/fr_fr.json` and `en_us.json`.
  - 57 new keys and 2 reworded keys in each file, 381 keys in total.
  - I kept the existing line order and put each new key at its alphabetical place in the sorted top of the file. Nothing was appended at the end, so other branches that append keys there should merge without conflict.
- **Item models (6 new):** `assets/skyforce/models/item/{jupiter_cannon_remote,meteor_remote,black_hole_remote,mothership_remote,cruise_missile_remote,mirv_remote}.json`. Each is `item/handheld` with `layer0` = `skyforce:item/<id>`.
- **Recipes (6 new):** `data/skyforce/recipes/<same 6 ids>.json`. `data/skyforce/advancements/recipes/skyforce.json` now unlocks all 56 recipes.
- **Docs:**
  - `docs/RECIPES.md` is regenerated. It has a new section "Armes spatiales (V5)", a 5th progression step and V5 balance notes.
  - `docs/CONTROLES.md` is rewritten for V5:
    - §8: the redone orbital cinematic.
    - §9 (new): the space weapons, sneak power, danger zone, cinematics and how to fly the cruise missile.
    - §10: the cinematic toggle.
    - §11 (new): server settings `explosionScale`, `spaceCooldownTicks` and `spaceBreakBlocks`.
    - Sections renumbered, new troubleshooting rows.
- **Scripts** (kept out of the repo), in `C:\Users\Sayan\AppData\Local\Temp\claude\89d6f6adfb8dfaf7\91ce9c38-0051-4ae7-b2fa-a419cb071c1d\scratchpad\datagen5\`:
  - `gen_v5.py` writes the files and validates them. Run it with `python -I gen_v5.py <repo>`. It is safe to run again, so use it after the merge.
  - `gen_md_v5.py` builds RECIPES.md.
  - `v5_keys.json` holds the keys.

### (3) Design and controls

**What the validator checks:**
- JSON parses (126 files).
- FR and EN have the same keys, with matching `%` placeholders.
- Every ingredient exists in vanilla 1.20.1, IA 1.5.0 or SkyItems.
- No recipe collides with vanilla, IA or skyforce recipes, mirrored or shapeless. The detector tests itself.
- Every item has a model, a recipe and a name, and the advancement matches the recipe set.
- Every entity has a name.
- All 6 remotes have a `.description`.
- Every key used in the Java code or `sounds.json` exists. This includes the dynamic `tooltip.skyforce.<id>.desc` and the config `key + ".tooltip"` keys.
- The EN placeholder counts match the code fallbacks.

**Recipes:** cost follows destruction, counted in nether stars (an orbital core counts as 1 star). Each recipe gives 1 item. The radius is at power 5, before `explosionScale`.

| Remote | Grid | Ingredients | Stars | Radius at P5 |
|---|---|---|---|---|
| cruise_missile_remote | `DSD / TJT / MEM` | diamond ×2, spyglass, targeting_computer ×2, jet_engine, missile ×2, ender_eye | 0 | 8 |
| mirv_remote | `MNM / TJT / MRM` | missile ×4, nether_star, targeting_computer ×2, jet_engine, radar_unit | 1 | 16 |
| jupiter_cannon_remote | `·L· / BCB / DTD` | lightning_rod, blaze_rod ×2, orbital_core, diamond ×2, targeting_computer | 1 | 20 |
| black_hole_remote | `ENE / OCO / ETE` | ender_eye ×4, nether_star, crying_obsidian ×2, orbital_core, targeting_computer | 2 | 14 + pull |
| mothership_remote | `SBS / XCX / STS` | shulker_shell ×4, beacon, end_crystal ×2, orbital_core, targeting_computer | 2 (core + beacon) + End city | 26 |
| meteor_remote | `NPN / KCK / MTM` | nether_star ×2, piston, netherite_ingot ×2, orbital_core, magma_block ×2, targeting_computer | 3 + 2 netherite | 30 |

**Controls, as documented in CONTROLES §9:**
- **Power 1-5:** sneak + scroll (stops at 1 and 5) or sneak + right click (wraps from 5 back to 1). It also works while recharging.
- **Fire:** right click on a block, up to 256 blocks. The cruise missile needs no block.
- **Recharge:** 60 s by default, per player and per remote, kept across relog, death and dimension change. 8 uses. In creative: 1 s between shots and no wear.
- **Danger zone:** blast radius + 6 blocks. Inside it there is no cinematic, only the red DANGER line.
- **Cruise missile:**
  - Z/S: pitch · Q/D: turn · Space: boost · F: detonate · Shift: abort.
  - The player's body stays where it is.
  - It has no cinematic.
- **Server settings:** in `<world>/serverconfig/skyforce-server.toml`.
  - `explosionScale` (section `explosions`) goes from 0.25 to 4. The radius is capped at 160 blocks.
  - I also corrected the old docs, which pointed to `config/skyforce-server.toml`.

**Fixed along the way:** the V4 `jet.client.JetHud` uses `skyforce.hud.pitch`, `bank` and `inverted`, which were not in the lang files, so English players saw the French fallbacks "TANG", "INCL" and "DOS". EN now reads PITCH, BANK and INVERTED. FR keeps the code fallbacks.

### (4) New and changed lang keys `{key: [fr, en]}`
Two keys are rewordings, not new: `config.skyforce.cinematic_orbital.tooltip` and `skyforce.config.cinematic_orbital.tooltip` (they now describe the V5 cinematic).
```json
{
"config.skyforce.cinematic_orbital.tooltip": ["Celui qui tire voit, dans l'espace, un cœur d'énergie se former sur l'anneau de Jupiter, en faire le tour de plus en plus vite puis filer vers la planète bleue ; ensuite l'impact.", "The player who fires sees, in space, an energy core form on Jupiter's ring, race around it faster and faster, then shoot off toward the blue planet; then the impact."],
"config.skyforce.cinematic_space": ["Cinématiques des armes spatiales", "Space weapon cinematics"],
"config.skyforce.cinematic_space.tooltip": ["Celui qui tire avec une télécommande spatiale (canon de Jupiter, frappe planétaire, trou noir, vaisseau-mère, missile à têtes multiples) la voit depuis l'espace, puis l'impact. Jamais quand il est dans la zone d'explosion.", "The player who fires a space remote (Jupiter cannon, planetary strike, black hole, mothership, MIRV) watches it from space, then the impact. Never inside the blast zone."],
"config.skyforce.explosion_scale": ["Taille des explosions", "Explosion size"],
"config.skyforce.explosion_scale.tooltip": ["Multiplie le rayon de toutes les explosions et de tous les cratères SkyForce (bombes, missiles, obus, frappe orbitale, armes spatiales), en plus de la puissance de la télécommande. De 0,25 à 4 ; 1 = normal. Réglage du serveur.", "Multiplies the radius of every SkyForce explosion and crater (bombs, missiles, shells, orbital strike, space weapons), on top of the remote power level. From 0.25 to 4; 1 = normal. Server setting."],
"entity.skyforce.black_hole": ["Trou noir", "Black Hole"],
"entity.skyforce.cruise_missile": ["Missile de croisière", "Cruise Missile"],
"entity.skyforce.meteor": ["Fragment de lune", "Moon Fragment"],
"entity.skyforce.mirv_missile": ["Missile intercontinental MIRV", "MIRV ICBM"],
"entity.skyforce.mirv_warhead": ["Ogive MIRV", "MIRV Warhead"],
"entity.skyforce.mothership": ["Vaisseau-mère alien", "Alien Mothership"],
"entity.skyforce.plasma_ball": ["Boule de plasma", "Plasma Ball"],
"item.skyforce.black_hole_remote": ["Trou noir", "Black Hole"],
"item.skyforce.black_hole_remote.description": ["Clic droit sur un bloc (jusqu'à 256 blocs) : un trou noir s'ouvre au-dessus de la cible, entouré d'un disque de matière brillant qui tourne. Pendant plusieurs secondes, il aspire les créatures et les blocs arrachés et grossit, puis il s'effondre : flash d'implosion et onde de choc. Maj + molette ou Maj + clic droit : puissance 1 à 5 (taille de l'explosion). Recharge 60 s par défaut, 8 utilisations. Avec la cinématique activée (Mods > SkyForce Warfare > Config), tu le vois s'ouvrir, tout aspirer puis s'effondrer. Ne reste pas à côté : il t'aspirerait aussi !", "Right click a block (up to 256 blocks away): a black hole opens above the target, wrapped in a bright spinning disk of matter. For several seconds it pulls in creatures and loose blocks and grows, then it collapses: an implosion flash and a shockwave. Sneak + scroll or sneak + right click: power 1 to 5 (size of the blast). 60 s recharge by default, 8 uses. With the cinematic on (Mods > SkyForce Warfare > Config), you watch it open, swallow everything and collapse. Don't stay close: it would pull you in too!"],
"item.skyforce.cruise_missile_remote": ["Missile de croisière piloté", "Piloted Cruise Missile"],
"item.skyforce.cruise_missile_remote.description": ["Clic droit : un gros missile de croisière part de toi (booster, puis vol de croisière) et ta caméra passe dans son nez. Z/S : piquer/cabrer · Q/D : tourner · Espace : accélérer · F : faire exploser · Maj : abandonner. Longue portée. Avant le tir, Maj + molette ou Maj + clic droit : puissance 1 à 5 (taille de l'ogive). Recharge 60 s par défaut, 8 utilisations.", "Right click: a big cruise missile takes off from you (booster, then cruise flight) and your camera moves into its nose. W/S: dive/climb · A/D: turn · Space: boost · F: detonate · Shift: abort. Long range. Before launch, sneak + scroll or sneak + right click: power 1 to 5 (size of the warhead). 60 s recharge by default, 8 uses."],
"item.skyforce.jupiter_cannon_remote": ["Canon de Jupiter", "Jupiter Cannon"],
"item.skyforce.jupiter_cannon_remote.description": ["Clic droit sur un bloc (jusqu'à 256 blocs) : une station posée sur l'anneau de Jupiter se charge et tire une boule de plasma géante. Une énorme sphère bleu-blanc traverse le ciel en diagonale avec une longue traînée, puis explose et creuse un cratère. Maj + molette ou Maj + clic droit : puissance 1 à 5 (taille de l'explosion). Recharge 60 s par défaut, 8 utilisations. Avec la cinématique activée (Mods > SkyForce Warfare > Config), tu vois la station se charger, le tir quitter Jupiter et traverser l'espace jusqu'à la planète bleue, puis l'impact. Ne reste pas près de la cible !", "Right click a block (up to 256 blocks away): a station on Jupiter's ring charges up and fires a giant plasma ball. A huge blue-white sphere crosses the sky at an angle with a long trail, then explodes and digs a crater. Sneak + scroll or sneak + right click: power 1 to 5 (size of the blast). 60 s recharge by default, 8 uses. With the cinematic on (Mods > SkyForce Warfare > Config), you watch the station charge, the shot leave Jupiter and cross space to the blue planet, then the impact. Don't stand near the target!"],
"item.skyforce.meteor_remote": ["Frappe planétaire", "Planetary Strike"],
"item.skyforce.meteor_remote.description": ["Clic droit sur un bloc (jusqu'à 256 blocs) : un énorme fragment de lune sort de son orbite et entre lentement dans l'atmosphère, entouré de feu et de fumée. À l'impact : un cratère gigantesque, une onde de choc au sol, des blocs projetés et un nuage de poussière. Maj + molette ou Maj + clic droit : puissance 1 à 5 (taille de l'explosion). Recharge 60 s par défaut, 8 utilisations. Avec la cinématique activée (Mods > SkyForce Warfare > Config), tu vois le fragment depuis l'espace, son entrée dans l'atmosphère, puis l'impact de loin. Éloigne-toi de la cible !", "Right click a block (up to 256 blocks away): a huge moon fragment leaves its orbit and slowly enters the atmosphere, wrapped in fire and smoke. On impact: a gigantic crater, a shockwave along the ground, flying blocks and a dust cloud. Sneak + scroll or sneak + right click: power 1 to 5 (size of the blast). 60 s recharge by default, 8 uses. With the cinematic on (Mods > SkyForce Warfare > Config), you watch the fragment from space, its entry into the atmosphere, then the impact from afar. Get away from the target!"],
"item.skyforce.mirv_remote": ["Missile à têtes multiples", "MIRV Missile"],
"item.skyforce.mirv_remote.description": ["Clic droit sur un bloc (jusqu'à 256 blocs) : un missile intercontinental décolle à la verticale près de toi dans une colonne de fumée et quitte le ciel. Il revient au-dessus de la cible et se sépare en ogives (4 + 2 par niveau de puissance : 6 à 14) qui pleuvent en anneau : une chaîne d'explosions. Maj + molette ou Maj + clic droit : puissance 1 à 5 (taille de l'explosion). Recharge 60 s par défaut, 8 utilisations. Avec la cinématique activée (Mods > SkyForce Warfare > Config), tu vois le lancement, le bus à haute altitude qui lâche les ogives, puis la pluie de feu vue du sol. Ne reste pas dans l'anneau !", "Right click a block (up to 256 blocks away): an ICBM lifts off vertically near you in a column of smoke and leaves the sky. It comes back above the target and splits into warheads (4 + 2 per power level: 6 to 14) that rain down in a ring: a chain of explosions. Sneak + scroll or sneak + right click: power 1 to 5 (size of the blast). 60 s recharge by default, 8 uses. With the cinematic on (Mods > SkyForce Warfare > Config), you watch the launch, the high-altitude bus releasing the warheads, then the rain of fire seen from the ground. Don't stay inside the ring!"],
"item.skyforce.mothership_remote": ["Vaisseau-mère alien", "Alien Mothership"],
"item.skyforce.mothership_remote.description": ["Clic droit sur un bloc (jusqu'à 256 blocs) : un portail noir bordé de violet et de vert s'ouvre haut dans le ciel, et un vaisseau-mère alien gigantesque en sort. Il plane au-dessus de la cible, ouvre son cœur lumineux, se charge, puis tire un énorme rayon vert : explosion géante. Ensuite, il remonte dans le portail, qui se referme. Maj + molette ou Maj + clic droit : puissance 1 à 5 (taille de l'explosion). Recharge 60 s par défaut, 8 utilisations. Avec la cinématique activée (Mods > SkyForce Warfare > Config), tu vois le vaisseau sortir du portail, se charger et tirer. Fuis la zone sous le vaisseau !", "Right click a block (up to 256 blocks away): a black portal rimmed with purple and green opens high in the sky, and a gigantic alien mothership comes out. It hovers above the target, opens its glowing core, charges up, then fires a massive green beam: a giant explosion. Then it rises back into the portal, which closes. Sneak + scroll or sneak + right click: power 1 to 5 (size of the blast). 60 s recharge by default, 8 uses. With the cinematic on (Mods > SkyForce Warfare > Config), you watch the ship come out of the portal, charge and fire. Get out from under the ship!"],
"message.skyforce.space.cooldown": ["Recharge en cours : %s s", "Recharging: %s s"],
"message.skyforce.space.danger": ["DANGER : tu es dans la zone d'explosion !", "DANGER: you are in the blast zone!"],
"message.skyforce.space.launched": ["%s : cible verrouillée", "%s: target locked"],
"message.skyforce.space.no_target": ["Aucune cible à portée (%s blocs)", "No target in range (%s blocks)"],
"message.skyforce.space.power": ["%s : puissance %s %s/5 (rayon %s blocs)", "%s power: %s %s/5 (radius %s blocks)"],
"message.skyforce.space.unavailable": ["Pas encore disponible", "Not available yet"],
"skyforce.config.cinematic_orbital.tooltip": ["Quand tu lances une frappe orbitale : un cœur d'énergie naît sur l'anneau de Jupiter, en fait le tour de plus en plus vite avec des traînées de lumière, quitte l'anneau et file vers la petite planète bleue, puis l'énorme explosion vue du sol.", "When you fire an orbital strike: an energy core forms on Jupiter's ring, races around it faster and faster with light trails, leaves the ring and shoots off toward the small blue planet, then the huge explosion seen from the ground."],
"skyforce.hud.bank": ["INCL %s°", "BANK %s°"],
"skyforce.hud.inverted": ["DOS", "INVERTED"],
"skyforce.hud.pitch": ["TANG %s°", "PITCH %s°"],
"subtitles.skyforce.black_hole_collapse": ["Le trou noir s'effondre", "Black hole collapses"],
"subtitles.skyforce.black_hole_open": ["Un trou noir s'ouvre", "Black hole opens"],
"subtitles.skyforce.cruise_boost": ["Le booster du missile s'allume", "Missile booster ignites"],
"subtitles.skyforce.jupiter_cannon_fire": ["Le canon de Jupiter tire", "Jupiter cannon fires"],
"subtitles.skyforce.meteor_entry": ["Un météore entre dans l'atmosphère", "Meteor enters the atmosphere"],
"subtitles.skyforce.meteor_impact": ["Impact de météore", "Meteor impact"],
"subtitles.skyforce.mirv_launch": ["Un missile intercontinental décolle", "ICBM lifts off"],
"subtitles.skyforce.mirv_split": ["Les ogives se séparent", "Warheads separate"],
"subtitles.skyforce.mothership_beam": ["Le vaisseau-mère tire son rayon", "Mothership beam fires"],
"subtitles.skyforce.mothership_hum": ["Le vaisseau-mère vrombit", "Mothership hums"],
"subtitles.skyforce.plasma_impact": ["Impact de plasma", "Plasma impact"],
"subtitles.skyforce.portal_open": ["Un portail s'ouvre dans le ciel", "Portal opens in the sky"],
"tooltip.skyforce.black_hole_remote.desc": ["Ouvre un trou noir au-dessus de la cible : il aspire tout, puis s'effondre", "Opens a black hole above the target: it pulls everything in, then collapses"],
"tooltip.skyforce.cruise_missile_remote.desc": ["Lance un gros missile de croisière que tu pilotes depuis sa caméra de nez", "Launches a big cruise missile you pilot from its nose camera"],
"tooltip.skyforce.cruise_missile_remote.keys": ["En vol : Z/S : piquer/cabrer · Q/D : tourner · Espace : accélérer · F : exploser · Maj : abandonner", "In flight: W/S: dive/climb · A/D: turn · Space: boost · F: detonate · Shift: abort"],
"tooltip.skyforce.jupiter_cannon_remote.desc": ["Une station sur l'anneau de Jupiter charge et tire une boule de plasma géante sur la cible", "A station on Jupiter's ring charges and fires a giant plasma ball at the target"],
"tooltip.skyforce.meteor_remote.desc": ["Fait sortir un énorme fragment de lune de son orbite et le jette sur la cible", "Pushes a huge moon fragment out of orbit onto the target"],
"tooltip.skyforce.mirv_remote.desc": ["Un missile intercontinental revient au-dessus de la cible et se sépare en un anneau d'ogives", "An ICBM re-enters above the target and splits into a ring of warheads"],
"tooltip.skyforce.mothership_remote.desc": ["Appelle un vaisseau-mère alien par un portail : il tire un rayon vert géant sur la cible", "Calls an alien mothership through a portal: it fires a giant green beam on the target"],
"tooltip.skyforce.space_remote.power": ["Puissance : %s/5 (rayon %s blocs)", "Power: %s/5 (radius %s blocks)"],
"tooltip.skyforce.space_remote.power_keys": ["Maj + molette ou Maj + clic droit : changer la puissance", "Sneak + mouse wheel or sneak + right click: change the power"],
"tooltip.skyforce.space_remote.recharge": ["Recharge : %s s", "Recharge: %s s"],
"tooltip.skyforce.space_remote.use": ["Clic droit sur un bloc (jusqu'à %s blocs)", "Right click on a block (up to %s blocks)"],
"tooltip.skyforce.space_remote.use_free": ["Clic droit : lancer (portée %s blocs)", "Right click: launch (range %s blocks)"],
"tooltip.skyforce.space_remote.warning": ["Reste à plus de %s blocs de la cible !", "Stay more than %s blocks away from the target!"]
}
```

### (5) Integration requests
1. **Missiles module (`guided/CruiseMissileRemoteItem`):**
   - Show `tooltip.skyforce.cruise_missile_remote.keys` under `super.appendHoverText`. The key exists but no code uses it yet, and today the cruise tooltip has no piloting keys.
   - Confirm what Shift does. The docs say "abandonner (ta caméra revient sur toi)" and that the player's body stays in place.
   - If F should also accept right click, like the TV missile, tell me and I will update the docs.
   - For the cruise HUD, reuse the `hud.skyforce.tv.*` keys or send me new ones.
   - `message.skyforce.space.unavailable` can stay after the real `launch` replaces the placeholder. It is harmless.
2. **Every V5 module:** every new `translatableWithFallback` key must be merged into both lang files. This includes cinematic captions, which I suggest naming `hud.skyforce.cinema.<weapon>.*`, plus HUD lines and warnings. After the merge, run `gen_v5.py`: it lists each "key used but missing".
3. **Architect (`config/SkyConfig`):** optionally add `.translation("config.skyforce.explosion_scale")` to `EXPLOSION_SCALE`, so config GUI mods show the label. The keys are already in the lang files.
4. **Numbers in the texts and docs:** check these against what the modules build. They come from the stubs and the contract:
   - radius at power 5: cruise 8, MIRV 16, black hole 14, cannon 20, mothership 26, meteor 30;
   - power 1 is 5 times smaller, 3 blocks minimum;
   - range 256 blocks, recharge 60 s (1200 ticks), 8 uses;
   - danger margin 6 blocks, radius cap 160, far visibility about 512 blocks;
   - MIRV: 4 + 2 × power warheads.

   If a module changes `RADIUS_AT_MAX_POWER`, update the CONTROLES §9 table and the V5 note in `gen_md_v5.py`.
5. **Textures role:** the 6 icons `textures/item/<id>.png` are missing in this branch. The remotes show the missing texture until that branch is merged.
6. **Orbital-anim role:** CONTROLES §8 and both `cinematic_orbital.tooltip` keys now describe the new shot list: ring around Jupiter, a core born from sparks, faster and faster laps with light trails, then it leaves for the blue planet, then the ground shot. Tell me if the final shots differ. The existing captions `hud.skyforce.cinema.orbital.{link,charge,fire,impact}` are unchanged.
7. **`.description` versus `.desc`:**
   - `SpaceRemoteItem` shows the short `tooltip.skyforce.<id>.desc` line plus the shared lines.
   - The long `item.skyforce.<id>.description` follows the mod's convention and is not displayed by the code yet.
   - The architect could show it wrapped, as IA's DescriptionItem does with `FlowingText.wrap`.
8. **Balance decisions for you:**
   - The mothership costs 2 stars (orbital core and a beacon), plus 4 shulker shells and 2 end crystals.
   - The meteor costs 3 stars and 2 netherite ingots, which is about the price of a nuke but gives 8 uses.
   - The cruise missile needs no nether star. To make it more expensive, replace the `E` (ender eye) cell with a nether star.
   - The beacon is listed in RECIPES.md as "Balise (le bloc vanilla…)" so it is not confused with the Balise orbitale.

No new registry objects are needed.

### (6) In-game checks
These use FR and default config unless noted. The tooltip and action-bar lines only appear once the textures and modules are merged where needed.
1. **Recipe book:** pick up an iron ingot. Expected: 56 skyforce recipes, 6 of them new. Each grid in table (3) gives ×1.
2. **Creative tab names:** "Canon de Jupiter", "Frappe planétaire", "Trou noir", "Vaisseau-mère alien", "Missile de croisière piloté", "Missile à têtes multiples". They are held like a tool and glow (foil). The icon is the missing texture until the textures branch is merged.
3. **Tooltip of "Trou noir" at the default power 3:**
   - in dark aqua: "Ouvre un trou noir au-dessus de la cible : il aspire tout, puis s'effondre"
   - "Clic droit sur un bloc (jusqu'à 256 blocs)"
   - "Puissance : 3/5 (rayon 8 blocs)"
   - "Maj + molette ou Maj + clic droit : changer la puissance"
   - "Recharge : 60 s"
   - in red: "Reste à plus de 14 blocs de la cible !"

   At power 3 the other remotes show radius 12 (cannon), 18 (meteor), 15 (mothership) and 9 (MIRV). The cruise missile shows "Clic droit : lancer (portée 256 blocs)" and no warning line.
4. **Power:** hold sneak and scroll up. The action bar shows "Trou noir : puissance ■■■■□ 4/5 (rayon 11 blocs)". The wheel stops at 5. Sneak + right click wraps from 5 back to 1.
5. **Messages:**
   - Aim at the sky and right click: "Aucune cible à portée (256 blocs)", or fewer blocks if the simulation distance is shorter.
   - Right click again during the recharge: "Recharge en cours : N s".
   - Fire within the radius + 6 blocks: in red bold, "DANGER : tu es dans la zone d'explosion !".
   - The cruise missile placeholder shows "Pas encore disponible" until the missiles branch is merged.
6. **Subtitles:** turn subtitles on and run `/playsound skyforce:<id> master @s`. Expected: jupiter_cannon_fire "Le canon de Jupiter tire", plasma_impact "Impact de plasma", meteor_entry "Un météore entre dans l'atmosphère", meteor_impact "Impact de météore", black_hole_open "Un trou noir s'ouvre", black_hole_collapse "Le trou noir s'effondre", portal_open "Un portail s'ouvre dans le ciel", mothership_hum "Le vaisseau-mère vrombit", mothership_beam "Le vaisseau-mère tire son rayon", cruise_boost "Le booster du missile s'allume", mirv_launch "Un missile intercontinental décolle", mirv_split "Les ogives se séparent".
7. **Entity names:** run `/summon skyforce:meteor`, then `/kill @e[type=skyforce:meteor]`. The kill message names "Fragment de lune". The other entities are named "Boule de plasma", "Trou noir", "Vaisseau-mère alien", "Missile de croisière", "Missile intercontinental MIRV" and "Ogive MIRV".
8. **Config screen:** Mods > SkyForce Warfare > Config has a 4th toggle, "Cinématiques des armes spatiales", with its tooltip. The orbital toggle tooltip describes the energy core going around Jupiter's ring.
9. **English (en_us), in a jet doing a loop:** the HUD shows "PITCH +N°", "BANK N°" and "INVERTED" (before this fix it showed TANG, INCL and DOS). Repeat checks 2 to 8 in English: no raw key should show.
10. **Docs:** `docs/CONTROLES.md` §9 and §11 and `docs/RECIPES.md` "Armes spatiales (V5)" match these grids and texts.

**Not checked:** how the long `.description` texts wrap on screen, and the runtime behaviour of the modules.
