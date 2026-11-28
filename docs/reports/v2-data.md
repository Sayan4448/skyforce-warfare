## SkyForce V2, data module report

The V2 data is done and committed as `1286281` ("data V2: lang fr/en for 16 items + 9 entities, item models, 16 survival recipes, recipe unlock list, RECIPES.md"). `compileJava processResources` passes ("BUILD SUCCESSFUL in 1m 2s"), and all 75 resource JSON files parse. I only touched files the data module owns. No Java or tools files changed, and no V1 lang key was removed or reworded.

### (1) Branch and worktree
- Branch: `worktree-wf_f2747da0-270-5`
- Worktree: `C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_f2747da0-270-5`

### (2) Files
All paths are under `src/main/resources/` unless noted.
- **Lang:** `assets/skyforce/lang/fr_fr.json` and `en_us.json` get 34 new keys each. Both files now have 139 keys, the same key set, sorted, UTF-8.
- **Item models (new):** `assets/skyforce/models/item/<id>.json` for the 16 V2 items: gerfaut, marteau, corbeau, hydre, taureau, rocket_pod, heavy_gun, cluster_bomb_rack, orbital_beacon_rack, rocket, cluster_bomb, orbital_beacon, artillery_shell, stealth_panel, radar_unit, howitzer_barrel. Each uses `item/generated` with `layer0` = `skyforce:item/<id>`. All 34 items in SkyItems now have a model.
- **Recipes (new):** 16 shaped recipes in `data/skyforce/recipes/<id>.json`, one per V2 item.
- **Advancement:** `data/skyforce/advancements/recipes/skyforce.json` now unlocks all 34 recipes, still when the player picks up an iron ingot.
- **Docs:** `docs/RECIPES.md` is regenerated from the JSON. It shows every V1 and V2 grid with a French legend taken from the real vanilla and IA French lang files, V2 recipes marked "(V2)", a new progression and balance notes. While regenerating I fixed three wrong V1 legend names: "Boule de feu" is now "Charge de feu", "Poudre de pierre lumineuse" is now "Poudre lumineuse", and "Bâton de blaze" is now "Bâton de Blaze".
- **No tags were needed.**
- **Generator scripts** are kept out of the repo: `C:\Users\Sayan\AppData\Local\Temp\claude\89d6f6adfb8dfaf7\91ce9c38-0051-4ae7-b2fa-a419cb071c1d\scratchpad\datagen\gen_v2.py` and `C:\Users\Sayan\AppData\Local\Temp\claude\89d6f6adfb8dfaf7\91ce9c38-0051-4ae7-b2fa-a419cb071c1d\scratchpad\datagen\gen_md.py`.

### (3) Design and controls

**Checks run by `gen_v2.py`:**
- Every ingredient id exists in vanilla 1.20.1 (item models in `client-extra.jar`), in IA 1.5.0 (item models in `ia.jar`), or in `SkyItems.java`.
- The V2 ids exist in SkyItems and SkyEntities.
- Each pattern's letters match its key.
- No collision with any vanilla, IA or skyforce recipe. The check trims empty rows and columns like `ShapedRecipe`, tests the mirrored pattern too, expands vanilla item tags, and tests shapeless recipes with a bipartite match. I confirmed the detector works by injecting a copy of the vanilla dispenser recipe and a mirrored jet_gun; both were flagged.
- Every item and entity has a lang key, every vehicle and weapon has a `.description`, and the `%` counts match between FR and EN.

**Recipes:**

