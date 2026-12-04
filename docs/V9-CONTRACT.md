# SkyForce V9 (0.9.0) — contrat partagé (s'ajoute à V1..V8)

Mod Forge 1.20.1, modid `skyforce`, package `com.craftostudio.skyforce`, addon d'Immersive Aircraft. Style cubique.
Chaque agent a UN domaine ci-dessous, travaille dans son worktree, et ne touche pas aux fichiers des autres domaines.

## Règles pour tous (obligatoires)
- **FRUGAL** : lis seulement les fichiers de ton domaine. Pas de recherche large, pas de refactor, pas de doc en plus.
  Réutilise l'existant (helpers, patterns du package voisin). Compile au plus 3 fois, à la fin.
- **Compiler** (outil PowerShell, depuis la racine de TON worktree) :
  `$env:JAVA_HOME="C:\Users\Sayan\.jdks\jdk-17.0.13+11"; $env:Path="$env:JAVA_HOME\bin;$env:Path"; .\gradlew.bat compileJava processResources --no-daemon -q *> build-log.txt`
  puis lis `build-log.txt`. D'autres agents compilent en même temps : si Gradle échoue pour mémoire/verrou, attends et relance.
  Ne lance JAMAIS le jeu ni un serveur. Ne tue aucun processus java.
- **Langue** : n'édite PAS `assets/skyforce/lang/*.json`. Mets tes clés dans ton rapport, dans un bloc
  ```json {"clé": ["texte français", "english text"]}```. Dans le code : `Component.translatableWithFallback(clé, anglais)`.
- **Config** : les options existent déjà, ne modifie pas `config/SkyClientConfig.java` ni `config/SkyConfig.java` :
  `SkyClientConfig.on(SkyClientConfig.DISTORTION | BLAST_EFFECTS | ROLL_ARROWS | CINEMATIC_NUKE | CINEMATIC_LAUNCHER |
  CINEMATIC_ALIENS)`, serveur `SkyConfig.FLYING_BLOCKS_RESPECT_PROTECTION`.
- **Sécurité multijoueur** : tout ce qui casse/pose des blocs ou blesse passe par `space.SpaceBlast` / `bombs.BombRules`
  (propriétaire en ligne, `mayEdit` + FakePlayer, PvP `mayAffect`, `BlockBudget` par tick, jamais de chargement de chunk).
  Message c2s : tout champ validé côté serveur (portée, objet en main, bornes, cadence). Message s2c : le handler
  commence par `if (player != null) return;`. Code client uniquement dans des classes `client/`.
- **Sons** : aucun son généré, aucun téléchargement. Utilise les sons du dépôt (`assets/skyforce/sounds`, `docs/sounds-raw`)
  et les sons vanilla (superposés, pitch modifié). S'il manque vraiment un son, propose 1-2 liens CC0 dans ton rapport.
- **Droits** : noms et designs à nous. Aucun nom de film, de marque ou de modèle réel dans le code, les textes, les fichiers.
- **Fin** : `git add -A && git commit` sur la branche de ton worktree (message en anglais « V9 <domaine>: … »), puis écris
  `docs/reports/v9-<domaine>.md` (commité aussi) : ce qui est fait, fichiers, clés de langue, commandes pour tester en jeu
  (`/give`, `/summon`, touches), ce qui n'est pas vérifié. Ajoute si utile un scénario `tools/test/scenarios/v9_<domaine>.txt`
  (regarde un scénario existant pour la syntaxe).

## Domaines

### launcher — lance-missiles (package `launcher`, + `weapon/client/WeaponInput`, tir missiles de `jet`)
1. Le lance-missiles occupe **2 blocs au sol × 3 de haut** : une colonne = la rampe (tour), l'autre = une plaque où la
   munition chargée se tient **debout, avec son vrai modèle 3D** (BlockEntityRenderer). Vide : seulement la plaque.
   La munition affichée = le type sélectionné dans le menu s'il y en a dans le bloc (sinon la première présente).
   Poser demande la place libre ; casser une partie enlève tout ; un lance-missiles V8 déjà posé continue de marcher.
