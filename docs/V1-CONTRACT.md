# SkyForce V1 — contrat partagé entre agents

Lire d'abord `docs/ia-api/ADDON-GUIDE.md` (API Immersive Aircraft vérifiée). Détails : `docs/ia-api/*.md`.
Mod `skyforce`, package racine `com.craftostudio.skyforce`, Forge 1.20.1-47.3.0 mappings official, IA 1.5.0 (`fg.deobf`).
Build : PowerShell, `$env:JAVA_HOME="C:\Users\Sayan\.jdks\jdk-17.0.13+11"; .\gradlew.bat compileJava --no-daemon` (Bash/ctx_execute gradle est bloqué par un hook : utiliser l'outil PowerShell).
Ne PAS lancer le jeu (runClient/runServer) : l'intégration et les tests en jeu sont faits après la fusion.

## 1. Règles d'organisation
- Chaque module s'enregistre TOUT SEUL avec ses propres classes `@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, bus = MOD)` (common setup, `value = Dist.CLIENT` pour renderers / touches / overlays) et `bus = FORGE` pour les events de jeu. Personne n'édite `SkyForce.java`.
- Appels aux registres statiques d'IA (`WeaponRegistry`, `WeaponRendererRegistry`, `NetworkHandler.registerMessage`, `VehicleStat.register`, `BBAnimationVariables.register`) : uniquement dans `event.enqueueWork(...)` de `FMLCommonSetupEvent` / `FMLClientSetupEvent`.
- Code client (renderers, Minecraft.getInstance, KeyMapping, sons tickables, overlays) uniquement dans un sous-package `client` + subscribers `Dist.CLIENT`. Les entités ne référencent jamais une classe client.
- Registres partagés (`registry/SkyEntities`, `SkyItems`, `SkySounds`, `SkyTabs`), `SkyForce`, `config/SkyConfig`, `util/SkyExplosions` : possédés par l'intégrateur. Ne pas les modifier. Besoin d'un nouvel objet de registre ? Le signaler dans le rapport final (nom, type, constructeur), ne pas l'ajouter.
- Toute nouvelle clé de langue : la lister dans le rapport final (clé + texte FR + texte EN).
- Messages réseau : `extends immersive_aircraft.cobalt.network.Message`, enregistrés par le module dans son common setup. Côté serveur, valider `player.getRootVehicle() instanceof <notre entité>`.
- Chaque `Weapon.fire()` re-vérifie cooldown + munitions + normalise la direction (le serveur IA fait confiance au client).
- Commentaires de code en anglais. Pas de noms protégés (marques, personnages).

## 2. Objets de registre (déjà déclarés par l'intégrateur)
Entités (`SkyEntities`) :
| id | classe | taille (`sized`) | module |
|---|---|---|---|
| `faucon` | `jet.FauconEntity extends AirplaneEntity` | 3.0 × 1.6 | jet |
| `rhino` | `ground.RhinoEntity extends ground.GroundVehicleEntity` | 3.0 × 1.9 | ground |
| `mule` | `ground.MuleEntity extends ground.GroundVehicleEntity` | 2.2 × 1.6 | ground |
| `tank_shell` | `ground.ShellEntity extends BulletEntity` | 0.25 | ground |
| `missile` | `weapon.MissileEntity extends BulletEntity` | 0.4 | weapon |
| `bomb` | `weapon.BombEntity` (gravité, explose au contact) | 0.5 | weapon |
| `flare` | `weapon.FlareEntity extends ThrowableProjectile` | 0.25 | weapon |
| `orbital_strike` | `orbital.OrbitalStrikeEntity extends Entity` | 1.0 | orbital |

Items (`SkyItems`), tous `stacksTo(1)` sauf munitions/pièces (64) :
- véhicules : `faucon` (AircraftItem), `rhino`, `mule` (VehicleItem, onWater=false)
- armes IA (`WeaponItem`) : `jet_gun` (FRONT), `missile_pod` (FRONT), `bomb_rack` (DROP), `flare_launcher` (DROP)
- munitions : `missile`, `bomb`, `tank_shell`, `flare_cartridge`
- pièces de craft : `jet_engine`, `armor_plate`, `tank_track`, `wheel`, `targeting_computer`, `orbital_core`
- `orbital_remote` (classe `orbital.OrbitalRemoteItem`, durabilité 8)

Sons (`SkySounds`, mêmes noms que `assets/skyforce/sounds.json`) : `jet_engine, jet_afterburner, cannon_burst, machine_gun, bomb_whistle, big_explosion, missile_launch, lock_tone, flare_launch, tank_engine, tank_cannon, car_engine, orbital_charge, orbital_beam, orbital_dome`.

Config (`SkyConfig`, SERVER) : `explosionsBreakBlocks` (bool, true), `bombPower` (5.0), `missilePower` (3.5), `shellPower` (3.0), `orbitalRadius` (22), `orbitalBreakBlocks` (true), `orbitalMaxBlocksPerTick` (4000), `orbitalCooldownTicks` (600).
Explosions : `util.SkyExplosions.explode(Level level, @Nullable Entity source, double x, double y, double z, float power)` (respecte `explosionsBreakBlocks`, ajoute particules + son `big_explosion`).

## 3. Contrôles (faciles)
| Touche | Effet | Module |
|---|---|---|
| Z/S (avant/arrière) | jet : piquer/cabrer en mode clavier ; sol : avancer/reculer | jet / ground |
| Q/D | jet : tourner ; sol : tourner | jet / ground |
| Espace / Shift | jet : gaz + / gaz − (natif IA) | IA |
| Ctrl gauche (sprint) maintenu | jet : postcombustion | jet |
| V | jet : basculer mode souris arcade ↔ clavier classique (HUD l'affiche) | jet |
| Souris | jet en mode souris : l'avion suit le regard ; tank : la tourelle suit le regard | jet / ground |
| Clic gauche | jet : canon (`jet_gun`) ; tank : canon principal | weapon / ground |
| Clic droit | jet : arme secondaire choisie (missiles OU bombes) ; tank : mitrailleuse | weapon / ground |
| Molette (ou X) en vol | changer d'arme secondaire | weapon |
| G | leurres | weapon |
| R | descendre (natif IA) | IA |
Le clic gauche ne doit jamais casser de bloc ni frapper quand on pilote un véhicule skyforce (`InputEvent.InteractionKeyMappingTriggered` → annuler + pas de swing).
Verrouillage missile automatique : cible (mob/joueur/véhicule) dans un cône de 12° devant, ≤ 160 blocs, 20 ticks → verrouillé (son `lock_tone`), cadre HUD.

## 4. Modèles (module assets) — axes et pièces
Axes IA : +Y haut, +Z = nez/avant, +X = gauche du pilote. Unité : bloc (×16 = pixels bbmodel). Origine = position de l'entité (sol, centre).
Fichiers : `assets/skyforce/objects/<id>.bbmodel`, textures `assets/skyforce/textures/entity/<id>.png`. Groupes : `"visibility": true` obligatoire. Les noms ci-dessous sont les clés utilisées par le Java (`ModelPartRenderHandler.add(name, ...)` à toute profondeur ; `renderOptionalObject` => groupe de niveau racine).

### faucon (chasseur, ~7 × 5.5 × 2.3 blocs)
- `body` : fuselage z −3.4..+3.6, bas du fuselage y 0.6, ailes delta x ±2.75 vers z −2.6..+0.6, cockpit.
- `canopy` (verrière, pivot (0, 1.35, 1.0)).
- `gear` (racine) contenant `gear_front` (pivot (0, 0.6, 2.2)), `gear_left` (pivot (+0.9, 0.6, −0.4)), `gear_right` (pivot (−0.9, 0.6, −0.4)) : roues touchent y=0. Rentrées par rotation X de 90°.
- `elevator_left` (pivot (+1.1, 0.95, −3.0)), `elevator_right` (pivot (−1.1, 0.95, −3.0)), `rudder` (pivot (0, 1.6, −3.0)).
- `afterburner` (groupe RACINE, flamme orange/bleue, pivot (0, 1.0, −3.5), longueur 1.5 vers −Z) : rendu seulement en postcombustion, plein éclairage.
- `nozzle_glow` (groupe RACINE, petit disque orange dans la tuyère) : rendu quand moteur > 0.
- Siège pilote (0, 0.75, 1.3). Canon : (−0.45, 0.95, 2.6). Points d'emport missiles : (±1.9, 0.75, −0.6). Bombe : (0, 0.45, −0.2). Tuyère : (0, 1.0, −3.5).

### rhino (char, ~4.6 × 3.0 × 2.5)
- `hull` : caisse z −2.3..+2.3, x ±1.5, chenilles y 0..1.0 de chaque côté (x ±1.05..±1.5).
- `track_0`, `track_1`, `track_2`, `track_3` (groupes RACINE) : 4 images des chenilles (maillons décalés) — le Java en affiche une seule selon la vitesse.
- `turret` (pivot (0, 1.35, −0.2)) contenant `barrel` (pivot (0, 1.75, 0.7), canon de 2.8 vers +Z) et `mg` (mitrailleuse sur le toit, pivot (−0.5, 2.05, −0.5)).
- Siège pilote/tireur (écoutille) : (0.4, 1.55, −0.6). Bouche du canon : (0, 1.75, 3.5) au repos.

### mule (jeep, ~3.6 × 2.0 × 1.6)
- `body` : caisse z −1.8..+1.8, x ±1.0, plancher y 0.45, arceau.
- `steer_fl` (pivot (+0.85, 0.4, 1.15)) contenant `wheel_fl` ; `steer_fr` (pivot (−0.85, 0.4, 1.15)) contenant `wheel_fr` ; `wheel_rl` (pivot (+0.85, 0.4, −1.15)) ; `wheel_rr` (pivot (−0.85, 0.4, −1.15)). Rayon roue 0.4.
- Sièges : conducteur (+0.45, 0.55, 0.0), passager (−0.45, 0.55, 0.0).

### Modèles d'armes (rendus par `SimpleWeaponRenderer` au point d'emport, origine = point d'emport)
`jet_gun` (petit canon tourné vers +Z), `missile_pod` (missile sur rail, 1.8 bloc, sous le point), `bomb_rack` (bombe sur pylône, sous le point), `flare_launcher` (petit boîtier).
### Modèles de projectiles
`missile_projectile`, `bomb_projectile`, `shell_projectile` (nez vers +Z, centrés sur l'origine).
### Modèle orbital (optionnel, le module orbital peut tout dessiner en code)
`orbital_satellite` (petit satellite pour l'icône / effets).

Style : cubique Minecraft, pixels 16 px/bloc, palette par matériau (ombre/base/clair/reflet), lumière haut-gauche. Jet gris camouflage + cocarde originale (pas de drapeau réel) ; tank et jeep kaki/olive avec usure. Icônes d'items 16×16 dans `assets/skyforce/textures/item/<id>.png`.

## 5. Données (module data)
- `data/skyforce/aircraft/<id>.json` : écrit par le module du véhicule (jet → faucon.json, ground → rhino.json + mule.json). Toutes les clés requises (§8 du guide), chaque slot weapon avec FRONT/ROTATING/DROP.
- Recettes `data/skyforce/recipes/*.json`, langues `assets/skyforce/lang/fr_fr.json` + `en_us.json`, modèles d'items `assets/skyforce/models/item/*.json` : module data.

## 6. Propriété des fichiers
| Module | Fichiers |
|---|---|
| intégrateur | `SkyForce.java`, `registry/*`, `config/*`, `util/*`, `build.gradle`, `mods.toml`, `sounds.json`, `sounds/*` |
| jet | `jet/**` (entité, ControlMode, messages, `jet/client/**` : renderer, son en boucle, HUD vol, touches V/postcombustion), `data/skyforce/aircraft/faucon.json` |
| ground | `ground/**` (base sol, Rhino, Mule, ShellEntity, TankCannon, mitrailleuse, `ground/client/**`), `data/skyforce/aircraft/rhino.json`, `mule.json` |
| weapon | `weapon/**` (JetGun, MissileLauncher, BombRack, FlareLauncher, Missile/Bomb/Flare entités, verrouillage, sélection d'arme, `weapon/client/**` : renderers projectiles, HUD armes, clics) |
| orbital | `orbital/**` (OrbitalRemoteItem, OrbitalStrikeEntity, `orbital/client/**` : anneaux, rayon, dôme) |
| assets | `tools/**`, `assets/skyforce/objects/**`, `assets/skyforce/textures/**` |
| data | `assets/skyforce/lang/**`, `assets/skyforce/models/**`, `data/skyforce/recipes/**`, `data/skyforce/tags/**`, `data/skyforce/advancements/**` |