| Item | Pattern | Ingredients | Count |
|---|---|---|---|
| stealth_panel | ·M· / DAD / ·M· | phantom_membrane, black_dye, armor_plate | 2 |
| radar_unit | CCC / RTR / IKI | copper_ingot, redstone, targeting_computer, iron_ingot, compass | 1 |
| howitzer_barrel | ·B· / ·B· / GPG | iron_block, IA industrial_gears, piston | 1 |
| gerfaut | JRJ / HAH / ALA | jet_engine ×2, radar_unit, IA hull ×2, armor_plate ×3, IA improved_landing_gear | 1 |
| marteau | JRJ / AHA / ALA | jet_engine ×2, IA hull_reinforcement, armor_plate ×4, IA hull, IA improved_landing_gear | 1 |
| corbeau | SYS / JHJ / SLS | stealth_panel ×4, IA gyroscope, jet_engine ×2, IA hull, IA improved_landing_gear | 1 |
| hydre | DRD / AEA / TAT | dispenser ×2, radar_unit, armor_plate ×3, IA engine, tank_track ×2 | 1 |
| taureau | ·B· / AEA / TCT | howitzer_barrel, armor_plate ×2, IA engine, tank_track ×2, targeting_computer | 1 |
| rocket_pod | III / DFD / III | iron_ingot, dispenser ×2, fire_charge | 1 |
| heavy_gun | BBB / GRG (2 rows) | iron_block ×3, IA industrial_gears ×2, IA rotary_cannon | 1 |
| cluster_bomb_rack | ·C· / IRI / ·D· | chain, iron_ingot, skyforce bomb_rack, dispenser | 1 |
| orbital_beacon_rack | DTD / ORO / ·E· | diamond ×2, targeting_computer, obsidian ×2, bomb_rack, ender_eye | 1 |
| rocket | ·I· / CTC / FGF | iron_ingot, copper_ingot, tnt, feather, gunpowder | 12 |
| cluster_bomb | ITI / TGT / ITI | iron_ingot ×4, tnt ×4, gunpowder | 2 |
| orbital_beacon | ·E· / ROR / ITI | end_rod, redstone_torch ×2, orbital_core, iron_ingot ×2, targeting_computer | 2 |
| artillery_shell | ·I· / CTC / CTC | iron_ingot, copper_ingot ×4, tnt ×2 | 4 |

**Balance compared with V1:**
- All three V2 jets need 2 jet engines (4 blaze rods), against 1 for the Faucon. Each also needs one special part: radar_unit for the Gerfaut, hull_reinforcement for the Marteau, 4 stealth panels (4 phantom membranes) for the Corbeau.
- Hydre is the Rhino recipe plus a radar and a second dispenser. Taureau has a barrel and a targeting computer, but one armor plate fewer than the Rhino.
- Ammo per TNT: rockets 12 (fired in salvos of 6), tank shells 8, artillery shells 2, missiles 4, bombs 2. Cluster bombs cost twice a normal bomb.
- **Decision for you: orbital beacon output.** I set it to 2 beacons per orbital core. The orbital remote gives 8 strikes per core, so each beacon strike costs 4 times more. If you want it even pricier, change `"count": 2` to 1 in `orbital_beacon.json`.