2. **Version missile de chaque bombe** (`bombs.BombType`, nucléaire comprise) : modèle de missile par type (couleur/ogive
   propre), utilisé sur la plaque, à la montée et à la descente (plus de bombe qui tombe : un missile qui pique).
3. **Curseur du nombre de missiles** (1..`MissileStrikes.MAX_MISSILES`) dans le menu pour la salve ; le serveur borne
   à min(curseur, munitions). Garde toutes les vérifications de `LauncherFire.handle`.
4. **Avion** : quand les missiles sont l'arme sélectionnée, la molette règle le nombre tiré par salve (1..4, affiché au HUD,
   validé côté serveur). Les télécommandes ont déjà le clic gauche.
5. Au tir : appelle `cinema.CinemaHooks.launcherFired(p, pad, target, type, HOP)` (corps fait par le domaine cinema).

### aliens — invasion (package `aliens`, sauf `client/` de rendu du trou de ver)
1. Télécommande : accroupi + clic fait défiler **3 modes** : Précis, Large, **Contrôle**.
2. En Contrôle : après l'invasion, viser un bloc/une entité + clic = ordre ; les drones (et tripodes) de CE joueur y vont
   et attaquent. Ordre c2s validé (télécommande en main, portée 256, cible chargée, 1 ordre / 10 ticks, seulement ses aliens).
   Marqueur visuel court à la cible. Le vaisseau-mère n'est pas contrôlable.
3. À l'appel : `cinema.CinemaHooks.alienInvasion(caller, target, wormholePos, mode)`.

### lensing — trou de ver + trou noir (packages `space/wormhole/client`, `space/blackhole/**`, `fx`)
1. **Vraie déformation de l'image** (air chaud / lentille) derrière le trou de ver et le trou noir : post-traitement
   (shader `assets/skyforce/shaders/…`) qui tord le décor déjà rendu autour du centre projeté à l'écran. Active par
   défaut (`DISTORTION`). **Si un pack de shaders est actif** (Oculus/Iris, détecté par réflexion sur
   `net.irisshaders.iris.api.v0.IrisApi`, sans dépendance) ou si le shader ne charge pas : bascule silencieuse sur la
   version simulée actuelle. Jamais de crash, jamais d'écran noir.
2. **Trou noir en vrai 3D** (rendu physique générique, à nous) : ombre noire sphérique ; disque d'accrétion épais fait de
   plusieurs anneaux orange/blanc tournant à des vitesses différentes, plus lumineux du côté qui vient vers la caméra ;
   le disque de l'arrière visible **au-dessus et en dessous** de l'ombre (arche) ; fin anneau de photons collé au bord.
3. **Sons du trou noir** : grondement grave en boucle, aspiration qui monte avec la taille, implosion (sons existants).
4. Le vaisseau-mère/les aliens arrivent par le trou de ver avec cette déformation.

### explosions — bombes (package `bombs`, `space/SpaceBlast` débris)
1. **Cratère nucléaire refait** : bords irréguliers (bruit), **terre brûlée** (terre stérile, gravier, basalte, cendre,
   quelques braises) au lieu du sol noir/vert ; plus d'anneau de terre marron ; plus creusé au centre, en pente douce.
2. **Effets sur le joueur** près d'une grosse explosion (nucléaire, titan, thermobarique, spatiales), selon la distance :
   écran blanc puis flou qui revient, lenteur, fatigue de minage, oreilles qui sifflent (son aigu + autres sons étouffés,
   réutilise le module `audio`). Côté client coupé par `BLAST_EFFECTS` ; les effets de potion restent côté serveur.
3. **Blocs qui s'envolent** : mélange, certains se cassent en vol/à l'impact, d'autres se reposent. Ils se posent
   partout, sauf si `FLYING_BLOCKS_RESPECT_PROTECTION` (alors seulement où le propriétaire peut construire). Budgétés.
