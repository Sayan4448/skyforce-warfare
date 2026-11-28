# SkyForce V2 — contrat partagé (s'ajoute à docs/V1-CONTRACT.md, mêmes règles)

V1 est validée en jeu (tag v0.1.0). Relire `docs/V1-CONTRACT.md` (règles §1, ownership §6), `docs/ia-api/ADDON-GUIDE.md`,
et le code V1 du module concerné : V2 RÉUTILISE ce qui existe (FauconEntity/JetRenderer/JetHud, GroundVehicleEntity/Rhino*,
SkyWeapon/WeaponInput/Targeting/MissileEntity, OrbitalStrikeEntity.spawn). Pas de copier-coller massif : factoriser.
Tests en jeu de la V1 : docs/TEST-FINDINGS-V1.md (pièges vus : `tickVisuals` après `super.tick`, `yRotO` déjà écrasé au début de `tick`).

## 1. Nouveaux objets de registre (déjà déclarés par l'intégrateur, stubs présents)
Entités :
| id | classe (stub) | taille | module |
|---|---|---|---|
| `gerfaut` | `jet.GerfautEntity extends FauconEntity` | 2.8 × 1.4 | jet |
| `marteau` | `jet.MarteauEntity extends FauconEntity` | 2.8 × 1.6 | jet |
| `corbeau` | `jet.CorbeauEntity extends FauconEntity` | 3.2 × 1.2 | jet |
| `hydre` | `ground.HydreEntity extends GroundVehicleEntity` | 3.0 × 2.0 | ground |
| `taureau` | `ground.TaureauEntity extends GroundVehicleEntity` | 3.0 × 2.0 | ground |
| `rocket` | `weapon.RocketEntity extends BulletEntity` | 0.3 | weapon |
| `bomblet` | `weapon.BombletEntity` (ThrowableProjectile) | 0.3 | weapon |
| `orbital_beacon` | `weapon.BeaconEntity` (ThrowableProjectile) | 0.5 | weapon |
| `artillery_shell` | `ground.ArtilleryShellEntity extends ShellEntity` | 0.3 | ground |
Le module jet PEUT changer la hiérarchie (ex. base `jet.JetEntity` commune, Faucon/Gerfaut/Marteau/Corbeau en héritent) tant
que les constructeurs publics `(EntityType<? extends AircraftEntity>, Level)` restent.

Items : véhicules `gerfaut, marteau, corbeau` (AircraftItem), `hydre, taureau` (VehicleItem) ; armes IA `rocket_pod` (FRONT),
`heavy_gun` (FRONT), `cluster_bomb_rack` (DROP), `orbital_beacon_rack` (DROP, épique) ; munitions `rocket, cluster_bomb,
orbital_beacon, artillery_shell` ; pièces `stealth_panel, radar_unit, howitzer_barrel`.
Sons : réutiliser ceux de V1 (jet_engine, jet_afterburner, cannon_burst, machine_gun, missile_launch, tank_cannon,
tank_engine, big_explosion, bomb_whistle, lock_tone, flare_launch, orbital_*), pitch/volume différents par véhicule.

## 2. Véhicules
- **Gerfaut** (chasseur lourd bimoteur, style F-15/Su-27) : plus rapide que le Faucon (palier ~3.2 b/t, postcombustion
  ~5.5, plafond 7.5), roulis rapide. Armes : 5 slots — canon (FRONT), missiles A (FRONT ±2.2,0.75,-1.0), missiles B
  (FRONT ±1.2,0.6,0.0), bombes (DROP 0,0.45,-0.3), leurres (DROP 0,0.6,-3.6).
