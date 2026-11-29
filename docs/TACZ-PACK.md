# SkyForce Arsenal — TACZ gun pack

Gun pack for **TACZ (Timeless and Classics Zero) 1.2.0**, Forge 1.20.1. It is separate from the
SkyForce Warfare jar: TACZ loads it on its own.

## Install

1. Make sure `tacz-forge-1.20.1-1.2.0-hotfix.jar` is in the `mods` folder.
2. Copy `dist/skyforce_arsenal_tacz.zip` into `<instance>/minecraft/tacz/`. Do not unzip it.
   (For the V7 Prism instance, the build already copied it there.)
3. Start the game. In multiplayer, the server needs the same zip in its `tacz/` folder.
4. In game, `/reload` or a restart picks up changes after a rebuild.

## Weapons

| Weapon | TACZ type | Ammo | Fire | Notes |
|---|---|---|---|---|
| SF-7 assault rifle | rifle | SF Rifle Round | auto / semi, 30 rounds, 600 rpm | all-round |
| SF-M2 heavy machine gun | mg | SF Heavy Round | auto, 100 rounds, 750 rpm | heavy, pierces 2 |
| SF-S sniper rifle | sniper | SF Marksman Round | bolt action, 5 rounds | built-in cubic scope, 3.5x zoom |
| SF-12 combat shotgun | shotgun | SF Buckshot Shell | auto / semi, 8 shells, 8 pellets | close range |
| SF-RPG rocket launcher | rpg | SF Rocket | single shot | rocket explodes on impact (radius 3.5) |

The SF-RPG rocket damages entities but **does not break blocks** (`destroy_block: false` in
`sfrpg_data.json`). Terrain damage stays reserved for the mod's own gated bombs and missiles.
To allow it, set `"destroy_block": true` in `build_pack.py` and rebuild. TACZ's own server config
can still turn off explosion block damage on top of that.

## Recipes (TACZ Gun Smith Table)

Guns are made at the TACZ **Gun Smith Table**, under the tab of their type (rifle, mg, sniper,
shotgun, rpg). Ammo is made at the same table (or the TACZ ammo workbench), in the existing ammo tabs.

| Result | Materials |
|---|---|
| SF-7 | 32 iron ingots, 6 lapis, 6 logs |
| SF-M2 | 64 iron ingots, 2 iron blocks, 8 redstone |
| SF-S | 40 iron ingots, 2 diamonds, 4 glass |
| SF-12 | 30 iron ingots, 4 logs, 8 copper ingots |
| SF-RPG | 48 iron ingots, 12 redstone, 4 gold ingots |
| 30 SF Rifle Rounds | 2 copper ingots, 2 gunpowder |
| 30 SF Heavy Rounds | 3 copper ingots, 1 iron ingot, 3 gunpowder |
| 10 SF Marksman Rounds | 2 copper ingots, 1 iron ingot, 2 gunpowder |
| 16 SF Buckshot Shells | 1 copper ingot, 2 gunpowder, 2 paper |
| 2 SF Rockets | 3 iron ingots, 10 copper ingots, 8 gunpowder |

## How the pack is built

- `tools/tacz_pack/build_pack.py` generates everything: cubic bedrock models, shaded pixel
  textures, HUD and slot icons (side views drawn from the models), data, displays, recipes and
  the English and French lang files. It ends with a self-check (every JSON parses, every model or
  texture a display references exists, every lang key exists) and zips the pack.
- `tools/tacz_pack/refs.json` holds only bone names and pivots, plus sound ids, taken from TACZ
  default guns. The models use these skeletons, so they can reuse TACZ animations and sounds by
  reference (`tacz:ak47`, `tacz:m249`, `tacz:ai_awp`, `tacz:aa12`, `tacz:rpg7`). No TACZ model,
  texture or sound file is copied.
- `tools/tacz_pack/pack/` is the generated pack source (the zip content).

Rebuild:

```
python tools/tacz_pack/build_pack.py --install "C:\Users\Sayan\AppData\Roaming\PrismLauncher\instances\SkyForce-Warfare-V7\minecraft\tacz"
```

## Known limits

- The animations come from TACZ guns with different shapes, so the hands and moving parts may
  sit a little off during reload or inspect.
- No shell-ejection model, no LOD model, and no attachment slots.
- This is untested in game. Check the TACZ log for pack errors when you first load it.