4. **Moins de structures qui flottent** : après un cratère, ce qui n'est plus soutenu tombe ou casse. Corrige
   `Collapse.hanging` : le parcours de support est facturé au `BlockBudget` par nœud visité, reporté s'il est épuisé.
5. **Anti-bunker** : meilleur (pénètre plus, explosion souterraine plus forte, colonne de poussière) ; ne détone PAS en
   traversant feuilles/plantes/neige/verre fin : seulement après avoir traversé du sol solide.
6. À la détonation nucléaire : `cinema.CinemaHooks.nukeDetonated(level, owner, center, radius)`.

### cinema — cinématiques (package `cinema`, `strike` pour le bombardier)
1. Remplis `cinema/CinemaHooks.java` (signatures fixes) : message s2c vers le seul tireur, joué si l'option
   `CINEMATIC_LAUNCHER` / `CINEMATIC_NUKE` / `CINEMATIC_ALIENS` est active et s'il n'est pas dans la zone de danger.
   - Lance-missiles : plan sur la plaque, allumage, montée suivie, plan haut, piqué sur la cible, impact vu de loin.
   - Nucléaire : éclair, boule de feu, champignon qui monte vu de loin, onde de choc qui arrive.
   - Invasion alien : le ciel se tord, le trou de ver s'ouvre, le vaisseau sort, les tripodes touchent le sol.
2. **Bombardier géant** amélioré : approche plus longue, plan sous la soute, chapelet de bombes, plan large du tapis.
3. **Aucune caméra dans le sol** : correction centrale (dans le directeur) : chaque position de caméra est remontée
   au-dessus du relief/des blocs (marge 1,5 bloc) et hors des blocs pleins, pour TOUTES les cinématiques.
4. Plus de cinéma : barres noires, fondus, léger tremblement, ralenti sur l'impact, titre court en bas.

### air — 2 avions (package `jet`, nouveaux fichiers ; n'édite pas `client/SkyKeys.java`)
1. **Chasseur furtif « Harfang »** (bi-réacteur furtif à dérives inclinées, soutes fermées) : très maniable, furtif
   (`Stealthy`), canon + missiles en soute. 2. **Avion cargo « Albatros »** (quadri-turbopropulseur à aile haute, rampe
   arrière) : lent, lourd, 1 pilote + 7 passagers, coffre 54 emplacements, hélices animées, leurres, pas d'arme.
   Pour chacun : entité, modèle cubique détaillé, texture (voir `tools/textures_v6.py`), item, recette, onglet créatif.

### tank — 1 char (package `ground`, nouveaux fichiers)
**Char lourd « Bison »** (char de combat à tourelle plate et anguleuse, jupes latérales) : plus de blindage et de vie
que le Rhino, plus lent, canon principal plus fort, mitrailleuse coaxiale, chenilles animées, fumée d'échappement.
Entité, modèle cubique détaillé, texture, item, recette, onglet créatif.

### settings — paramètres (`cinema/client/CinemaConfigScreen` → écran à onglets, `client/**`, commandes d'avion)
1. **Écran complet à onglets** : Cinématiques, Effets, Explosions, Commandes, Sons, Langue. Chaque option de
   `SkyClientConfig` y est modifiable (interrupteurs), enregistrée tout de suite ; onglet Commandes : `ROLL_ARROWS` +
   bouton vers les touches vanilla ; onglet Langue : Français / English (comme `LanguageChoiceScreen`).
   Ouverture : Mods > SkyForce Warfare > Config, et une touche (défaut O, utilisable à pied).
2. **`ROLL_ARROWS` désactivé par défaut** : Q/D penchent et tournent l'avion comme avant la V8b ; activé : Q/D = lacet,
   flèches = roulis/tangage (comportement V8b). B (tonneau) et L (atterrissage auto) marchent dans les deux cas.
