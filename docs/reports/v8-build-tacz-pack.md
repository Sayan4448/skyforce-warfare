The SkyForce Arsenal gun pack for TACZ 1.2.0 is built, installed and committed. The Gradle build passed (`compileJava processResources`). It has not been tested in game.

- Branch: `worktree-wf_f1e76e7f-403-1`
- Worktree: `C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_f1e76e7f-403-1`
- Commit: `00ad84c` "V8 tacz-pack: SkyForce Arsenal TACZ 1.2.0 gun pack (5 cubic guns + ammo, generator, docs)"

What changed:
- **`tools/tacz_pack/build_pack.py`**: one script builds the whole pack. Namespace is `skyforce_arsenal`.
  - 5 guns: SF-7 rifle, SF-M2 heavy machine gun, SF-S sniper (bolt action, hollow cubic scope), SF-12 shotgun (8 pellets), SF-RPG.
  - 5 ammo types; the SF-RPG rocket has its own flying-rocket model.
  - Everything follows the TACZ default pack's format (models, displays, data, recipes, en/fr lang). Shaded pixel textures, the HUD and slot icons, and the pack logo are generated from the models.
  - It ends with a self-check: every JSON parses, every referenced model/texture exists, bone parents are valid, every lang key exists. Then it zips the pack and copies it to the instance.
- **`tools/tacz_pack/refs.json`**: only bone names and pivots plus sound ids taken from TACZ default guns (ak47, m249, ai_awp, aa12, rpg7). The guns reuse those TACZ animations and sounds by reference (`tacz:<gun>`), with `tacz:default_state_machine_v2`. No TACZ model, texture or sound file is copied.
- **`tools/tacz_pack/pack/`**: the generated pack source (77 files).
- **Zip**: `dist/skyforce_arsenal_tacz.zip`, also copied to `C:\Users\Sayan\AppData\Roaming\PrismLauncher\instances\SkyForce-Warfare-V7\minecraft\tacz\`. That folder already existed and holds `tacz_default_gun`, which confirms it is where TACZ looks. `dist/` is gitignored, so the zip is not in the commit.
- **`docs/TACZ-PACK.md`**: install steps, weapon table, Gun Smith Table recipes, rebuild command, limits.

The SF-RPG rocket explodes (radius 3.5) and hurts entities, but I set it so it does not break blocks. Terrain damage stays with the mod's own gated bombs and missiles; switching it on is one value in `build_pack.py`.

No new lang keys in the mod's own lang files. These keys are inside the pack's `en_us.json` and `fr_fr.json`:
```json
{"pack.skyforce_arsenal.name":["Arsenal SkyForce","SkyForce Arsenal"],"skyforce_arsenal.gun.sf7.name":["Fusil d'assaut SF-7","SF-7 Assault Rifle"],"skyforce_arsenal.gun.sfm2.name":["Mitrailleuse lourde SF-M2","SF-M2 Heavy Machine Gun"],"skyforce_arsenal.gun.sfs.name":["Fusil de precision SF-S","SF-S Sniper Rifle"],"skyforce_arsenal.gun.sf12.name":["Fusil a pompe de combat SF-12","SF-12 Combat Shotgun"],"skyforce_arsenal.gun.sfrpg.name":["Lance-roquettes SF-RPG","SF-RPG Rocket Launcher"],"skyforce_arsenal.ammo.sf_rifle_round.name":["Munition de fusil SF","SF Rifle Round"],"skyforce_arsenal.ammo.sf_heavy_round.name":["Munition lourde SF","SF Heavy Round"],"skyforce_arsenal.ammo.sf_marksman_round.name":["Munition de precision SF","SF Marksman Round"],"skyforce_arsenal.ammo.sf_shell.name":["Cartouche de chevrotine SF","SF Buckshot Shell"],"skyforce_arsenal.ammo.sf_rocket.name":["Roquette SF","SF Rocket"]}
```
The pack also has `pack.skyforce_arsenal.desc` and a `skyforce_arsenal.gun.<id>.desc` for each gun.

Risks:
- **Animations**: they come from TACZ guns with different shapes, so hands and moving parts may sit slightly off during reload or inspect. The SF-S bolt handle and the ammo-box magazine do not move.
- **Files I left out**: no LOD models, no shell-ejection models, no attachments. I assumed TACZ treats these as optional; a load error would show in the TACZ log.
- **Recipe tags**: `forge:storage_blocks/iron`, `forge:glass` and `forge:gems/diamond` are standard Forge tags but are not used by the default pack. Paper is given as the plain item `minecraft:paper`.
- **French text**: it is written without accents (for example "Fusil de precision").
