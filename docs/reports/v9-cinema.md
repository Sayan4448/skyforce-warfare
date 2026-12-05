# V9 cinema — rapport

Compile : `compileJava processResources` OK (1 compilation). Rien n'a été lancé en jeu.

## Fait
1. **CinemaHooks rempli** (signatures inchangées). Chaque hook envoie `CinemaSceneMessage` (s2c, canal `skyforce_cinema`,
   enregistré en dernier : les ids existants ne bougent pas) au seul tireur, sauf s'il est dans la zone de danger
   (lance-missiles : < 64 blocs de la cible ; nucléaire : < rayon × 1,5 + 16 ; aliens : < 40 blocs de la cible).
   Le client rejoue le test de distance et lit l'option `CINEMATIC_LAUNCHER` / `CINEMATIC_NUKE` / `CINEMATIC_ALIENS`.
   - Lance-missiles : plaque, allumage, montée suivie, plan haut, piqué, impact vu de loin (ralenti + fondu blanc).
     Durées calées sur `hopTicks`. Cible hors des chunks chargés : on reste au lanceur et on regarde l'horizon.
   - Nucléaire : éclair (fondu blanc, ralenti), boule de feu, champignon vu de loin, onde de choc vue depuis le joueur.
   - Aliens : ciel qui se tord (roulis), trou de ver, sortie du vaisseau, tripodes au sol.
   - Le missile et le vaisseau sont suivis sans connaître leur classe (entité en mouvement la plus proche du point
     attendu) ; sinon une trajectoire estimée est utilisée.
2. **Bombardier** : approche plus longue (`MAX_RUN_IN` 260 → 340, départ jusqu'à 230 blocs derrière le joueur),
   5 plans : approche (caméra devant l'avion), passage de côté, sous la soute, chapelet de bombes, tapis en plan large.
3. **Aucune caméra dans le sol** : `CinematicDirector.keepAboveGround()` pour toutes les cinématiques (hors scènes
   spatiales plein écran). Position remontée à 1,5 bloc au-dessus du relief (heightmap sans feuilles, pas dans les
   dimensions à plafond) et hors des blocs pleins ; la caméra vise de nouveau son sujet après la remontée.
4. **Plus de cinéma** dans `Shot` (valeurs par défaut, anciens plans inchangés) : `title()` (titre court en bas, ×1,5),
   `shake(t)` (léger tremblement, respecte l'option « tremblement d'écran »), `timeScale(t)` (ralenti).
   Barres noires et fondus : déjà là, utilisés par les nouveaux plans. `SimpleShot` : plan scripté réutilisable.

## Fichiers
- Nouveaux : `cinema/CinemaSceneMessage.java`, `cinema/client/SceneCinematics.java`, `cinema/client/SimpleShot.java`
- Modifiés : `cinema/CinemaHooks.java`, `cinema/CinemaSetup.java`, `cinema/client/{CinematicDirector,Shot,ShotMath,CameraState}.java`,
  `strike/client/AirstrikeCinematic.java`, `strike/StrikePlaneEntity.java` (2 constantes)
- **Attention fusion** : `cinema/CinemaHooks.java` (stub) et `config/SkyClientConfig.java` n'étaient pas commités dans la
  base du worktree. Je les ai copiés tels quels depuis le dépôt principal pour que la branche compile.
  `SkyClientConfig.java` est identique à celui du dépôt principal (aucune modification de ma part).

## Clés de langue
```json
{
  "hud.skyforce.cinema.impact": ["IMPACT", "IMPACT"],
  "hud.skyforce.cinema.launcher.pad": ["SUR LA PLAQUE", "ON THE PAD"],
  "hud.skyforce.cinema.launcher.ignition": ["ALLUMAGE", "IGNITION"],
  "hud.skyforce.cinema.launcher.climb": ["MONTÉE", "CLIMB"],
  "hud.skyforce.cinema.launcher.high": ["CIBLE EN VUE", "TARGET IN SIGHT"],
  "hud.skyforce.cinema.launcher.dive": ["PIQUÉ FINAL", "TERMINAL DIVE"],
  "hud.skyforce.cinema.nuke.flash": ["ÉCLAIR", "FLASH"],
  "hud.skyforce.cinema.nuke.fireball": ["BOULE DE FEU", "FIREBALL"],
  "hud.skyforce.cinema.nuke.mushroom": ["CHAMPIGNON", "MUSHROOM CLOUD"],
  "hud.skyforce.cinema.nuke.shockwave": ["ONDE DE CHOC", "SHOCKWAVE"],
  "hud.skyforce.cinema.aliens.sky": ["LE CIEL SE TORD", "THE SKY TWISTS"],
  "hud.skyforce.cinema.aliens.wormhole": ["TROU DE VER", "WORMHOLE"],
  "hud.skyforce.cinema.aliens.ship": ["LE VAISSEAU SORT", "THE SHIP EMERGES"],
  "hud.skyforce.cinema.aliens.tripods": ["TRIPODES AU SOL", "TRIPODS ON THE GROUND"],
  "hud.skyforce.cinema.airstrike.approach": ["EN APPROCHE", "ON APPROACH"],
  "hud.skyforce.cinema.airstrike.bay": ["SOUTE OUVERTE", "BAY OPEN"],
  "hud.skyforce.cinema.airstrike.string": ["BOMBES LARGUÉES", "BOMBS AWAY"],
  "hud.skyforce.cinema.airstrike.wide": ["TAPIS DE BOMBES", "CARPET BOMBING"]
}
```

## Tester en jeu
- Bombardier : `/give @s skyforce:airstrike_remote`, viser un point à plus de 60 blocs, clic droit, rester immobile au sol.
- Lance-missiles / nucléaire / aliens : dépend des domaines `launcher`, `explosions`, `aliens` qui appellent les hooks.
  Tirer debout au sol, hors zone de danger. Maj = passer.
- Caméra hors du sol : lancer une frappe orbitale ou aérienne depuis une vallée, une forêt, près d'une falaise.

## Non vérifié
- Rien n'a été vu en jeu : cadrages, durées et distances sont réglés à l'aveugle.
- Ralenti : change `Timer.msPerTick` du client par réflexion (noms SRG `f_90991_`, `f_92521_`, vérifiés dans les
  mappings 1.20.1). Si la réflexion échoue : vitesse normale, une ligne de log debug. Effet visuel en multijoueur non testé.
- Suivi du missile / du vaisseau : dépend de ce que les autres domaines font apparaître (entité qui bouge près de la
  plaque, de la cible, du trou de ver). Sinon trajectoire estimée, qui peut ne pas coller à la vraie.
- Zone de danger du lance-missiles : 64 blocs fixes, je ne connais pas le rayon par type de munition. La cinématique
  s'arrête de toute façon dès que le joueur prend un dégât.
- Remontée de caméra : dans un bâtiment, la caméra passe sur le toit (voulu : jamais dans un bloc).
- Aucun son ajouté (les modules de jeu jouent les leurs). Pas de scénario de test ajouté.
- `graphify update .` non lancé : `graphify-out/` est suivi par git, 8 agents en parallèle = conflits de fusion.