- **Marteau** (avion d'attaque au sol, style A-10) : lent (palier ~2.0, pas de postcombustion), très solide (durabilité ×3),
  décolle court (~25 blocs). Armes : 5 slots — `heavy_gun` (FRONT nez 0,0.7,3.6), roquettes (FRONT ±2.6,0.5,0.2),
  bombes (DROP ±1.5,0.5,0.0), bombes à sous-munitions (DROP ±1.5,0.5,-0.4), leurres (DROP 0,0.8,-3.2).
- **Corbeau** (bombardier furtif, aile volante style B-2) : palier ~2.4, pas de canon, pas de postcombustion. Armes :
  5 slots — bombes (DROP ±0.6,0.4,0.2), sous-munitions (DROP ±0.6,0.4,-0.4), balise orbitale (DROP 0,0.4,0.0), missiles
  (FRONT ±1.6,0.5,0.0), leurres (DROP 0,0.6,-2.4). Les missiles/radar ennemis verrouillent 2× plus lentement (furtif).
- **Hydre** (char anti-aérien) : tourelle 360°, canons jumeaux élévation −5..+85°, clic gauche = canons automatiques
  (balles rapides, explosives à proximité des aéronefs), clic droit = missiles sol-air (verrouillage auto sur aéronefs et
  mobs volants, réutilise MissileEntity/Targeting), radar qui tourne. Vitesse ~0.40 b/t.
- **Taureau** (artillerie automotrice) : tourelle 360°, canon élévation 0..+60°, clic gauche = obus d'artillerie balistique
  (portée ~200 blocs à 45°, grosse explosion, 100 ticks de recharge), clic droit maintenu = vue zoom. HUD : élévation,
  portée estimée de l'impact, temps de recharge. Vitesse ~0.30 b/t.

## 3. Nouvelles armes (module weapon)
- `rocket_pod` (FRONT) : salve de 6 roquettes non guidées (RocketEntity, 4 b/t, petite dispersion, traînée de fumée,
  explosion moyenne), 1 munition `rocket` = 1 roquette, 2 s entre salves.
- `heavy_gun` (FRONT) : gros canon rotatif (style GAU-8) — cadence 20/s, dégâts élevés, petits éclats d'explosion sans
  casser de blocs, son `cannon_burst` grave ; munition : poudre (1 = 30 obus).
- `cluster_bomb_rack` (DROP) : bombe qui s'ouvre à ~12 blocs du sol (ou après 40 ticks) en 10 `bomblet` dispersés,
  chacun explose (puissance ~2) ; munition `cluster_bomb`.
- `orbital_beacon_rack` (DROP) : largue une `orbital_beacon` (balise clignotante rouge, sifflement) ; à l'impact au sol
  elle appelle `OrbitalStrikeEntity.spawn(level, pos, owner = le tireur)` (toutes les protections orbitales s'appliquent) ;
  munition `orbital_beacon`, recharge 30 s, avertissement HUD.
- Sélection : les groupes secondaires existants (molette / touche Z) incluent maintenant roquettes, sous-munitions et balise
  quand elles sont montées ; clic gauche = canon OU heavy_gun ; clic droit = secondaire sélectionné.

## 4. Modèles (module assets) — mêmes axes et règles que V1 §4
Jets : mêmes noms de groupes que le Faucon pour que le renderer soit commun : `body`, `canopy`, `gear` (racine) avec
`gear_front/gear_left/gear_right`, `elevator_left/right` (pour l'aile volante = élevons), `rudder` (optionnel : absent sur
le Corbeau), `afterburner` (racine, optionnel : seulement Gerfaut, 2 flammes), `nozzle_glow` (racine).
- **gerfaut** ~8 × 6 × 2.4 : fuselage z −4..+4, 2 dérives à x ±0.9, 2 tuyères (±0.5, 1.0, −4.0), entrées d'air
  rectangulaires, siège (0, 0.8, 1.8), canon (−0.5, 1.0, 3.0), gear_front (0,0.6,2.6), gear_left/right (±1.0,0.6,−0.6).
- **marteau** ~7 × 7 × 2.4 : aile droite épaisse, 2 réacteurs en nacelles hautes à l'arrière (±0.9, 1.7, −2.0), double
  dérive en H à l'arrière, gros canon dans le nez (0, 0.7, 3.6), siège (0, 1.1, 2.0), gear_front (0,0.6,2.4),
  gear_left/right (±1.4,0.6,0.2).
- **corbeau** ~5 × 9 × 1.3 : aile volante en dents de scie, gris très foncé, cockpit à l'avant (0, 0.9, 1.0), 2 sorties de
  tuyère plates (±0.8, 0.8, −2.3), élevons `elevator_left/right` au bord de fuite (±3.0, 0.7, −2.0), pas de rudder,
  gear_front (0,0.5,1.6), gear_left/right (±1.4,0.5,−0.4).
Sol : mêmes conventions que le Rhino (`hull`, `track_0..3` racine, `turret`).
- **hydre** : châssis ~4.4 × 2.8 ; `turret` pivot (0, 1.3, −0.2) contenant `guns` (pivot (0, 1.8, 0.3), 2 canons longs
  2.0 à x ±0.35 vers +Z), `radar` (pivot (0, 2.4, −0.9), tourne), lanceurs de missiles sur les côtés de la tourelle
  (points de départ (±1.0, 1.9, −0.3)). Siège (0.5, 1.5, −0.7).
- **taureau** : châssis ~5.0 × 3.0 ; `turret` pivot (0, 1.4, −0.8) contenant `barrel` (pivot (0, 1.9, 0.4), canon de 4.2
  → bouche (0, 1.9, 4.6) à 0°), frein de bouche. Siège (0.6, 1.6, −1.6).
Armes (origine = point d'emport) : `rocket_pod` (tube à 6 alvéoles), `heavy_gun` (rotatif 7 canons, pour le nez du Marteau),
`cluster_bomb_rack` (bombe à ailettes rayée jaune), `orbital_beacon_rack` (capsule noire et rouge lumineuse).
Projectiles (nez +Z) : `rocket_projectile`, `bomblet_projectile`, `beacon_projectile`, `artillery_shell_projectile`.
Icônes 16×16 pour TOUS les nouveaux items. Mettre à jour docs/previews/contact_sheet.png (V1 + V2).

## 5. Propriété des fichiers (V2)
| Module | Fichiers |
|---|---|
| jet | `jet/**`, `data/skyforce/aircraft/{faucon,gerfaut,marteau,corbeau}.json` |
| ground | `ground/**`, `data/skyforce/aircraft/{rhino,mule,hydre,taureau}.json` |
| weapon | `weapon/**` |
| assets | `tools/**` (sauf tools/test/**), `assets/skyforce/objects/**`, `assets/skyforce/textures/**` (sauf effect/) |
| data | `assets/skyforce/lang/**`, `assets/skyforce/models/**`, `data/skyforce/recipes/**`, `tags/**`, `advancements/**`, docs/RECIPES.md |
| intégrateur | registres, config, util, build, sounds, tools/test/** |
Les clés de langue nouvelles : à lister dans le rapport (le module data écrit celles de ce contrat ; l'intégrateur fusionne
le reste).
