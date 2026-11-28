# SkyForce V3 — retours de Sayan (contrat partagé, s'ajoute à V1/V2)

Sayan a joué la V1. Ses retours : « répare l'avion » (contrôles bizarres, dur à décoller, se casse trop vite, bugs
d'affichage), « on doit juste utiliser le clavier », « améliore le truc à missile », « on est un peu trop grand »
(le joueur paraît énorme sur l'avion) → intérieur de cockpit, mini-cartes, télécommandes pour lancer des missiles,
un hélico de combat, « améliore un peu tout ». Ne rien supprimer.
Lire aussi : docs/V1-CONTRACT.md, docs/V2-CONTRACT.md, docs/ia-api/ADDON-GUIDE.md, docs/TEST-FINDINGS-V1.md,
docs/reports/*.md (bugs déjà corrigés : ne pas les réintroduire), docs/INTEGRATION-TODO.md.

## 0. Échelle (« on est trop grand »)
Facteur S appliqué à TOUT (modèles, sièges, points d'emport, pivots, tuyères, hauteurs de train, boîtes, traînées,
constantes de code liées à la géométrie) : **S = 1.5** pour faucon, gerfaut, marteau, corbeau, rhino, hydre, taureau ;
**S = 1.25** pour mule. Les modèles d'armes montées (jet_gun, missile_pod, bomb_rack, flare_launcher, rocket_pod,
heavy_gun, cluster_bomb_rack, orbital_beacon_rack) ×1.5, projectiles ×1.25. Toutes les coordonnées des contrats V1/V2
sont donc à multiplier par S. Le Frelon (nouveau) est conçu directement à la bonne taille.
Boîtes de collision `EntityType.sized` déjà augmentées (×1.2) par l'intégrateur.

## 1. Cockpit (« on est trop grand ») — jets et hélico
- Le joueur doit paraître ASSIS DANS le cockpit : seulement la tête et le haut des épaules dépassent sous la verrière.
  Repères joueur assis (position passager JSON = `seat`) : œil ≈ seat.y + 1.27, haut de tête ≈ seat.y + 1.45,
  épaules ≈ seat.y + 0.9 (valeurs vanilla : riding offset −0.35, eye 1.62 ; à vérifier en jeu).
- Intérieur modélisé (groupe `cockpit`) : siège, manche, tableau de bord avec écrans/cadrans pixel, consoles latérales,
  sous le niveau des yeux (vue avant dégagée en 1re personne). Verrière en éléments nommés `glass_*`, rendus translucides
  par le renderer (entityTranslucent) ; montants de verrière fins.

## 2. Contrôles 100 % clavier (tous les véhicules) — classe partagée `client/SkyKeys` (intégrateur, déjà écrite)
| Touche (défaut) | Avions | Hélico | Tanks |
|---|---|---|---|
| Z / S (mouvement vanilla) | piquer / cabrer | incliner avant / arrière | avancer / reculer |
| Q / D | virage coordonné (roulis + lacet) | lacet | tourner |
| Espace / Maj | gaz + / − | monter / descendre | — |
| **F** `SkyKeys.FIRE_PRIMARY` | canon / heavy_gun | canon de nez | canon principal |
| **C** `SkyKeys.FIRE_SECONDARY` | arme secondaire choisie | idem | mitrailleuse / missiles sol-air / (Taureau : zoom maintenu) |
| **X** `SkyKeys.NEXT_WEAPON` | changer d'arme secondaire | idem | (Hydre : canons ↔ missiles si utile) |
| **G** `SkyKeys.FLARES` | leurres | leurres | — |
| **H** `SkyKeys.CYCLE_TARGET` | cible suivante | idem | idem (Hydre) |
| **Ctrl gauche** `SkyKeys.AFTERBURNER` | postcombustion | — | — |
| **M** `SkyKeys.MINIMAP` | mini-carte petite/grande/cachée | idem | idem |
| **V** `SkyKeys.CONTROL_MODE` | mode souris arcade OPTIONNEL (défaut = clavier) | — | — |
| R (IA) | descendre | descendre | descendre |
| Souris | regarder autour (caméra libre) | idem | la tourelle suit le regard |
- Les clics souris NE TIRENT PLUS ; ils restent annulés à bord (pas de bloc cassé / posé, pas de swing).
- Chaque module SUPPRIME ses anciennes KeyMapping (weapon : next_weapon/flares ; jet : control_mode) et lit `SkyKeys`.
  Ne jamais enregistrer une autre KeyMapping portant un nom `key.skyforce.*` déjà utilisé.
- `SkyKeys.ridingSkyforce()` dit si le joueur local est à bord d'un véhicule skyforce. La touche vanilla F (échange de
  main) est déjà neutralisée à bord par SkyKeys.VanillaGuard.

## 3. Réparer l'avion (module jet) — les 4 jets
- Décollage : ≤ 25 blocs de roulage à plein gaz (Marteau ≤ 18), décollage ~0.9 b/t, accélération au sol franche.
- Contrôles clavier doux et prévisibles : taux de tangage/roulis progressifs (pas d'à-coups), **remise à plat automatique
  des ailes** sans Q/D, virage coordonné (l'inclinaison fait tourner le nez), pas de départ « tout seul » ; le mode souris
  reste disponible avec V mais n'est plus le défaut.
- Solidité : atterrir, rouler, toucher le sol à faible vitesse verticale (< 0.6 b/t) avec le train sorti = 0 dégât ;
  dégâts de collision ×0.25 avec un seuil (petits chocs ignorés), durabilité ×2. Un vrai crash reste dangereux.
- Affichage : plus aucun texte brut (`hud.skyforce...`) ; pièces qui ne flottent pas après mise à l'échelle ; verrière
  translucide ; HUD lisible et compact.

## 4. Missiles améliorés (module weapon)
Cône de verrouillage 20°, portée 220, verrouillage en 15 ticks (furtif ×2), touche H pour changer de cible, flèche HUD
vers la cible hors écran, missile 5 b/t + navigation proportionnelle (N≈3, virage max 8°/tick), fusée de proximité
3 blocs ; HUD LOCK plus visible. Faire aussi le correctif « seek continu » de docs/INTEGRATION-TODO.md (section V2) s'il
n'est pas déjà complet.

## 5. Télécommandes (module weapon)
- `missile_remote` (« Télécommande de missile guidé ») : clic droit → lance un `TvMissileEntity` depuis le joueur ; la
  caméra passe sur le missile (client : setCameraEntity), on le pilote au clavier (Z/S tangage, Q/D lacet, Espace boost),
  F ou clic droit = faire exploser, Maj = quitter la caméra (le missile continue tout droit). 15 s max. HUD caméra
  (réticule, distance, altitude, temps). Le serveur fait autorité : entrées envoyées par un message c2s validé (expéditeur
  = propriétaire du missile, limité en fréquence). Coût : 1 munition `skyforce:missile` (créatif gratuit), recharge 5 s,
  durabilité −1.
- `strike_remote` (« Télécommande de frappe de missiles ») : clic droit sur un bloc (≤ 300 blocs) → marqueur laser
  rouge, puis après 3 s une salve de 6 missiles tombe du ciel (y + 80) sur la zone (dispersion 6 blocs), explosions
  `SkyExplosions` avec le joueur comme source (protections/PvP respectés). Recharge 30 s, durabilité −1.

## 6. Mini-carte (nouveau module `hud`, package `com.craftostudio.skyforce.hud`)
Overlay client affiché à bord de tout véhicule skyforce, coin haut-droit, M : petite (96 px, rayon 64 blocs) / grande
(160 px, rayon 128) / cachée. Terrain vu de dessus avec les couleurs de carte des blocs (heightmap WORLD_SURFACE +
`getMapColor`), ombrage par différence de hauteur, mis à jour progressivement (quelques lignes par tick, DynamicTexture)
pour rester léger. Tourne avec le cap du véhicule (repère N). Marqueurs : soi (flèche), joueurs (blanc), mobs hostiles
(rouge), passifs (vert), véhicules IA/skyforce (jaune), cible verrouillée (cercle rouge si le module weapon expose
l'id). Altitude affichée sous la carte. Libellés traduisibles.

## 7. Hélico de combat « Frelon » (nouveau module `heli`, package `com.craftostudio.skyforce.heli`)
Base IA `Rotorcraft` (étudier QuadrocopterEntity/GyrodyneEntity). Clavier : Espace monte, Maj descend, Z/S incliner
avant/arrière (avancer/reculer, max ~1.6 b/t), Q/D lacet ; stabilisation automatique (vol stationnaire qui tient à peu
près l'altitude sans entrée) ; démarrage du rotor progressif ; son `skyforce:heli_rotor` (boucle, pitch selon la puissance).
2 places en tandem : tireur devant-bas (0, 0.9, 2.2) et pilote derrière-haut (0, 1.3, 0.8) — passagerPositions[0] =
pilote. Armes (JSON) : canon de nez (FRONT 0, 0.7, 3.6), roquettes (FRONT ±1.7, 1.1, 0.4), missiles (FRONT ±2.3, 1.1,
0.4), leurres (DROP 0, 1.2, −3.0) — chaque slot arme avec FRONT/ROTATING/DROP non vides. Durabilité 3, carburant.
Modèle `frelon` (~10 long, rotor ~10 de diamètre, ~3.5 de haut) : groupes `body`, `cockpit`, `glass_*`, `rotor`
(pivot (0, 3.3, 0.2), tourne autour de Y), `tail_rotor` (pivot (0.35, 2.4, −6.2), tourne autour de X), `chin_gun`
(pivot (0, 0.9, 3.4)), `skids`. HUD hélico (altitude sol, vitesse verticale, cap, puissance rotor).

## 8. Propriété des fichiers (V3)
| Module | Fichiers |
|---|---|
| intégrateur | registres, `client/SkyKeys`, config, util, build, sounds(.json), tools/test/** |
| jet | `jet/**`, `data/skyforce/aircraft/{faucon,gerfaut,marteau,corbeau}.json` |
| heli | `heli/**`, `data/skyforce/aircraft/frelon.json` |
| ground | `ground/**`, `data/skyforce/aircraft/{rhino,mule,hydre,taureau}.json` |
| weapon | `weapon/**` (télécommandes, missile TV, saisie F/C/X/G/H, HUD armes) |
| hud | `hud/**` (mini-carte) |
| assets | `tools/**` (sauf tools/test), `assets/skyforce/objects/**`, `assets/skyforce/textures/**` (sauf effect/) |
| data | lang, item models, recipes, tags, advancements, `docs/RECIPES.md`, `docs/CONTROLES.md` (guide joueur en français) |
Nouveaux objets de registre déjà déclarés : entités `frelon` (heli.FrelonEntity), `tv_missile` (weapon.TvMissileEntity) ;
items `frelon`, `missile_remote` (weapon.MissileRemoteItem), `strike_remote` (weapon.StrikeRemoteItem) ; son `heli_rotor`.
