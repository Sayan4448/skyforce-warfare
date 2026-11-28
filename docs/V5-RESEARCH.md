# SkyForce V5 — recherche (mods existants, rendu, modèles CC0, sons libres)

Recherche du 2026-11-28 (rôle researcher). Rien n'a été téléchargé. Règle : on reprend des **idées** aux autres mods, jamais
leurs assets ni leur code. Chaque licence marquée « vérifiée » a été lue sur la page de l'asset ce jour-là. Elle est à
relire au moment du téléchargement : une licence Freesound peut changer.

---

## (a) Mods Minecraft similaires : mécaniques et astuces à reprendre

| Mod (lien) | Ce qu'il fait | Idée à reprendre pour V5 |
|---|---|---|
| [Orbital Railgun (Mishkis, MIT)](https://modrinth.com/mod/orbital-railgun) + ports [Renewed](https://modrinth.com/project/m2HPONcc) / [Reforged](https://www.curseforge.com/minecraft/mc-mods/orbital-railgun-reforged) | Viser (clic droit maintenu) puis tirer (clic gauche). Le tir arrive environ 30 s plus tard. Shaders lourds, aberration chromatique, avertissement photosensibilité | Délai visible entre ordre et impact (suspense). Limiter les flashs plein écran et prévoir un réglage client « flash réduit » |
| [Zoxy's Orbital Strike Cannon](https://www.curseforge.com/minecraft/mc-mods/zoxys-orbital-strike-cannon) | `stab` : puits étroit jusqu'à la bedrock. `nuke <rings 1-16>` : rayon piloté par un nombre d'anneaux | La puissance 1-5 se lit directement en nombre d'anneaux de choc visibles (1 anneau par niveau) |
| [Create ICBM](https://www.curseforge.com/minecraft/mc-mods/create-icbm) | 4 tiers, Red Matter = trou noir qui grandit. Lock Height : montée verticale avant le virage. Arc balistique jusqu'à 10 000 blocs. Rendu client lissé avec moitié moins de paquets. Son retardé selon la distance | MIRV : montée verticale fixe puis bascule. Interpolation client du missile. Son décalé de `distance / 17` ticks (vitesse du son ≈ 17 blocs/tick) |
| [Endless Devour (Fabric 1.21)](https://www.curseforge.com/minecraft/mc-mods/endless-devour) | Trou noir : attraction en 1/d², grappes de blocs = **une seule entité** avec offsets relatifs (1 tick, 1 paquet). Grappes en rotation, plafond global d'entités, mort à l'horizon, dégâts selon la distance dans un anneau, scan de nettoyage par coquilles neuves seulement, jets polaires aux paliers de consommation, 10 trous max par dimension | Le budget de `black_hole` doit reprendre ce schéma : grappes multi-blocs en une entité, plafond global, scan par coquilles. Les jets polaires peuvent servir de phase « finale » avant l'effondrement |
| [Black hole and nuke guns](https://www.curseforge.com/minecraft/mc-mods/black-hole-and-nuke-guns) | Le trou noir s'effondre après 5 s avec des étincelles électriques | Effondrement annoncé par des arcs électriques autour du cœur (2-3 s avant l'implosion) |
| [Nullstar (Forge 1.20.1, WIP)](https://www.curseforge.com/minecraft/mc-mods/nullstar) | Accrétion violente, tempêtes de cendres et de débris, distorsion écran | Tempête de débris en particules autour du trou noir, pas en vraies entités |
| [Saucer](https://www.curseforge.com/minecraft/mc-mods/saucer) / [The Stellar Conquest](https://www.curseforge.com/minecraft/mc-mods/the-stellar-conquest) / [Xenofall](https://www.curseforge.com/minecraft/mc-mods/xenofall) | Soucoupe invincible qui aspire les mobs avec un rayon. Vaisseau-mère errant (boss). Vaisseau-mère écrasé | Le vaisseau-mère est **invulnérable** (entité visuelle) : pas de combat, juste le spectacle. Option : aspirer brièvement les mobs avant le tir |
| [Predator Missile (Fabric/Forge 1.20.1)](https://www.curseforge.com/minecraft/mc-mods/predator-missile) | Caméra noir et blanc façon thermique, pilotage à la souris, boost à sens unique (plus rapide, moins maniable), touche d'abandon, alerte « perte de signal ». Le joueur reste vulnérable sur place. Réglages serveur : dégâts terrain, tir ami, plafond de missiles actifs, ogive « Clean » sans casse | `cruise_missile` : boost Espace à sens unique qui réduit le taux de virage. Bruit d'image et « SIGNAL FAIBLE » près de la portée max. Le corps du joueur reste visible et vulnérable. Un seul missile piloté par joueur |
| [MissileCraft](https://www.curseforge.com/minecraft/mc-mods/missilecraft) | Storm Shadow : vol bas, suit le relief, remonte puis plonge. Tomahawk : déploie ses ailes après le lancement. ATACMS Block 2 : s'ouvre à environ 125 blocs du sol et lâche 18 sous-munitions. Explosions **chronologiques** : flash, boule de feu, anneau blanc au sol, colonne de poussière 20-40 s, nuage, débris. Son et tremblement d'écran à la vitesse du son. Sol éclairé la nuit | Croisière : ailes repliées au booster, dépliées en croisière (2 états du modèle). MIRV : séparation vers 120-160 blocs au-dessus de la cible. `SpaceBlast` : enchaîner les phases flash, anneau au sol, colonne de poussière et débris au lieu de tout faire en un seul tick |
| [Tactical Missiles (1.12.2)](https://www.curseforge.com/minecraft/mc-mods/tactical-missiles) | MIRV, charges à plusieurs étages ou plusieurs largages | Confirme que la séparation en plusieurs temps (coiffe, puis ogives une à une) est lisible en jeu |

Repère réel pour la mise en scène MIRV : le « bus » libère les ogives **une à une**, chacune visant un point différent.
Une MRV plus rustique les disperse sans viser ([Wikipedia MIRV](https://en.wikipedia.com/wiki/MIRV)). Notre version :
anneau de `4 + 2*power` points, lâchers décalés de 2 à 4 ticks.

---

## (b) Recettes de rendu peu coûteuses (quads et billboards Minecraft)

**Boîte à outils commune**
- RenderTypes vanilla utiles : `RenderType.lightning()` (additif, sans texture, pour les rayons et éclairs),
  `RenderType.energySwirl(tex, u, v)` (UV défilantes, l'effet du creeper chargé : idéal pour les coques plasma et les
  anneaux), `RenderType.beaconBeam(tex, true)`, `RenderType.eyes(tex)` (émissif), et `RenderType.endPortal()` /
  `endGateway()` (champ d'étoiles en parallaxe, gratuit, pour l'intérieur d'un portail).
- Lumière pleine `0xF000F0`. Glows en additif sans écriture de profondeur. Ordre de dessin : opaque, puis disques, puis
  halos.
- Billboard = quad orienté avec `camera.rotation()`. Ruban de traînée = buffer circulaire des N dernières positions côté
  client, largeur et alpha décroissants, UV qui défilent.
- **Entités géantes** : surcharger `getBoundingBoxForCulling()` (AABB de la taille réelle du modèle) et
  `shouldRenderAtSqrDistance()`. Sinon le vaisseau-mère disparaît dès que son centre sort de l'écran. La portée de suivi
  serveur reste bornée par la view-distance : d'où le message s2c « far visual » à 512 blocs, rendu par un rendu de
  monde (`RenderLevelStageEvent`) et non par l'entité.
- Distorsion d'écran : on l'évite (PostChain fragile avec Oculus/Iris). On la simule par vignette sombre, halo et
  jitter de vertices.

**Trou noir + disque d'accrétion + lentille** (physique générique, aucune référence à un film)
1. Cœur : disque billboard **opaque noir** (rayon R, écriture de profondeur active) pour masquer ce qui est derrière.
2. Anneau de photons : anneau billboard fin et très lumineux à 1.05-1.15 R, plus un 2e anneau plus fin et plus pâle.
   NASA décrit des anneaux multiples, de plus en plus fins et faibles ([NASA SVS](https://svs.gsfc.nasa.gov/13326)).
3. Disque : maillage en anneau (32-64 segments, de 1.5 R à 4 R) incliné de 10 à 20° vers la caméra, texture
   `accretion_disk`. Rotation UV différentielle : 2-3 anneaux concentriques, l'intérieur tourne plus vite (ω ∝ r^-1.5).
   **Faux Doppler** : couleur de vertex × (1 + k·dot(tangente, vers la caméra)), donc le côté qui approche est plus
   brillant et plus bleu.
4. **Arc de lentille**, le trait qui « fait trou noir » : un 2e demi-anneau billboard (arc supérieur) qui passe
   par-dessus le cœur, plus un arc inférieur plus fin. C'est l'image de la face arrière du disque ; un disque plat
   lentillé paraît au-dessus et en dessous de l'ombre
   ([projet RPI](https://www.cs.rpi.edu/~cutler/classes/advancedgraphics/S21/final_projects/qianm.pdf)).
5. Halo `lensing_ring` à environ 6 R : sombre au centre, liseré clair, alpha faible. Il donne l'impression que le fond
   est tordu.
6. Particules en spirale vers l'intérieur (rayon qui diminue, vitesse ∝ r^-1.5) et blocs aspirés qui tournent sur
   eux-mêmes.
7. Effondrement : arcs électriques pendant 2 s, cœur et disque ramenés à 0 en 8-10 ticks, flash billboard qui grandit
   très vite, anneau de choc horizontal au sol (anneau en `energySwirl`), puis le dôme existant.

**Portail vortex (vaisseau-mère)** : 3 quads empilés (face vers le bas ou vers la caméra) avec `portal_vortex`, en
rotation **opposée** à des vitesses différentes. Disque central en `endGateway()` (étoiles). Liseré violet et vert
additif qui pulse. Ouverture « déchirure » : scale X d'abord, puis Y (fente qui s'ouvre), easing out-back. Jitter
sinusoïdal des vertices du liseré. Particules qui spiralent vers le centre. Fermeture : animation inverse plus un flash.

**Boule de plasma** : petit noyau blanc (billboard), couche bleu-blanc `plasma` en rotation, grand halo très
transparent. Effet Fresnel simulé par un anneau billboard plus clair au bord (ou une sphère `energySwirl`). Scintillement
de ±5 % (bruit). Traînée = ruban `plasma_trail` long et effilé, plus des étincelles `END_ROD` et `ELECTRIC_SPARK`.
Impact : flash, sphère de choc bleue qui gonfle, anneau au sol, puis cratère.

**Météore en entrée atmosphérique**
- Front de choc : billboard étiré dans l'axe de la vitesse, **devant** la roche, blanc-orange. C'est une onde d'étrave de
  gaz brûlant, avec derrière une queue de gaz ionisé et de poussière
  ([guide de dessin](https://edge.airmedia.org/draw-meteor)).
- Couleur du front qui évolue avec l'altitude : rouge sombre en haut, jaune, puis blanc près du sol.
- Traînée `meteor_fire` (ruban de 100 blocs et plus, visible de loin), fumée `CAMPFIRE_SIGNAL_SMOKE` qui reste
  longtemps, braises `LAVA` / `FLAME`, petits fragments qui se détachent.
- Pattern VFX courant : traînée, émetteur de débris, couche de front de choc, puis impact déclenché par événement
  ([Unity VFX meteor](https://www.skillshare.com/en/classes/unity-vfx-graph-meteor-effect/645969489)).
- Grondement sourd lancé bien avant l'arrivée. Ciel légèrement éclairé en orange à l'approche.

**Séparation MIRV** : bus = cylindre. Au point haut : (1) les 2 moitiés de coiffe partent en tournant, (2) les ogives
sont lâchées une à une (2-4 ticks d'écart) avec une petite impulsion latérale vers leur point de l'anneau, (3) chaque
ogive a un ruban `warhead_trail` et une petite lueur d'entrée (recette météore à l'échelle 0.3), (4) impacts décalés,
donc une chaîne d'explosions. Vu du sol : ce sont les traînées longues qui donnent la « pluie de feu ».

**Planète type Terre vue de l'espace** (la petite planète bleue Minecraft)
- Sphère ou cube-sphère avec texture blocky (océans bleus, terres vertes). Ombrage jour/nuit par couleur de vertex =
  dot(normale, direction du soleil).
- Nuages : coque à 1.02 R, alpha, rotation un peu plus rapide que le sol.
- **Limbe atmosphérique** : anneau billboard additif de 1.0 à 1.12 R, dégradé bleu, **masqué côté nuit** par la
  direction du soleil (astuce « 2 sphères + masque jour/nuit »,
  [forum UE](https://forums.unrealengine.com/t/how-do-you-apply-glow-only-to-the-edge-of-an-object/1190607)).
  Un Fresnel simple suffit vu de loin ([SideFX](https://www.sidefx.com/forum/post/319796/)).
- Reflet spéculaire : petit billboard additif au point de réflexion du soleil sur l'océan. Option : lumières de villes
  côté nuit.

**Anneau de Jupiter + cœur d'énergie (refonte de la cinématique orbitale)**
- Anneau = annulus plat `jupiter_ring` (bandes radiales, vides alpha), incliné d'environ 15°. Ombre de la planète sur
  l'anneau : vertices assombris derrière Jupiter par rapport au soleil.
- Cœur `energy_core` : il naît d'étincelles (particules qui convergent, scale de 0 à 1). Position θ(t) dans le plan de
  l'anneau avec ω(t) = ω0·e^(k·t) : les tours accélèrent. Longueur et brillance de la traînée ∝ vitesse. Billboard
  étiré dans l'axe de la vitesse pour simuler le flou de mouvement.
- Sortie : au tour final, raccord Hermite entre la tangente de l'anneau et la direction de la planète bleue. La caméra
  suit ou coupe (`Shot`), puis plan sol existant (rayon + dôme).

**Modèles géants** : `BBModelRenderer` avec scale (×8 à ×20). Au-delà d'environ 256 blocs, impostor billboard (silhouette
plus halo) pour ne pas dessiner des milliers de cubes. Repli si le modèle manque : cube texturé ou billboard plus une
ligne de log `WARN` unique.

---

## (c) Modèles 3D CC0 candidats (licence lue sur la page le 2026-11-28)

Attention : Poly Pizza mélange **CC0** et **CC-BY 3.0**. Tout ce qui vient de « Poly by Google » est en général CC-BY,
donc à exclure. Le Blender MCP `import_asset` sait chercher sur Poly Haven et Poly Pizza, mais il faut vérifier la
licence item par item. Conversion au style cubique : modificateur **Remesh mode Blocks** (octree depth 4-6), puis
reconstruction en cubes bbmodel (nez / avant vers +Z). Noter dans `docs/CREDITS-MODELS.md` : titre, auteur, URL,
licence, date, modifications.

| Rôle | Candidat (lien) | Auteur | Licence | Notes |
|---|---|---|---|---|
| mothership / UFO | [Ufo](https://poly.pizza/m/NgURFR5T9m) | hat_my_guy | CC0 vérifiée | Soucoupe low-poly : silhouette de base pour un disque de 60-100 blocs |
| mothership | [Spaceship (violet)](https://poly.pizza/m/Jqfed124pQ) | Quaternius | CC0 vérifiée | Proportions de vaisseau alien |
| mothership | [Spaceship](https://poly.pizza/m/VSxUAFhzbA) | Quaternius | CC0 vérifiée | Variante sci-fi |
| mothership | [Ultimate Spaceships pack](https://quaternius.com/packs/ultimatespaceships.html) | Quaternius | CC0 vérifiée | 10 vaisseaux × 5 couleurs, FBX/OBJ/Blend/glTF |
| greebles (dessous, cœur) | [Scifi Kit](https://poly.pizza/m/b6otgtfVoe) | Quaternius | CC0 vérifiée | Modules de base et de vaisseau |
| meteor_rock | [Moon Rock 01](https://polyhaven.com/a/moon_rock_01) (+ `moon_rock_02` à `07`) | Poly Haven (scan) | CC0 vérifiée (tout Poly Haven est CC0, [licence](https://polyhaven.com/license)) | 19k triangles, 0.2 m : remesh Blocks puis scale énorme. Parfait pour un « fragment de lune » |
| meteor_rock | [Rocks](https://poly.pizza/m/OQvi8PIZ40) / [Rock Large](https://poly.pizza/m/54jZKTAt5p) | Quaternius | CC0 vérifiée | Déjà low-poly, facile à cuber |
| meteor_rock | [Rock Formation](https://poly.pizza/m/pRY9BCFbmQ) | Kenney | CC0 vérifiée | Forme anguleuse |
| cruise_missile | [Simple missile](https://opengameart.org/content/simple-missile) | tbbk | CC0 vérifiée | Low-poly, prêt à l'emploi |
| cruise_missile | [3D Missile Model (Cherry Blast)](https://opengameart.org/content/3d-missile-model-cherry-blast) | PolygonDan | CC0 vérifiée | FBX/OBJ/Blend + texture |
| cruise / ICBM / warhead | [Blender models for Freeciv units](https://opengameart.org/content/blender-models-for-freeciv-units) | yd | CC0 vérifiée | 52 unités très low-poly. Tags `nuclear` et `warhead`. À inspecter pour Cruise Missile / Nuclear |
| mirv_missile (ICBM) | [Rocket](https://poly.pizza/m/9awwTQWYux) | hat_my_guy | CC0 vérifiée | Fusée simple : allonger, ajouter un étage et une coiffe |
| mirv_missile | [Mini Rocket](https://opengameart.org/content/mini-rocket) | David W CG | CC0 vérifiée | .blend/.glb, textures CC0 (ambientCG) |
| mirv_missile / station | [Space Kit](https://kenney.nl/assets/space-kit) | Kenney | CC0 vérifiée | 150 fichiers. Le contenu n'est pas listé sur la page : à inspecter (pièces de fusée, structures) |
| mirv_warhead | [Bomb](https://poly.pizza/m/0oNZ1y6ghg) | Quaternius | CC0 vérifiée | Corps de référence. Une ogive (cône émoussé) se fait aussi en 5 cubes |
| jupiter_station | [Space Base Modules](https://poly.pizza/m/5TxCebwK2h) | Kay Lousberg | CC0 vérifiée | Modules de station spatiale |
| jupiter_station | [Space Platform](https://poly.pizza/m/yxbeci4pxl) | Kay Lousberg | CC0 vérifiée | Plateforme sur laquelle poser le canon |
| jupiter_station | [Satellite Dish](https://poly.pizza/m/IDRrztoAMB) | Kenney | CC0 vérifiée | Antenne / parabole du canon |

**Écartés (pas CC0)** : [UFO de marcusnikira](https://poly.pizza/m/4nCAC4jP0a), [Asteroid de J-Toastie](https://poly.pizza/m/YS1jpm3mNr),
[Missile de Jarlan Perez](https://poly.pizza/m/1Xid2Qhqn2s), [Rocket de readerror](https://poly.pizza/m/3XQDKEVNcJ),
[Space Station Habitat de Crispy_Prawn](https://poly.pizza/m/ic8HNVDTQZ), [Satellite d'AroniaStudios](https://poly.pizza/m/K7kE2DCBY8) :
tous CC-BY 3.0. Écartés aussi : les modèles « Poly by Google » (ISS, Saturn V, etc.).

---

## (d) Sons libres candidats pour les 12 événements V5

Toutes les pages ci-dessous affichent **Creative Commons 0** (« vérifiée » = page du son ouverte et lue ; « filtre » =
listé dans une recherche Freesound filtrée CC0, page non ouverte). Certaines pages de qubodup affichent CC0 avec la
mention « See profile for CC BY attribution requirements ». La licence du son est CC0, mais on crédite tout le monde
dans `docs/CREDITS-SOUNDS.md` de toute façon (ça ne coûte rien).

| Événement | Choix principal | Licence / durée | Pourquoi | Alternatives |
|---|---|---|---|---|
| `jupiter_cannon_fire` | [Ion Cannon (qubodup)](https://freesound.org/people/qubodup/sounds/814049/) | CC0 vérifiée, 6.5 s | Tags `orbital-strike`, `superweapon`, `planetary attack` : c'est exactement le sujet | [Plasma Cannon Blast (Qvantor)](https://freesound.org/people/Qvantor/sounds/881259/), CC0 vérifiée, 2.7 s, descend de 3 octaves avec sub drop. [Mega Charge Cannon (dpren)](https://freesound.org/people/dpren/sounds/440147/), filtre |
| `plasma_impact` | [Space Explosion (qubodup)](https://freesound.org/people/qubodup/sounds/814054/) | CC0 vérifiée, 8.3 s | « astéroïde qui frappe un planétoïde » : impact énergétique et sec | [Shockwave (qubodup)](https://freesound.org/people/qubodup/sounds/814053/), filtre |
| `meteor_entry` | [meteor flyby (humanoide9000)](https://freesound.org/people/humanoide9000/sounds/329029/) | CC0 vérifiée, 18.1 s | Souffle de météore, assez long pour la descente lente (stream) | [Comet, Asteroid or Rocket (IENBA)](https://freesound.org/people/IENBA/sounds/698696/), CC0 vérifiée, 14 s. [SCI-FI Falling metior (Quezthepoet)](https://freesound.org/people/Quezthepoet/sounds/496908/), filtre |
| `meteor_impact` | [Cinematic Trailer Hit Explosion (Wakerone)](https://freesound.org/people/Wakerone/sounds/513110/) | CC0 vérifiée, 6.4 s | Gros hit cinématique, à superposer au `quake_rumble` existant | [World Ender Explosion (qubodup)](https://freesound.org/people/qubodup/sounds/814057/), filtre. [massive explosion (Hugofski)](https://freesound.org/people/Hugofski/sounds/177556/), filtre |
| `black_hole_open` | [Void of a Black Hole (ericnorcross81)](https://freesound.org/people/ericnorcross81/sounds/568574/) | CC0 vérifiée, 16 s | Souffle avec flanger et passe-bas : vide aspirant, organique | [Black hole.wav (vumseplutten1709)](https://freesound.org/people/vumseplutten1709/sounds/202877/), filtre. `singularity_hum` existant |
| `black_hole_collapse` | [Fantasy Implosion (qubodup)](https://freesound.org/people/qubodup/sounds/814047/) | CC0 vérifiée, 8.3 s | « anomalie qui aspire tout » puis implosion | [Implosion.wav (mango777)](https://freesound.org/people/mango777/sounds/548437/), filtre. [implosion_near (Klerrp)](https://freesound.org/people/Klerrp/sounds/121942/), filtre |
| `portal_open` | [Black Portal - Dark Dimension Rift (LilMati)](https://freesound.org/people/LilMati/sounds/657653/) | CC0 vérifiée, 3.1 s | Déchirure de dimension. Dérivé de [MATRIXXX_ 657652](https://freesound.org/people/MATRIXXX_/sounds/657652/) : vérifier aussi cette source | [Sci Fi portal (Bzourk)](https://freesound.org/people/Bzourk/sounds/322059/), filtre. [warp_portal (blindmaster)](https://freesound.org/people/blindmaster/sounds/544302/), filtre |
| `mothership_hum` | [Sci-fi Ambient Drone (LookIMadeAThing)](https://freesound.org/people/LookIMadeAThing/sounds/534018/) | CC0 vérifiée, 2 min 45 | Drone grave alien. Découper une boucle de 8-12 s en fondu enchaîné, pitch 0.8 | `singularity_hum` existant. Vanilla `block.beacon.ambient` pitch 0.5 |
| `mothership_beam` | [Large energy beam 3 (LPHypeR)](https://freesound.org/people/LPHypeR/sounds/651108/) | CC0 vérifiée, 26 s | Charge rapide **puis** long rayon destructeur : colle à la séquence charge puis tir | [Laser Beam Continuous (Qvantor)](https://freesound.org/people/Qvantor/sounds/881254/), CC0 vérifiée, 2.65 s, milieu bouclable. [Large energy beam 2](https://freesound.org/people/LPHypeR/sounds/650516/), filtre |
| `cruise_boost` | [Rocket Launch Boost and Burning B (TheLittleCrow)](https://freesound.org/people/TheLittleCrow/sounds/774270/) | CC0 vérifiée, 25 s | Booster saturé : garder la 1re seconde pour l'allumage et une boucle pour le boost | [Version A](https://freesound.org/people/TheLittleCrow/sounds/774245/), filtre. `jet_afterburner` existant en croisière |
| `mirv_launch` | [Far Away Rocket Launch (qubodup)](https://freesound.org/people/qubodup/sounds/211617/) | CC0 vérifiée (passé en CC0 le 2026-05-19), 27 s | Lancement lointain et doux : parfait entendu depuis le joueur à côté du silo | [Rocket Launch Rumble at Canaveral (felix.blume)](https://freesound.org/people/felix.blume/sounds/613855/), filtre, vrai enregistrement. [NASA Artemis II launch (qubodup)](https://freesound.org/people/qubodup/sounds/849949/), filtre |
| `mirv_split` | [Double Whoosh (qubodup)](https://freesound.org/people/qubodup/sounds/60028/) | CC0 vérifiée, 1.4 s | Double souffle bref pour la séparation. Superposer un « clac » vanilla (`block.piston.extend` pitch 0.6) | [Basic Fire Whoosh 2 (LookIMadeAThing)](https://freesound.org/people/LookIMadeAThing/sounds/260555/), filtre |

**Pack de secours** : [Kenney Sci-Fi Sounds](https://kenney.nl/assets/sci-fi-sounds), CC0 vérifiée, 70 fichiers
(moteurs, espace). Utile pour les bips de sélection de puissance de la télécommande.

**Repli vanilla ou existant** si un son manque : `entity.warden.sonic_boom` (tir de canon),
`entity.generic.explode` + `nuke_blast`, `block.end_portal.spawn` (portail), `block.respawn_anchor.deplete`
(effondrement), `entity.firework_rocket.launch` / `missile_launch` (lancements), `orbital_charge` / `orbital_beam`
(rayon), `item.trident.thunder` (impact plasma).

**Intégration audio**
- Conversion : `ffmpeg -i in.wav -ac 1 -ar 44100 -c:a libvorbis -q:a 5 out.ogg`. Le **mono est obligatoire** : un OGG
  stéréo n'est pas spatialisé ni atténué par Minecraft.
- `sounds.json` : `"stream": true` pour les sons de plus de 10 s environ (hum, beam, meteor_entry, launch).
  `"attenuation_distance": 96-160` pour les gros événements (déjà utilisé : `big_explosion` à 96).
- Au-delà de la portée d'atténuation, rejouer le son côté client à la position du joueur, volume réduit, avec un retard
  de `distance / 17` ticks (même logique que `util.FarEffects` et le message visuel s2c).
- Couper silences et clics. Normaliser autour de -1 dBFS. Boucles : point de boucle sur un passage à zéro, avec un
  fondu enchaîné de 50-100 ms.