**Controls in the tooltips** (`.description`, wrapped by IA's DescriptionItem):
- French uses ZQSD and "Molette (ou W)"; English uses WASD and "Scroll (or Z)". This matches the current faucon text, since GLFW_KEY_Z shows as W on AZERTY.
- **Jets:** Space/Shift = throttle, left click = cannon, right click = secondary, scroll = switch weapon, G = flares, V = mouse/keyboard mode. Only the Gerfaut lists Ctrl = afterburner. The Marteau's left click is the heavy rotary cannon. The Corbeau has no left click.
- **Hydre:** left click = twin autocannons, right click = auto-locking surface-to-air missiles.
- **Taureau:** left click = artillery shell (5 s reload), hold right click = zoom. The tooltip says the HUD shows the estimated range.
- **Weapons:** rocket_pod, cluster_bomb_rack and orbital_beacon_rack fire with right click when selected with the scroll wheel. heavy_gun fires with left click, gunpowder ammo, 1 = 30 rounds. The beacon rack tooltip says 30 s reload.
- Ammo and parts are plain `Item`s, so they have no description.

### (4) New lang keys `{key: [fr, en]}`
```json
{
"entity.skyforce.artillery_shell": ["Obus d'artillerie", "Artillery Shell"],
"entity.skyforce.bomblet": ["Sous-munition", "Bomblet"],
"entity.skyforce.corbeau": ["Bombardier furtif Corbeau", "Corbeau Stealth Bomber"],
"entity.skyforce.gerfaut": ["Chasseur lourd Gerfaut", "Gerfaut Heavy Fighter"],
"entity.skyforce.hydre": ["Char anti-aérien Hydre", "Hydre Anti-Air Tank"],
"entity.skyforce.marteau": ["Avion d'attaque Marteau", "Marteau Attack Jet"],
"entity.skyforce.orbital_beacon": ["Balise orbitale", "Orbital Beacon"],
"entity.skyforce.rocket": ["Roquette", "Rocket"],
"entity.skyforce.taureau": ["Obusier automoteur Taureau", "Taureau Self-Propelled Howitzer"],
"item.skyforce.artillery_shell": ["Obus d'artillerie", "Artillery Shell"],
"item.skyforce.cluster_bomb": ["Bombe à sous-munitions", "Cluster Bomb"],
"item.skyforce.cluster_bomb_rack": ["Pylône à sous-munitions", "Cluster Bomb Rack"],
"item.skyforce.cluster_bomb_rack.description": ["Bombe qui s'ouvre au-dessus du sol en 10 sous-munitions explosives. Clic droit quand elle est choisie (molette). Munitions : bombes à sous-munitions.", "A bomb that bursts above the ground into 10 explosive bomblets. Right click when selected (scroll). Ammo: cluster bombs."],
"item.skyforce.corbeau": ["Bombardier furtif Corbeau", "Corbeau Stealth Bomber"],
"item.skyforce.corbeau.description": ["Bombardier furtif à aile volante : les missiles ennemis mettent deux fois plus de temps à le verrouiller. Pas de canon ni de postcombustion. Espace/Maj : gaz · Clic droit : bombes, sous-munitions, balise orbitale ou missiles · Molette (ou W) : changer d'arme · G : leurres · V : mode souris/clavier.", "A flying-wing stealth bomber: enemy missiles take twice as long to lock on. No cannon, no afterburner. Space/Shift: throttle · Right click: bombs, cluster bombs, orbital beacon or missiles · Scroll (or Z): switch weapon · G: flares · V: mouse/keyboard mode."],
"item.skyforce.gerfaut": ["Chasseur lourd Gerfaut", "Gerfaut Heavy Fighter"],
"item.skyforce.gerfaut.description": ["Chasseur lourd bimoteur, encore plus rapide que le Faucon et très vif en roulis. Espace/Maj : gaz · Clic gauche : canon · Clic droit : missiles ou bombes · Molette (ou W) : changer d'arme · G : leurres · Ctrl : postcombustion · V : mode souris/clavier.", "A twin-engine heavy fighter, even faster than the Faucon with a snappy roll. Space/Shift: throttle · Left click: cannon · Right click: missiles or bombs · Scroll (or Z): switch weapon · G: flares · Ctrl: afterburner · V: mouse/keyboard mode."],
"item.skyforce.heavy_gun": ["Canon rotatif lourd", "Heavy Rotary Cannon"],
"item.skyforce.heavy_gun.description": ["Énorme canon rotatif à monter dans le nez d'un avion d'attaque. Clic gauche : déluge d'obus explosifs qui ne cassent pas les blocs. Munitions : poudre à canon (1 = 30 obus).", "A huge rotary cannon for an attack jet's nose. Left click: a torrent of explosive rounds that do not break blocks. Ammo: gunpowder (1 = 30 rounds)."],
"item.skyforce.howitzer_barrel": ["Tube d'obusier", "Howitzer Barrel"],
"item.skyforce.hydre": ["Char anti-aérien Hydre", "Hydre Anti-Air Tank"],
"item.skyforce.hydre.description": ["Char anti-aérien avec tourelle à 360° et radar tournant. ZQSD : rouler · Souris : viser, jusqu'à 85° vers le ciel · Clic gauche : canons automatiques jumeaux · Clic droit : missiles sol-air à verrouillage automatique.", "An anti-aircraft tank with a 360° turret and a spinning radar. WASD: drive · Mouse: aim, up to 85° skyward · Left click: twin autocannons · Right click: auto-locking surface-to-air missiles."],
"item.skyforce.marteau": ["Avion d'attaque Marteau", "Marteau Attack Jet"],
"item.skyforce.marteau.description": ["Avion d'attaque au sol ultra-blindé : lent et sans postcombustion, mais il encaisse tout et décolle sur une piste courte. Espace/Maj : gaz · Clic gauche : canon rotatif lourd · Clic droit : roquettes, bombes ou sous-munitions · Molette (ou W) : changer d'arme · G : leurres · V : mode souris/clavier.", "A heavily armored ground-attack jet: slow and without afterburner, but it shrugs off damage and takes off from a short strip. Space/Shift: throttle · Left click: heavy rotary cannon · Right click: rockets, bombs or cluster bombs · Scroll (or Z): switch weapon · G: flares · V: mouse/keyboard mode."],
"item.skyforce.orbital_beacon": ["Balise orbitale", "Orbital Beacon"],
"item.skyforce.orbital_beacon_rack": ["Lanceur de balise orbitale", "Orbital Beacon Rack"],
"item.skyforce.orbital_beacon_rack.description": ["Largue une balise qui appelle une frappe orbitale là où elle touche le sol. Clic droit quand il est choisi (molette). Recharge : 30 s. Munitions : balises orbitales.", "Drops a beacon that calls an orbital strike where it hits the ground. Right click when selected (scroll). Reload: 30 s. Ammo: orbital beacons."],
"item.skyforce.radar_unit": ["Module radar", "Radar Unit"],
"item.skyforce.rocket": ["Roquette", "Rocket"],
"item.skyforce.rocket_pod": ["Lance-roquettes", "Rocket Pod"],
"item.skyforce.rocket_pod.description": ["Tire une salve de 6 roquettes non guidées. Clic droit quand il est choisi (molette), 2 s entre deux salves. Munitions : roquettes (1 par roquette).", "Fires a salvo of 6 unguided rockets. Right click when selected (scroll), 2 s between salvos. Ammo: rockets (1 per rocket)."],
"item.skyforce.stealth_panel": ["Panneau furtif", "Stealth Panel"],
"item.skyforce.taureau": ["Obusier automoteur Taureau", "Taureau Self-Propelled Howitzer"],
"item.skyforce.taureau.description": ["Artillerie automotrice : tirs en cloche jusqu'à environ 200 blocs. ZQSD : rouler · Souris : orienter la tourelle et régler l'élévation · Clic gauche : obus d'artillerie (recharge 5 s) · Clic droit maintenu : vue zoom. Le HUD indique la portée estimée.", "Self-propelled artillery: lobbed shots out to about 200 blocks. WASD: drive · Mouse: aim the turret and set the elevation · Left click: artillery shell (5 s reload) · Hold right click: zoom view. The HUD shows the estimated range."]
}
```

### (5) Integration requests
- **No new registry objects** are needed.
- **Lang merge:** HUD and message keys from the jet, ground and weapon modules (for example new secondary-weapon names, the beacon warning, the Taureau range and reload) are not included. Merge them into both lang files and keep them sorted.
- **Tooltips to update if a module changes the behaviour:**
  - Ground module: the Hydre tooltip does not name the ammo for the autocannons or the SAM missiles. If they use gunpowder and `missile`, add that to `item.skyforce.hydre.description`. The Taureau reload is written as 5 s (100 ticks).
  - Weapon module: the heavy_gun text says gunpowder, 1 = 30, and no block breaking. The rocket pod text says salvos of 6 and 2 s. The beacon rack text says 30 s. These follow contract §3; update them if the code differs.
- **Item icons:** the assets module must deliver `textures/item/<id>.png` for the 16 V2 ids. Until then they show the purple/black missing texture.
- **Line endings:** the files are written with LF. The repo uses `core.autocrlf=true`, so git converts them; this is harmless.

### (6) In-game checks
1. **Recipe book:** pick up an iron ingot. Expected: all 34 skyforce recipes appear, 16 of them new.
2. **Crafting each grid in `docs/RECIPES.md`:** expected outputs are stealth_panel ×2, rocket ×12, cluster_bomb ×2, orbital_beacon ×2, artillery_shell ×4, and ×1 for everything else.
   - heavy_gun is a 2-row recipe and works in any two rows.
   - The upgrade recipes cluster_bomb_rack and orbital_beacon_rack each consume a skyforce Bomb Rack.
3. **Tooltips:** hover the 5 V2 vehicles and the 4 V2 weapons in both FR and EN. Expected: the name plus a gray italic controls line, wrapped. Check that the Corbeau and Marteau long lines wrap cleanly. Ammo and parts show only their name.
4. **Entity names:** use F3 or a spawn egg / `/summon skyforce:gerfaut` and look at the death or kill messages. Expected: localized names for gerfaut, marteau, corbeau, hydre, taureau, rocket, bomblet, orbital_beacon and artillery_shell.
5. **Balance, to judge in play:**
   - Corbeau needs 4 phantom membranes (it takes 2 stealth-panel crafts).
   - All V2 jets need the Nether.
   - Each orbital beacon costs half an orbital core; lower or raise the count as you prefer.
6. **Not checked:** collisions with other installed mods (only vanilla, IA and skyforce were checked), and how the tooltips wrap on screen.

