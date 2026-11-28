## data V4: report

The data work is done and committed as `d00dfe9` on top of the V4 skeleton `3bbec21`.
- `compileJava processResources` passes ("BUILD SUCCESSFUL in 27s").
- The validator script reports "OK, no errors": no recipe collisions, no used key missing, and FR and EN have the same keys and the same `%` counts.
- I edited only files the data module owns and no Java. No lang key was removed.
- The game was not launched.
- The commit message says "67 missing V3 keys". The real number is **62**.

### (1) Branch and worktree
- Branch: `worktree-wf_e056d31f-20b-6`
- Worktree: `C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_e056d31f-20b-6`

### (2) Files
Paths are under `src/main/resources/` unless noted.
- **Lang:** `assets/skyforce/lang/fr_fr.json` and `en_us.json`.
  - Each now has 287 keys: the same set, sorted, UTF-8.
  - 112 keys are new and 6 are reworded.
- **Item models (13 new):** `assets/skyforce/models/item/<id>.json`.
  - The 12 bombs use `item/generated`. `airstrike_remote` uses `item/handheld`, like the other remotes.
  - All 50 items now have a model.
- **Recipes (13 new):** `data/skyforce/recipes/<id>.json`.
  - `data/skyforce/advancements/recipes/skyforce.json` now unlocks all 50 recipes. It still triggers on picking up an iron ingot.
- **Docs (repo root):**
  - `docs/RECIPES.md` is regenerated: (V4) grids, a new "Bombes spéciales" section, the nuke under Super-armes, the airstrike remote under Télécommandes, an updated progression and V4 balance notes.
  - `docs/CONTROLES.md` is rewritten for V4:
    - §3: loops, barrel rolls and the smooth cockpit camera.
    - §7 (new): how to load and drop bombs (X, then N or the scroll wheel, then C), with a table of all 12 bombs.
    - §8: the airstrike remote, plus orbital power in sneak, its far visibility and its cinematic.
    - §9 (new): turning cinematics on and off in Mods > SkyForce Warfare > Config.
    - The N key is in the key table, and the troubleshooting table has new rows.
