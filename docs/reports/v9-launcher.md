# V9 launcher — rapport

Compile : `compileJava processResources` OK (1 seule compilation). Rien n'a été lancé en jeu.

## Fait

1. **Multibloc 2 × 3** (`MissileLauncherBlock`) : propriétés `part` (0..5) et `facing` (tour → plaque).
   Parts 0-2 = tour (la part 0 porte le block entity et les munitions), part 3 = plaque (2 px), parts 4-5 = espace du
   missile (sans forme, invisibles, non remplaçables). Pose : il faut les 5 autres blocs libres et modifiables par le
   joueur (`mayInteract` + `mayUseItemAt`), plaque à droite du joueur d'abord, sinon les autres côtés ; sinon refus.
   Casser une part enlève tout (un seul objet lâché, munitions lâchées). Piston : bloqué. Clic droit sur n'importe
   quelle part ouvre le menu. **V8** : un ancien bloc se charge en `part=0` seul, garde son menu et tire depuis le
   bloc au-dessus comme avant (pas de plaque, pas de missile affiché).
2. **Missile debout sur la plaque** (`LauncherRenderers.Plate`, BlockEntityRenderer) : type choisi dans le menu s'il y
   en a dans le bloc, sinon première munition présente ; vide = plaque seule. Les slots sont maintenant synchronisés
   au client (`getUpdateTag` / `sendBlockUpdated`).
3. **Version missile de chaque bombe** (`LauncherMissileDraw`) : missile cubique dessiné par code (corps gris,
   ailettes, tuyère, bague + ogive à la couleur `BombType.color()`, 3 formes d'ogive selon le type ; nucléaire plus
   gros avec bague noire). Salve / croisière / MIRV utilisent leur bbmodel existant. Même dessin sur la plaque, à la
   montée et à la descente.
4. **Montée / descente** : nouvelle entité visuelle `skyforce:launcher_missile` (`LauncherMissileEntity`, sans
   propriétaire, sans collision, sans dégât, jamais sauvegardée). Salve : les missiles partent l'un après l'autre
   (3 ticks). Bombe : le missile pique sur la cible, et la vraie bombe (`HeavyBombEntity.drop`, donc toutes les règles
   de `bombs`) est lâchée 2 blocs au-dessus du sol à l'arrivée. Propriétaire hors ligne ou zone déchargée = annulé,
   comme avant (vérifié aux deux étapes).
5. **Curseur de salve** 1..`MissileStrikes.MAX_MISSILES` dans le menu (visible pour la salve). Le message porte
   `count` ; le serveur refuse hors bornes et prend `min(count, munitions)`. Toutes les vérifications de
   `LauncherFire.handle` sont conservées.
6. **Avion** : missiles sélectionnés → la molette règle la salve 1..4 (`MissileSalvoMessage`, borné côté serveur,
   1 munition par missile, `min(salve, munitions)`), affichée au HUD. Renvoyée à chaque montée à bord.
7. `CinemaHooks.launcherFired(p, pad, target, type, HOP)` appelé à chaque tir réussi (MIRV compris).

## Fichiers

- `launcher/` : `MissileLauncherBlock`, `LauncherBlockEntity`, `LauncherFire`, `LauncherFireMessage`, `LauncherOrdnance`,
  `LauncherSetup` (entité + message 1), **nouveau** `LauncherMissileEntity`
- `launcher/client/` : `LauncherScreen`, `LauncherClientSetup`, **nouveaux** `LauncherMissileDraw`, `LauncherRenderers`
- `weapon/` : `MissileLauncher` (salve), **nouveau** `MissileSalvoMessage` ; `weapon/client/WeaponInput` (molette)
- `weapon/client/WeaponHud` : **1 ligne ajoutée** (affichage de la salve) — fichier hors de ma liste, pas d'autre moyen
  d'afficher au HUD
- assets : `blockstates/missile_launcher.json`, **nouveau** `models/block/missile_launcher_plate.json`

## Clés de langue

```json
{
  "gui.skyforce.launcher.count": ["Missiles : ", "Missiles: "],
  "hud.skyforce.missile_salvo": ["Salve x%s (molette)", "Salvo x%s (wheel)"],
  "entity.skyforce.launcher_missile": ["Missile du lance-missiles", "Launcher missile"]
}
```

`gui.skyforce.launcher.salvo` existe déjà : son `%s` reçoit maintenant le nombre du curseur.

## Tester en jeu

- `/give @s skyforce:missile_launcher` ; poser avec 2 × 3 libres (essayer aussi sans place : refus).
- `/give @s skyforce:missile 64`, `/give @s skyforce:nuke_bomb`, `/give @s skyforce:cryo_bomb`,
  `/give @s skyforce:cruise_missile_remote`, `/give @s skyforce:mirv_remote` ; les mettre dans le bloc : le missile
  apparaît sur la plaque ; changer de type avec `<` `>`.
- Salve : régler le curseur, cliquer la carte, FEU. Bombe : le missile monte, puis un missile pique sur la cible.
- Casser la plaque, puis une part de la tour : tout disparaît, 1 objet + munitions au sol.
- Monde V8 avec un ancien lance-missiles : il s'ouvre et tire encore.
- Avion avec nacelle de missiles : sélectionner les missiles, molette → « Salve xN » au HUD, touche de tir secondaire.

## Non vérifié

- Rien n'a été vu en jeu (rendu du missile, plaque, curseur, molette).
- `minecraft:textures/misc/white.png` sert de texture blanche au missile dessiné par code : présence supposée en 1.20.1.
- Le MIRV part maintenant de la plaque, à côté de la tour : collision éventuelle au décollage non testée.
- Le type affiché sur la plaque vient du menu du client local (les autres joueurs voient leur propre sélection).
- Avion : le délai entre deux tirs ne change pas avec la salve (4 missiles = 4 munitions, même cadence) ; équilibrage à voir.
- Rotation / miroir de structure (`/place`, blocs de structure) non gérés pour le multibloc.
- `graphify update .` non lancé (éviterait des conflits de fusion entre worktrees).
