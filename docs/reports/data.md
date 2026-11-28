## SkyForce V1, data module report

The data module is done and committed. `compileJava processResources` passes ("BUILD SUCCESSFUL in 21s"). All 39 JSON files I own parse.

**(1) Branch and worktree**
- Branch: `worktree-wf_918910f3-3e5-6`, commit `9a827f5` ("data: lang fr/en, item models, survival recipes, recipe unlock advancement, RECIPES.md").
- Worktree: `C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_918910f3-3e5-6`

**(2) Files created** (all under `src/main/resources/` unless noted)
- `assets/skyforce/lang/fr_fr.json` and `en_us.json`: 75 keys each, same key set, sorted, UTF-8.
- `assets/skyforce/models/item/<id>.json` for all 18 items in SkyItems. Each is `item/generated` with `layer0` = `skyforce:item/<id>`, except `orbital_remote`, which uses `item/handheld`.
- `data/skyforce/recipes/<id>.json`: 18 shaped crafting recipes, one per item.
- `data/skyforce/advancements/recipes/skyforce.json`: unlocks all 18 recipes when the player picks up an iron ingot (same pattern as IA's `misc/aircraftery.json`, no display).
- `docs/RECIPES.md` (repo root): every recipe as a 3×3 grid with a French legend, plus a suggested progression order.
- No tags. Nothing needed them.

**(3) Design**
- **Checks:** a generator script checked every ingredient id against:
  - vanilla 1.20.1 (`client-extra.jar` item models);
  - IA's `Items.java`: hull, engine, sturdy_pipes, industrial_gears, gyroscope and improved_landing_gear are all real ids;
  - the 18 ids parsed from `SkyItems.java`.
- It also checked that no pattern collides with a vanilla shaped recipe or with another skyforce recipe (after trimming empty rows and columns, as the game does).
- **Recipes**, by progression tier:

| Group | Item | Pattern | Ingredients |
|---|---|---|---|
| Parts | `jet_engine` | IBI / PEP / IBI | iron, blaze rod, IA sturdy_pipes, IA engine |
| Parts | `armor_plate` ×2 | ·I· / IBI / ·I· | iron ingot, iron block |
| Parts | `tank_track` | CCC / IGI / CCC | chain, iron, IA industrial_gears |
| Parts | `wheel` ×2 | KKK / KIK / KKK | dried kelp (the "rubber"), iron |
| Parts | `targeting_computer` | PPP / RCR / IYI | glass pane, redstone, comparator, iron, IA gyroscope |
| Parts | `orbital_core` | EDE / DND / EDE | end crystal, diamond block, nether star |
| Vehicles | `mule` | WHW / IEI / W·W | wheel, IA hull, iron, IA engine |
| Vehicles | `rhino` | ·D· / AEA / TAT | dispenser, armor plate ×3, IA engine, tank track ×2 |
| Vehicles | `faucon` | ·Y· / HJH / ALA | IA gyroscope, IA hull ×2, jet engine, armor plate ×2, IA improved_landing_gear |
| Weapons | `jet_gun` | III / DGI | iron, dispenser, IA industrial_gears |
| Weapons | `missile_pod` | I·I / IDI / ITI | iron, dispenser, targeting computer |
| Weapons | `bomb_rack` | ICI / IHI | iron, chain, hopper |
| Weapons | `flare_launcher` | IFI / IDI | iron, fire charge, dispenser |
| Ammo | `missile` ×4 | ·R· / ITI / IGI | redstone, iron, TNT, gunpowder |
| Ammo | `bomb` ×2 | ·I· / ITI / ·T· | iron, TNT |
| Ammo | `tank_shell` ×8 | ·I· / CTC / CGC | iron, copper, TNT, gunpowder |
| Ammo | `flare_cartridge` ×8 | PGP / PDP | paper, glowstone dust, gunpowder |
| Super-weapon | `orbital_remote` | ·L· / ITI / ICI | lightning rod, iron, targeting computer, orbital core |

- **Tooltips:** the `.description` keys tell the player the controls from contract §3, using ZQSD in French and WASD in English. The jet gun tooltip does not name its ammo, because the weapon module has not decided it yet.

**(4) New lang keys** `{key: [fr, en]}`
```json
{
"entity.skyforce.bomb": ["Bombe", "Bomb"],
"entity.skyforce.faucon": ["Chasseur Faucon", "Faucon Fighter Jet"],
"entity.skyforce.flare": ["Leurre", "Flare"],
"entity.skyforce.missile": ["Missile", "Missile"],
"entity.skyforce.mule": ["Jeep Mule", "Mule Jeep"],
"entity.skyforce.orbital_strike": ["Frappe orbitale", "Orbital Strike"],
"entity.skyforce.rhino": ["Char Rhino", "Rhino Tank"],
"entity.skyforce.tank_shell": ["Obus de char", "Tank Shell"],
"item.skyforce.armor_plate": ["Plaque de blindage", "Armor Plate"],
"item.skyforce.bomb": ["Bombe", "Bomb"],
"item.skyforce.bomb_rack": ["Pylône à bombes", "Bomb Rack"],
"item.skyforce.bomb_rack.description": ["Pylône à monter sous l'avion. Clic droit : larguer une bombe. Munitions : bombes.", "Pylon for under the aircraft. Right click: drop a bomb. Ammo: bombs."],
"item.skyforce.faucon": ["Chasseur Faucon", "Faucon Fighter Jet"],
"item.skyforce.faucon.description": ["Chasseur à réaction surpuissant : prends de l'élan sur une longue piste ! Espace/Maj : gaz · Clic gauche : canon · Clic droit : missiles ou bombes · X ou molette : changer d'arme · G : leurres · Ctrl : postcombustion · V : mode souris/clavier.", "A blazing-fast fighter jet: build up speed on a long runway! Space/Shift: throttle · Left click: cannon · Right click: missiles or bombs · X or scroll: switch weapon · G: flares · Ctrl: afterburner · V: mouse/keyboard mode."],
"item.skyforce.flare_cartridge": ["Cartouche de leurres", "Flare Cartridge"],
"item.skyforce.flare_launcher": ["Lance-leurres", "Flare Launcher"],
"item.skyforce.flare_launcher.description": ["Détourne les missiles ennemis. G : lâcher des leurres. Munitions : cartouches de leurres.", "Lures enemy missiles away. G: release flares. Ammo: flare cartridges."],
"item.skyforce.jet_engine": ["Réacteur", "Jet Engine"],
"item.skyforce.jet_gun": ["Canon de chasseur", "Jet Cannon"],
"item.skyforce.jet_gun.description": ["Canon automatique à monter à l'avant d'un avion. Clic gauche : rafale.", "Automatic cannon for an aircraft's nose. Left click: fire a burst."],
"item.skyforce.missile": ["Missile", "Missile"],
"item.skyforce.missile_pod": ["Lance-missiles", "Missile Pod"],
"item.skyforce.missile_pod.description": ["Missiles à tête chercheuse. Garde une cible dans ton viseur pour la verrouiller, puis Clic droit pour tirer. Munitions : missiles.", "Homing missiles. Keep a target in your sights to lock on, then right click to fire. Ammo: missiles."],
"item.skyforce.mule": ["Jeep Mule", "Mule Jeep"],
"item.skyforce.mule.description": ["Jeep tout-terrain nerveuse à deux places, idéale pour filer d'une base à l'autre. ZQSD : conduire · R : descendre.", "A nimble two-seat off-road jeep, perfect for dashing between bases. WASD: drive · R: dismount."],
"item.skyforce.orbital_core": ["Cœur orbital", "Orbital Core"],
"item.skyforce.orbital_remote": ["Télécommande orbitale", "Orbital Remote"],
"item.skyforce.orbital_remote.description": ["Commande un satellite de combat. Clic droit vers une cible : frappe orbitale dévastatrice ! Longue recharge entre deux tirs.", "Controls a combat satellite. Right click at a target: devastating orbital strike! Long cooldown between shots."],
"item.skyforce.rhino": ["Char Rhino", "Rhino Tank"],
"item.skyforce.rhino.description": ["Char d'assaut lourdement blindé. ZQSD : rouler · Souris : orienter la tourelle · Clic gauche : canon (obus de char) · Clic droit : mitrailleuse.", "A heavily armored battle tank. WASD: drive · Mouse: aim the turret · Left click: main cannon (tank shells) · Right click: machine gun."],
"item.skyforce.tank_shell": ["Obus de char", "Tank Shell"],
"item.skyforce.tank_track": ["Chenille", "Tank Track"],
"item.skyforce.targeting_computer": ["Ordinateur de visée", "Targeting Computer"],
"item.skyforce.wheel": ["Roue", "Wheel"],
"itemGroup.skyforce.main": ["SkyForce Warfare", "SkyForce Warfare"],
"key.categories.skyforce": ["SkyForce", "SkyForce"],
"key.skyforce.control_mode": ["Mode de pilotage (souris/clavier)", "Flight mode (mouse/keyboard)"],
"key.skyforce.flares": ["Lâcher des leurres", "Release flares"],
"key.skyforce.next_weapon": ["Arme secondaire suivante", "Next secondary weapon"],
"skyforce.hud.afterburner": ["POSTCOMBUSTION", "AFTERBURNER"],
"skyforce.hud.altitude": ["ALTITUDE : %s", "ALTITUDE: %s"],
"skyforce.hud.flares": ["LEURRES : %s", "FLARES: %s"],
"skyforce.hud.gear_down": ["TRAIN SORTI", "GEAR DOWN"],
"skyforce.hud.gear_up": ["TRAIN RENTRÉ", "GEAR UP"],
"skyforce.hud.lock": ["VERROUILLÉ", "LOCKED"],
"skyforce.hud.locking": ["VERROUILLAGE…", "LOCKING…"],
"skyforce.hud.missile_warning": ["MISSILE EN APPROCHE !", "INCOMING MISSILE!"],
"skyforce.hud.mode": ["MODE : %s", "MODE: %s"],
"skyforce.hud.mode.keyboard": ["CLAVIER", "KEYBOARD"],
"skyforce.hud.mode.mouse": ["SOURIS", "MOUSE"],
"skyforce.hud.no_ammo": ["PLUS DE MUNITIONS", "OUT OF AMMO"],
"skyforce.hud.reload": ["RECHARGEMENT", "RELOADING"],
"skyforce.hud.secondary.bombs": ["BOMBES", "BOMBS"],
"skyforce.hud.secondary.missiles": ["MISSILES", "MISSILES"],
"skyforce.hud.speed": ["VITESSE : %s", "SPEED: %s"],
"skyforce.hud.stall": ["DÉCROCHAGE !", "STALL!"],
"skyforce.hud.throttle": ["GAZ : %s", "THROTTLE: %s"],
"skyforce.orbital.cooldown": ["Satellite en recharge : %s s", "Satellite recharging: %s s"],
"skyforce.orbital.incoming": ["Frappe orbitale en approche !", "Orbital strike incoming!"],
"skyforce.orbital.no_target": ["Aucune cible en vue", "No target in sight"],
"skyforce.subtitle.big_explosion": ["Énorme explosion", "Huge explosion"],
"skyforce.subtitle.bomb_whistle": ["Une bombe siffle", "Bomb whistles"],
"skyforce.subtitle.cannon_burst": ["Rafale de canon", "Cannon bursts"],
"skyforce.subtitle.car_engine": ["Un moteur de jeep ronronne", "Jeep engine purrs"],
"skyforce.subtitle.flare_launch": ["Leurres lancés", "Flares released"],
"skyforce.subtitle.jet_afterburner": ["La postcombustion s'allume", "Afterburner ignites"],
"skyforce.subtitle.jet_engine": ["Un réacteur rugit", "Jet engine roars"],
"skyforce.subtitle.lock_tone": ["Cible verrouillée", "Target locked"],
"skyforce.subtitle.machine_gun": ["Une mitrailleuse crépite", "Machine gun rattles"],
"skyforce.subtitle.missile_launch": ["Missile lancé", "Missile launches"],
"skyforce.subtitle.orbital_beam": ["Le rayon orbital frappe", "Orbital beam strikes"],
"skyforce.subtitle.orbital_charge": ["Le satellite se charge", "Satellite charges"],
"skyforce.subtitle.orbital_dome": ["Dôme d'énergie orbitale", "Orbital energy dome"],
"skyforce.subtitle.tank_cannon": ["Tir de canon de char", "Tank cannon fires"],
"skyforce.subtitle.tank_engine": ["Un moteur de char gronde", "Tank engine rumbles"]
}
```

**(5) Registry and integration requests**
- **No new registry objects** are needed.
- **Lang merge:** other modules should add their keys to both lang files and keep them sorted.
- **HUD format keys:** `skyforce.hud.speed`, `altitude` and `throttle` contain only `%s`. The HUD code must pass the value with its unit already in it (for example "120 km/h").
- **Orbital module:** `item.skyforce.orbital_remote.description` exists, but `OrbitalRemoteItem` extends plain `Item`, so the tooltip only shows if that module calls `appendHoverText` with this key.
- **Ammo items** have no `.description` key because they are plain `Item`s.

**(6) Risks and in-game checks**
1. **Tooltips:** hover each vehicle and weapon item. Expected: the French name plus a gray italic controls line, wrapped by IA's FlowingText. If a weapon module changes a binding (for example the jet gun ends up on IA's right-click `use` key), the tooltip text must be updated.
2. **Recipe book:** pick up an iron ingot. Expected: all 18 skyforce recipes appear, since none have a display or toast. Crafting works without unlocking anyway.
3. **Recipe outputs:** check each grid in `docs/RECIPES.md` gives the right result and count: armor_plate ×2, wheel ×2, missile ×4, bomb ×2, tank_shell ×8, flare_cartridge ×8. The 2-row recipes (jet_gun, bomb_rack, flare_launcher, flare_cartridge) work in any two rows.
4. **Balance, to judge in play:**
   - The orbital core costs a nether star, 4 diamond blocks (36 diamonds) and 4 end crystals. This is deliberately endgame; lower it to 4 diamonds if it feels too grindy.
   - The jet needs the Nether (blaze rods in the jet engine).
   - Flare cartridges need glowstone dust.
5. **Item icons:** these models expect `textures/item/<id>.png` from the assets agent. Any missing PNG shows the purple/black missing texture.
6. **Subtitles:** turn subtitles on and check that each `sounds.json` event shows its French subtitle.

I did not check how the long faucon tooltip wraps in game, or whether a recipe collides with another installed mod. I only checked collisions against vanilla and the other skyforce recipes, not against IA's own recipes, which use different ingredients.