- **Generator scripts** (kept out of the repo), in `C:\Users\Sayan\AppData\Local\Temp\claude\89d6f6adfb8dfaf7\91ce9c38-0051-4ae7-b2fa-a419cb071c1d\scratchpad\datagen4\`:
  - `gen_v4.py` writes the files and validates them.
  - `gen_md_v4.py` builds RECIPES.md.
  - `fallbacks.py` lists each code key with its English fallback.
  - `v4_keys.json` holds all 118 added or changed keys in UTF-8.

### (3) Design and controls

**Validator checks:**
- Every ingredient exists in vanilla 1.20.1, IA 1.5.0 or SkyItems. The BombType ids are read from `BombType.java`.
- No recipe collides with vanilla, IA or skyforce recipes, including mirrored and shapeless matches. A built-in self-test checks the detector.
- The advancement lists exactly the recipe set, and every item has a model and a name.
- Every vehicle, weapon, remote and bomb has a `.description`.
- Every key the Java code uses exists. This includes the dynamic keys: `hud.skyforce.minimap.mode.<small|large|hidden>`, `skyforce.hud.heli.cardinal.<n..nw>`, `skyforce.hud.gear.*` and the sound subtitles.
- The EN `%s` count matches the English fallback in the code.
- Vehicle texts have no mouse wording. The remotes may say "molette" or "scroll", since they are used on foot.

**Missing keys from V3:** 62 keys used by V3 code had no lang entry, so French players saw the English fallbacks. They are now translated, and each EN text matches its code fallback:
- Frelon HUD: VARIO, CAP, rotor, STATIONNAIRE AUTO, POSÉ, DESCENTE TROP RAPIDE !, and the 8 compass points.
- Minimap texts.
- TV missile HUD.
- Weapon HUD key hints and the big lock text.
- Tank `.keys` hints.
- Strike countdown.
- Messages and tooltips of the missile and strike remotes.
- `skyforce.hud.afterburner_short`.

**Recipes:** every special bomb is built around a standard bomb (B = skyforce:bomb, which costs 1 TNT and 1.5 iron) and gives 1, except the smoke bomb.

| Item | Pattern | Ingredients | Count | Tier |
|---|---|---|---|---|
| smoke_bomb | CWC / ·B· | coal ×2, campfire | 2 | early |
| shrapnel_bomb | NFN / NBN / NFN | iron_nugget ×6, flint ×2 | 1 | early |
| cryo_bomb | ·P· / SBS / ·P· | packed_ice ×2, snow_block ×2 | 1 | mid |
| seismic_bomb | ·P· / OBO / ·P· | piston ×2, obsidian ×2 | 1 | mid |
| bunker_buster | ·D· / IBI / ·T· | diamond, iron_block ×2, tnt | 1 | mid |
| emp_bomb | ·R· / CBC / ·R· | redstone_block ×2, copper_block ×2 | 1 | mid |
| tesla_bomb | L·L / CBC / CRC | lightning_rod ×2, copper_block ×4, redstone_block | 1 | mid |
| titan_bomb | TIT / TBT / TIT | tnt ×6, iron_block ×2 | 1 | mid |
| napalm_bomb | ·F· / SBS / ·M· | fire_charge, slime_ball ×2, magma_cream | 1 | Nether |
| thermobaric_bomb | ·F· / PBP / ·G· | fire_charge, blaze_powder ×2, ghast_tear | 1 | Nether |
| singularity_bomb | EXE / OBO / EOE | ender_eye ×4, end_crystal, crying_obsidian ×3 | 1 | late |
| nuke_bomb | NTN / KCK / IBI | nether_star ×2, tnt, netherite_ingot ×2, orbital_core, iron_block ×2 | 1 | end game: 3 nether stars in total |
| airstrike_remote | ·L· / DRD / IJI | lightning_rod, diamond ×2, radar_unit, iron_ingot ×2, jet_engine | 1 | Nether |

**Text sources:** every number in the bomb, remote and docs texts comes from V4-CONTRACT:
- nuke radius 40 by default; napalm about 12 blocks for 10 s; thermobaric 1 s; bunker buster 8 to 12 blocks; Titan radius about 16; EMP 10 s; singularity 5 s; Tesla 5 s; smoke 20 s;
- airstrike up to about 300 blocks, plane at about 60 blocks altitude, 12 uses (the item's durability), Corbeau for big bombs and Faucon otherwise;
- orbital power 1 to 5, visible up to about 512 blocks.

**Tooltip changes:**
- Each bomb tooltip ends with: "Largage : Pylône à bombes (N pour la choisir, C pour larguer) ou Télécommande de frappe aérienne."
- The 4 jet tooltips and the bomb_rack tooltip now mention "N : type de bombe".

**Config screen keys I picked:**
- `skyforce.config.title`
- `skyforce.config.section.cinematics`
- `skyforce.config.section.effects`
- `skyforce.config.cinematic_orbital` and `.tooltip`
- `skyforce.config.cinematic_airstrike` and `.tooltip`
- `skyforce.config.screen_shake` and `.tooltip`
- `skyforce.config.reset`
- `skyforce.config.client_only`
- `skyforce.cinema.skip` (for the "Maj pour passer" text)

The three option keys match `SkyClientConfig` cinematicOrbital, cinematicAirstrike and screenShake. For On/Off, use vanilla `options.on` and `options.off`.

### (4) New and changed lang keys `{key: [fr, en]}`
The committed lang files are the reference, and `datagen4\v4_keys.json` is the UTF-8 copy.

There are 118 keys. Six of them are updates: bomb_rack, faucon, gerfaut, marteau and corbeau `.description`, and `tooltip.skyforce.orbital_remote.status`.

For each bomb, the `.description` below is shown without the shared ending. Append the FR or EN sentence from the `_drop_suffix` entry. That entry is a reading aid only and is not a lang key.
```json
{
"_drop_suffix": [" Largage : Pylône à bombes (N pour la choisir, C pour larguer) ou Télécommande de frappe aérienne.", " Drop it from a bomb rack (N to pick it, C to drop) or call it in with the Airstrike Remote."],
"item.skyforce.nuke_bomb": ["Bombe nucléaire", "Nuclear Bomb"],
"item.skyforce.nuke_bomb.description": ["La bombe la plus destructrice : flash aveuglant, boule de feu et champignon atomique. Elle rase tout dans un énorme rayon (40 blocs par défaut) et laisse une zone radioactive pendant un moment. Largue-la de très haut et file !", "The most destructive bomb: a blinding flash, a fireball and a mushroom cloud. It flattens everything in a huge radius (40 blocks by default) and leaves a radioactive zone for a while. Drop it from very high and get away!"],
"item.skyforce.napalm_bomb": ["Bombe au napalm", "Napalm Bomb"],
"item.skyforce.napalm_bomb.description": ["Répand une nappe de feu d'environ 12 blocs qui brûle pendant 10 s, sous une épaisse fumée noire.", "Spreads a sea of fire about 12 blocks wide that burns for 10 s under thick black smoke."],
"item.skyforce.thermobaric_bomb": ["Bombe thermobarique", "Thermobaric Bomb"],
"item.skyforce.thermobaric_bomb.description": ["Libère un nuage de vapeur, puis 1 s plus tard une énorme explosion de pression qui blesse même derrière les murs fins.", "Releases a vapor cloud, then 1 s later a huge pressure blast that hurts even behind thin walls."],
"item.skyforce.bunker_buster": ["Bombe anti-bunker", "Bunker Buster"],
"item.skyforce.bunker_buster.description": ["Perce 8 à 12 blocs avant d'exploser en profondeur : idéale contre les bunkers et les bases souterraines.", "Punches through 8 to 12 blocks before exploding deep down: ideal against bunkers and underground bases."],
"item.skyforce.titan_bomb": ["Bombe Titan", "Titan Bomb"],
"item.skyforce.titan_bomb.description": ["Bombe géante au souffle très large (environ 16 blocs de rayon) : un cratère peu profond mais immense.", "A giant bomb with a very wide blast (about 16 blocks radius): a shallow but huge crater."],
"item.skyforce.emp_bomb": ["Bombe IEM", "EMP Bomb"],
"item.skyforce.emp_bomb.description": ["Onde électromagnétique bleue : elle coupe les moteurs des véhicules et bloque leurs armes pendant 10 s, et brouille le HUD des ennemis.", "A blue electromagnetic wave: it cuts vehicle engines and jams their weapons for 10 s, and scrambles enemy HUDs."],
"item.skyforce.singularity_bomb": ["Bombe à singularité", "Singularity Bomb"],
"item.skyforce.singularity_bomb.description": ["Ouvre un trou noir qui aspire les créatures et les blocs arrachés pendant 5 s, puis implose.", "Opens a black hole that pulls in creatures and loose blocks for 5 s, then implodes."],
"item.skyforce.cryo_bomb": ["Bombe cryogénique", "Cryo Bomb"],
"item.skyforce.cryo_bomb.description": ["Gèle toute la zone : glace et neige partout, l'eau devient de la glace, et les créatures sont ralenties et couvertes de givre.", "Freezes the whole area: ice and snow everywhere, water turns to ice, and creatures are slowed and frosted over."],
"item.skyforce.tesla_bomb": ["Bombe Tesla", "Tesla Bomb"],
"item.skyforce.tesla_bomb.description": ["Déclenche un orage : des éclairs frappent la zone encore et encore pendant 5 s.", "Unleashes a storm: lightning strikes the area again and again for 5 s."],
"item.skyforce.seismic_bomb": ["Bombe sismique", "Seismic Bomb"],
"item.skyforce.seismic_bomb.description": ["Provoque un séisme : la caméra tremble, le sol se fissure, des blocs s'effondrent et tout ce qui est autour prend des dégâts.", "Triggers an earthquake: the camera shakes, the ground cracks, blocks collapse and everything nearby takes damage."],
"item.skyforce.smoke_bomb": ["Bombe fumigène", "Smoke Bomb"],
"item.skyforce.smoke_bomb.description": ["Crée un grand écran de fumée pendant 20 s : les missiles ne peuvent pas verrouiller ce qui est caché dedans. Aucun dégât.", "Creates a large smoke screen for 20 s: missiles cannot lock onto anything hidden inside. No damage."],
"item.skyforce.shrapnel_bomb": ["Bombe à fragmentation", "Shrapnel Bomb"],
"item.skyforce.shrapnel_bomb.description": ["Projette des éclats dans un grand rayon : gros dégâts aux créatures et aux ennemis, mais aucun bloc cassé.", "Sprays shrapnel over a wide radius: heavy damage to creatures and enemies, but no blocks broken."],
"item.skyforce.airstrike_remote": ["Télécommande de frappe aérienne", "Airstrike Remote"],
"item.skyforce.airstrike_remote.description": ["Clic droit sur un bloc (jusqu'à environ 300 blocs) : un avion arrive de loin, passe au-dessus de la cible, lâche une bombe de ton inventaire (normale ou spéciale) et repart. Maj + clic droit (ou Maj + molette) : bombe suivante. Avec la cinématique activée (Mods > SkyForce Warfare > Config), tu suis l'avion et la bombe jusqu'à l'impact. Ne reste pas dessous !", "Right click a block (up to about 300 blocks away): a plane flies in, passes over the target, drops a bomb from your inventory (standard or special) and leaves. Sneak + right click (or sneak + scroll): next bomb. With the cinematic on (Mods > SkyForce Warfare > Config), you follow the plane and the bomb down to the impact. Don't stand underneath!"],
"entity.skyforce.heavy_bomb": ["Bombe lourde", "Heavy Bomb"],
"entity.skyforce.bomb_effect": ["Effet de bombe", "Bomb Effect"],
"entity.skyforce.strike_plane": ["Avion de frappe aérienne", "Airstrike Plane"],
"key.skyforce.next_bomb": ["Type de bombe suivant", "Next bomb type"],
"skyforce.subtitle.nuke_blast": ["Explosion nucléaire", "Nuclear blast"],
"skyforce.subtitle.napalm_burn": ["Le napalm brûle", "Napalm burns"],
"skyforce.subtitle.thermobaric_blast": ["Souffle thermobarique", "Thermobaric blast"],
"skyforce.subtitle.emp_burst": ["Impulsion électromagnétique", "EMP bursts"],
"skyforce.subtitle.singularity_hum": ["Un trou noir vrombit", "Black hole hums"],
"skyforce.subtitle.cryo_freeze": ["Tout gèle d'un coup", "Area freezes"],
"skyforce.subtitle.quake_rumble": ["La terre tremble", "Ground rumbles"],
"skyforce.subtitle.smoke_hiss": ["Un fumigène siffle", "Smoke hisses"],
"skyforce.subtitle.jet_flyby": ["Un avion passe en rugissant", "Jet roars overhead"],
"skyforce.config.title": ["SkyForce Warfare : paramètres", "SkyForce Warfare: Settings"],
"skyforce.config.section.cinematics": ["Cinématiques", "Cinematics"],
"skyforce.config.section.effects": ["Effets", "Effects"],
"skyforce.config.cinematic_orbital": ["Cinématique de la frappe orbitale", "Orbital strike cinematic"],
"skyforce.config.cinematic_orbital.tooltip": ["Quand tu lances une frappe orbitale : zoom sur Jupiter et le satellite, l'anneau qui se forme et tourne de plus en plus vite, le tir, puis l'énorme explosion vue du sol.", "When you fire an orbital strike: zoom on Jupiter and the satellite, the ring that forms and spins faster and faster, the shot, then the huge explosion seen from the ground."],
"skyforce.config.cinematic_airstrike": ["Cinématique de la frappe aérienne", "Airstrike cinematic"],
"skyforce.config.cinematic_airstrike.tooltip": ["Quand tu appelles une frappe aérienne : l'avion qui arrive, la bombe qui tombe, puis l'impact vu de loin.", "When you call an airstrike: the plane flying in, the bomb falling, then the impact seen from afar."],
"skyforce.config.screen_shake": ["Tremblement de l'écran", "Screen shake"],
"skyforce.config.screen_shake.tooltip": ["Les grosses explosions font trembler la caméra.", "Big explosions shake the camera."],
"skyforce.config.reset": ["Valeurs par défaut", "Reset to defaults"],
"skyforce.config.client_only": ["Ces réglages ne concernent que ton jeu, pas le serveur.", "These settings only affect your game, not the server."],
"skyforce.cinema.skip": ["Maj : passer la scène", "Shift: skip"],
"item.skyforce.bomb_rack.description": ["Pylône à monter sous l'avion. C : larguer une bombe (choisis le pylône avec X). N : type de bombe suivant (normale, nucléaire, napalm…). Munitions : bombes normales et spéciales.", "Pylon for under the aircraft. C: drop a bomb (pick the rack with X). N: next bomb type (standard, nuclear, napalm...). Ammo: standard and special bombs."],
"item.skyforce.faucon.description / gerfaut / marteau / corbeau": ["V3 text + « · N : type de bombe » after « X : changer d'arme »", "V3 text + \" · N: bomb type\" after \"X: switch weapon\""],
"tooltip.skyforce.orbital_remote.status": ["Maj + molette ou Maj + clic droit : régler la puissance (1 à 5)", "Sneak + scroll or sneak + right-click: set the power (1 to 5)"],
"hud.skyforce.rhino.keys": ["%s : canon  |  %s : mitrailleuse", "%s: cannon  |  %s: machine gun"],
"hud.skyforce.hydre.keys": ["%s : canons  |  %s : missile sol-air  |  %s : cible suivante", "%s: autocannons  |  %s: SAM missile  |  %s: next target"],
"hud.skyforce.taureau.keys": ["%s : tirer  |  %s maintenu : zoom", "%s: fire  |  hold %s: zoom"],
"hud.skyforce.distance": ["%s m", "%s m"],
"skyforce.hud.afterburner_short": ["PC", "AB"],
"skyforce.hud.heli.vertical_speed": ["VARIO %s m/s", "V/S %s m/s"],
"skyforce.hud.heli.heading": ["CAP %s° %s", "HDG %s° %s"],
"skyforce.hud.heli.rotor": ["ROTOR %s %%", "ROTOR %s %%"],
"skyforce.hud.heli.rotor_out": ["PANNE MOTEUR", "ENGINE OUT"],
"skyforce.hud.heli.spooling": ["LANCEMENT DU ROTOR…", "ROTOR SPOOLING UP..."],
"skyforce.hud.heli.takeoff_hint": ["%s : DÉCOLLER", "%s: TAKE OFF"],
"skyforce.hud.heli.landed": ["POSÉ", "LANDED"],
"skyforce.hud.heli.hover": ["STATIONNAIRE AUTO", "AUTO HOVER"],
"skyforce.hud.heli.sink_rate": ["DESCENTE TROP RAPIDE !", "SINK RATE!"],
"skyforce.hud.heli.cardinal.{n,ne,e,se,s,sw,w,nw}": ["N, NE, E, SE, S, SO, O, NO", "N, NE, E, SE, S, SW, W, NW"],
"hud.skyforce.minimap.mode": ["Mini-carte : %s", "Minimap: %s"],
"hud.skyforce.minimap.mode.{small,large,hidden}": ["petite, grande, cachée", "small, large, hidden"],
"hud.skyforce.minimap.north": ["N", "N"],
"hud.skyforce.minimap.heading": ["CAP %s°", "HDG %s°"],
"hud.skyforce.minimap.altitude": ["ALT. %s m", "ALT %s m"],
"hud.skyforce.lock.big": ["VERROUILLÉ", "LOCK"],
"hud.skyforce.lock.cycle_hint": ["%s : cible suivante (%s)", "%s: next target (%s)"],
"hud.skyforce.keys.fire": ["%s : tir", "%s fire"],
"hud.skyforce.keys.secondary": ["%s : secondaire", "%s secondary"],
"hud.skyforce.keys.switch": ["%s : changer", "%s switch"],
"hud.skyforce.strike.countdown": ["MISSILES DANS %s s", "MISSILES IN %s s"],
"hud.skyforce.strike.inbound": ["MISSILES EN APPROCHE", "MISSILES INBOUND"],
"hud.skyforce.tv.title": ["MISSILE GUIDÉ", "GUIDED MISSILE"],
"hud.skyforce.tv.time": ["TEMPS %s s", "TIME %s s"],
"hud.skyforce.tv.distance": ["DIST. %s m", "DIST %s m"],
"hud.skyforce.tv.altitude": ["ALT. %s m", "ALT %s m"],
"hud.skyforce.tv.speed": ["VIT. %s m/s", "SPD %s m/s"],
"hud.skyforce.tv.signal": ["SIGNAL %s %%", "SIGNAL %s%%"],
"hud.skyforce.tv.boost": ["BOOST", "BOOST"],
"hud.skyforce.tv.arming": ["ARMEMENT…", "ARMING"],
"hud.skyforce.tv.keys": ["%s/%s : piquer/cabrer · %s/%s : tourner · %s : accélérer · %s ou clic droit : exploser · %s : quitter", "%s/%s pitch · %s/%s yaw · %s boost · %s or right click: detonate · %s: leave"],
"hud.skyforce.tv.fuel": ["PLUS DE CARBURANT", "OUT OF FUEL"],
"hud.skyforce.tv.impact": ["IMPACT", "IMPACT"],
"hud.skyforce.tv.signal_lost": ["SIGNAL PERDU", "SIGNAL LOST"],
"hud.skyforce.tv.released": ["CAMÉRA COUPÉE : le missile continue", "CAMERA OFF: the missile flies on"],
"message.skyforce.missile_remote.dismount": ["Descends du véhicule pour piloter un missile", "Get out of the vehicle to fly a missile"],
"message.skyforce.missile_remote.ground": ["Pose les pieds au sol pour piloter un missile", "Stand on the ground to fly a missile"],
"message.skyforce.missile_remote.no_ammo": ["Aucun missile dans ton inventaire", "No missile in your inventory"],
"message.skyforce.strike_remote.lost": ["Frappe annulée : cible hors de portée", "Strike cancelled: target out of range"],
"message.skyforce.strike_remote.cooldown": ["Télécommande en recharge : %s s", "Strike remote recharging: %s s"],
"message.skyforce.strike_remote.no_target": ["Aucune cible à portée (%s blocs)", "No target in range (%s blocks)"],
"message.skyforce.strike_remote.danger": ["DANGER : tu es dans la zone de frappe !", "DANGER: you are in the strike zone!"],
"message.skyforce.strike_remote.marked": ["Cible marquée : missiles dans %s s", "Target marked: missiles in %s s"],
"tooltip.skyforce.missile_remote.use": ["Clic droit : lance un missile et pilote-le depuis sa caméra (1 missile)", "Right click: launch a missile and fly it from its camera (1 missile)"],
"tooltip.skyforce.missile_remote.keys": ["Z/S : piquer/cabrer · Q/D : tourner · Espace : accélérer · F ou clic droit : exploser · Maj : lâcher", "W/S: dive/climb · A/D: turn · Space: boost · F or right click: detonate · Shift: let go"],
"tooltip.skyforce.strike_remote.use": ["Clic droit sur un bloc (jusqu'à %s blocs) : %s missiles tombent dessus après %s s", "Right click on a block (up to %s blocks): %s missiles fall on it after %s s"],
"tooltip.skyforce.strike_remote.cooldown": ["Recharge : %s s", "Recharge: %s s"]
}
```

### (5) Integration requests
1. **Bomb and remote tooltips:** `BombItem` and `AirstrikeRemoteItem` are still plain `Item` stubs, so their `.description` keys only show if the bombs and strike modules add `appendHoverText`. Use `FlowingText.wrap(Component.translatable(getDescriptionId() + ".description").withStyle(GRAY), 180)`, as in IA's DescriptionItem. If the strike module writes its own `tooltip.skyforce.airstrike_remote.*` lines instead, use those and keep or drop my `.description`.
2. **Config screen:** the cinema module should use my `skyforce.config.*` keys, listed in (3), and `skyforce.cinema.skip`. If it picked other names, rename one side.
3. **Orbital tooltip:** I reworded `tooltip.skyforce.orbital_remote.status` from "Maj + clic droit : état du satellite" to the power control, because the contract makes sneak + right click change the power. If the orbital module keeps sneak + right click for the status, revert this key.
4. **Suggested keys** (not in the lang files, because no code uses them yet). Use them if the modules have no keys of their own:
   - `tooltip.skyforce.orbital_remote.power` ["Puissance : %s/5", "Power: %s/5"]
   - `message.skyforce.orbital.power` ["Puissance de la frappe : %s/5 (rayon %s blocs)", "Strike power: %s/5 (radius %s blocks)"]
   - `hud.skyforce.bomb_type` ["Bombe : %s ×%s", "Bomb: %s ×%s"]
   - `hud.skyforce.keys.next_bomb` ["%s : bombe suivante", "%s: next bomb"]
   - `message.skyforce.airstrike.selected` ["Bombe choisie : %s (×%s)", "Bomb selected: %s (×%s)"]
   - `message.skyforce.airstrike.no_bombs` ["Aucune bombe dans ton inventaire", "No bomb in your inventory"]
   - `message.skyforce.airstrike.inbound` ["Frappe aérienne en route : %s", "Airstrike inbound: %s"]
   - `message.skyforce.airstrike.cooldown` ["Avion en recharge : %s s", "Plane recharging: %s s"]
   - `message.skyforce.airstrike.no_target` ["Aucune cible à portée (%s blocs)", "No target in range (%s blocks)"]

   The keys the bombs, cinema and orbital modules actually add must be merged into both lang files, kept sorted.
5. **Item textures:** `textures/item/<id>.png` is missing for the 12 bombs and `airstrike_remote`. The assets module owns these. Until they arrive, the items show the missing texture.
6. **Numbers in the texts:** check that the texts match what the modules actually built, and fix the texts if not:
   - **Bombs:** nuke 40 by default; napalm about 12 blocks for 10 s; thermobaric 1 s; bunker buster 8 to 12 blocks; Titan about 16; EMP 10 s; singularity 5 s; Tesla 5 s; smoke 20 s.
   - **Airstrike remote:** about 300 blocks, about 60 blocks altitude, 12 uses, Corbeau or Faucon.
   - **Orbital remote:** power 1 to 5, visible up to about 512 blocks.
   - **Bomb rack:** CONTROLES §7 also says the scroll wheel switches bomb type when the bomb rack is selected, as the contract asks.
7. **Unused keys kept**, in case a module reuses them: the old `hud.skyforce.{rhino,hydre,taureau}.controls` (the code now uses `.keys`), `hud.skyforce.switch_hint`, the old `skyforce.hud.*` and `skyforce.orbital.*` keys, and the V3 `missile_remote` and `strike_remote` `.description` keys (those items show `tooltip.*` lines instead).
8. **Balance decisions for you:**
   - **Nuke:** costs 3 nether stars and 2 netherite ingots. To make it cheaper, drop the 2 `N` cells.
   - **Singularity:** uses an end crystal rather than an echo shard, so it does not need an ancient city.
   - **Titan and Tesla:** craftable without going to the Nether.
   - **Smoke bombs:** come 2 per recipe.

   No new registry objects are needed.

### (6) In-game checks
1. **Recipe book:** pick up an iron ingot. Expected: 50 skyforce recipes, 13 of them new.
2. **Crafting:** each new recipe gives ×1, except smoke ×2. Use the grids in the table in (3) or in `docs/RECIPES.md`. The nuke stacks to 1.
3. **Names (FR):** open the creative tab. Expected: "Bombe nucléaire", "Bombe au napalm", "Bombe thermobarique", "Bombe anti-bunker", "Bombe Titan", "Bombe IEM", "Bombe à singularité", "Bombe cryogénique", "Bombe Tesla", "Bombe sismique", "Bombe fumigène", "Bombe à fragmentation", "Télécommande de frappe aérienne".
   - The bombs show as flat icons.
   - The remote is held like a tool.
   - All 13 show the missing texture until the assets module delivers.
4. **Tooltips:** once hover text is added, each bomb shows its effect and the "Largage : …" line. The remote shows the sneak controls.
   - **Jets:** the 4 jet tooltips show "N : type de bombe".
   - **Bomb rack:** mentions N.
   - **Orbital remote:** shows "Maj + molette ou Maj + clic droit : régler la puissance (1 à 5)".
5. **Controls screen:** go to Options > Commandes > SkyForce Warfare. Expected: 9 entries, including "Type de bombe suivant = N".
6. **Subtitles:** turn subtitles on and run `/playsound skyforce:<id> master @s` for each sound.
   - nuke_blast: "Explosion nucléaire"
   - napalm_burn: "Le napalm brûle"
   - thermobaric_blast: "Souffle thermobarique"
   - emp_burst: "Impulsion électromagnétique"
   - singularity_hum: "Un trou noir vrombit"
   - cryo_freeze: "Tout gèle d'un coup"
   - quake_rumble: "La terre tremble"
   - smoke_hiss: "Un fumigène siffle"
   - jet_flyby: "Un avion passe en rugissant"
7. **French HUD texts that were English before:**
   - **Frelon:** "VARIO … m/s", "CAP 090° E", "ROTOR … %", "LANCEMENT DU ROTOR…", "Espace : DÉCOLLER", "POSÉ", "STATIONNAIRE AUTO", "DESCENTE TROP RAPIDE !".
   - **Minimap:** "CAP …°" and "ALT. … m". Pressing M shows "Mini-carte : petite / grande / cachée".
   - **Guided missile:** "MISSILE GUIDÉ", "TEMPS", "DIST.", "VIT.", "SIGNAL … %", "ARMEMENT…", the key line "Z/S : piquer/cabrer · …", and "SIGNAL PERDU" / "IMPACT".
   - **Weapon HUD:** "F : tir · C : secondaire · X : changer", the big "VERROUILLÉ", and "H : cible suivante (N)".
   - **Tanks:** "F : canon  |  C : mitrailleuse" and the like.
   - **Missile strike:** "MISSILES DANS … s".
   - **Remotes:** the messages and tooltips are in French, for example "Cible marquée : missiles dans 3 s".
8. **Entity names:** `/summon skyforce:heavy_bomb` and `skyforce:strike_plane`, then check the name. Expected: "Bombe lourde" and "Avion de frappe aérienne".
9. **Config screen:** once the cinema module wires it, Mods > SkyForce Warfare > Config shows "Cinématique de la frappe orbitale", "Cinématique de la frappe aérienne" and "Tremblement de l'écran", each with its tooltip.
10. **English:** switch to en_us and repeat checks 3 to 7. Nothing should show a raw key.

**Not checked:** how the long tooltips wrap on screen, and collisions with mods other than vanilla and IA.

