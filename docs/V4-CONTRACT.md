# SkyForce V4 — retours de Sayan (contrat partagé, s'ajoute à V1/V2/V3)

Sayan a joué la V3 (0.3.0). Ses demandes, mot pour mot résumées :
1. « Plus stylé, avec des scènes » : **frappe aérienne cinématique** activable dans les paramètres — on voit l'avion arriver
   (caméra à côté de l'avion), la bombe qui se lâche, la chute, l'impact.
2. **Bombe nucléaire** + **12 bombes différentes, puissantes**.
3. **Looping impossible** → l'autoriser.
4. **1re personne : quand on descend, l'image saccade « comme si je me téléportais »**.
5. **Frappe orbitale** : avec les animations activées (paramètres), celui qui la lance voit une cinématique : zoom sur
   Jupiter, un anneau se forme, tourne, tourne, tourne, puis s'envoie, et là l'énorme explosion. Sur sa capture il n'y a
   pas eu d'animation du tout (seulement le cratère) → les effets doivent se voir même de loin.
6. **Régler la puissance** de la frappe orbitale **en sneak** (accroupi).
7. Sons : NE PAS en générer d'autres (ElevenLabs) ; utiliser ceux du dossier sounds/ ou des sons vanilla.
8. « Règle à peu près tous ces problèmes » : traçantes du canon invisibles, caméra 3e personne des tanks qui se colle à la
   coque en regardant en l'air, petits points de robustesse armes (docs/reports/v3-16.md minors).

Lire : docs/V3-CONTRACT.md, V2, V1, docs/ia-api/ADDON-GUIDE.md, docs/TEST-FINDINGS-V1.md, docs/reports/*.md (bugs déjà
corrigés à ne pas réintroduire), docs/INTEGRATION-TODO.md (sécurité : propriétaire, protections, PvP pour tout ce qui
détruit/blesse).

## 0. Déjà fourni par l'intégrateur (ne pas modifier, utiliser)
- Registres : entités `heavy_bomb` (bombs.HeavyBombEntity, avec `static drop(ServerLevel, Vec3 pos, Vec3 vel, BombType,
  @Nullable ServerPlayer owner)`), `bomb_effect` (bombs.BombEffectEntity), `strike_plane` (strike.StrikePlaneEntity) ;
  items : les 12 bombes `SkyItems.BOMBS.get(BombType)` (classe bombs.BombItem, `getBombType()`), `airstrike_remote`
  (strike.AirstrikeRemoteItem).
- `bombs.BombType` : NUKE (nuke_bomb), NAPALM, THERMOBARIC, BUNKER_BUSTER, TITAN, EMP, SINGULARITY, CRYO, TESLA, SEISMIC,
  SMOKE, SHRAPNEL (ids = ids d'items). Le module bombs peut AJOUTER des champs/méthodes à l'enum mais ne doit ni renommer
  ni réordonner les constantes.
- `config.SkyClientConfig` (CLIENT) : `CINEMATIC_ORBITAL`, `CINEMATIC_AIRSTRIKE`, `SCREEN_SHAKE`.
  `config.SkyConfig` (SERVER) : `NUKE_RADIUS` (40), `NUKE_BREAK_BLOCKS`, `NUKE_RADIATION` + existants.
- Sons (SkySounds) : `NUKE_BLAST, NAPALM_BURN, THERMOBARIC_BLAST, EMP_BURST, SINGULARITY_HUM, CRYO_FREEZE, QUAKE_RUMBLE,
  SMOKE_HISS, JET_FLYBY` + tous les anciens (big_explosion, bomb_whistle, orbital_*...) + vanilla (tonnerre, verre, feu).
- `util.FarEffects` (particules forcées / sons à portée fixe pour les spectateurs lointains) et `util.SkyExplosions`.

## 1. Vol (module flight = jet + heli)
- **Loopings** : supprimer la limite de tangage (PITCH_LIMIT 80) ; l'avion doit pouvoir faire un looping complet et des
  tonneaux au clavier sans bug d'angle (attention au wrap du pitch au-delà de ±90°, au calcul du cap, à la remise à plat
  auto qui ne doit pas se battre avec un looping, au HUD).
- **Caméra cockpit fluide** : la cause probable des saccades est que la vue suit l'avion en modifiant la rotation du joueur
  dans `positionRider` à 20 Hz (JetEntity ~l.387) avec un clamp ±90°. Faire une caméra par image : orientation de l'avion
  interpolée avec partialTick (yaw/pitch/roll) + regard libre de la souris, appliquée dans
  `ViewportEvent.ComputeCameraAngles` (client) ; plus de modification de la rotation du joueur pour la caméra. Doit marcher
  en 1re et 3e personne, pendant un looping (pitch > 90°), sur les 4 jets ET le Frelon. Vérifier aussi l'interpolation de
  position (lerp) du véhicule piloté : pas de saut en descente.

## 2. Bombes (module bombs)
12 bombes, chacune = item `BombItem` (munition) + `HeavyBombEntity` (chute, sifflement, nez qui suit la vitesse) + effet à
l'impact (souvent une `BombEffectEntity` synchronisée qui dure quelques secondes). Toutes respectent : propriétaire,
protections (ExplosionEvent / BreakEvent avec FakePlayer, comme l'orbital), PvP, config, budget de blocs par tick (jamais
de gros scan en un tick), effets visibles de loin (FarEffects / paquets).
| type | effet attendu |
|---|---|
| NUKE (bombe nucléaire) | flash blanc, boule de feu, **champignon atomique** (rendu animé qui monte), onde de choc au sol, rayon `NUKE_RADIUS`, destruction sphérique budgétée, tue tout, zone radioactive (poison/wither léger) si `NUKE_RADIATION`, son `nuke_blast` |
| NAPALM | nappe de feu qui s'étale (~12 blocs), brûle 10 s, fumée noire |
| THERMOBARIC | nuage de vapeur 1 s puis énorme explosion de pression (dégâts même derrière les murs fins) |
| BUNKER_BUSTER | traverse 8-12 blocs avant d'exploser en profondeur |
| TITAN (style MOAB) | très large souffle (rayon ~16), cratère peu profond mais très large |
| EMP | onde bleue : coupe les moteurs des véhicules (IA/skyforce) et désactive leurs armes 10 s, aveugle les HUD ennemis |
| SINGULARITY | trou noir : aspire entités et blocs non solides/arrachés 5 s puis implosion |
| CRYO | gèle la zone : glace/neige, eau → glace, entités ralenties + givrées |
| TESLA | orage : éclairs répétés sur la zone pendant 5 s |
| SEISMIC | séisme : secousse caméra, sol qui se fissure (blocs qui tombent), dégâts |
| SMOKE | grand écran de fumée 20 s (bloque le verrouillage des missiles à l'intérieur) |
| SHRAPNEL | éclats : pas de dégâts aux blocs, gros dégâts aux entités dans un grand rayon |
- **Rack de bombes** (`weapon/BombRack.java`, `weapon/client/WeaponHud.java` : propriété du module bombs pour V4) : le
  `bomb_rack` largue le TYPE DE BOMBE CHOISI parmi les munitions présentes dans l'inventaire (bombe normale + les 12) ;
  X = groupe d'arme secondaire suivant (inchangé) ; **N (`SkyKeys.NEXT_BOMB`, déjà déclarée) ou la molette quand le groupe
  bombes est sélectionné = type de bombe suivant** ; le HUD affiche le type de bombe et le nombre restant.
  NB : l'inventaire du véhicule n'est pas synchronisé au client au-delà des slots d'armes → envoyer la liste des types
  disponibles + quantités au pilote par un petit paquet s2c (comme les munitions du Rhino).
- Modèles : `bomb_projectile` existe ; le module assets livre `<id>_projectile` pour chaque type (nuke plus grosse).
  Renderer : modèle `skyforce:<id>_projectile`, repli sur `bomb_projectile` si absent.

## 3. Cinématiques (module cinema = strike + orbital + écran de paramètres)
- **Cadre commun** : petite caméra cinématique client (séquence de plans avec interpolation douce, fondu au noir court,
  barres cinéma, « Maj pour passer »), qui rend la main au joueur à la fin ; le joueur reste en sécurité/immobile pendant
  la scène (pas de dégâts pris injustement : si on lui fait mal, la scène s'arrête).
- **Frappe aérienne** (`airstrike_remote`) : clic droit sur un bloc (portée comme la frappe de missiles) → un
  `StrikePlaneEntity` (modèle du Corbeau pour les grosses bombes / Faucon sinon, rendu avec le renderer des jets ou un
  rendu dédié) arrive de loin à ~60 blocs d'altitude, passe au-dessus de la cible, lâche la bombe CHOISIE, repart et
  disparaît. Choix de la bombe : la télécommande utilise les bombes de l'inventaire du joueur ; **sneak + clic droit** (ou
  sneak + molette) = type suivant. Son `jet_flyby`. Si `CINEMATIC_AIRSTRIKE` : plans « avion qui arrive vu de côté »,
  « largage en gros plan qui suit la bombe », « impact vu de loin ».
- **Frappe orbitale** (module orbital) :
  - **Puissance réglable en sneak** : sneak + molette (ou sneak + clic droit) change le niveau 1 à 5 (rayon/durée/dégâts
    proportionnels, max = config) ; affiché en actionbar et dans l'info-bulle.
  - **Visible de loin** : les effets (anneaux, rayon, dôme) doivent s'afficher même si la frappe est au-delà de la distance
    de suivi des entités (envoyer un paquet de visuel à tous les joueurs dans ~512 blocs et rendre côté client sans
    dépendre de l'entité).
  - **Cinématique** (`CINEMATIC_ORBITAL`, pour le tireur) : plan 1 zoom dans l'espace sur une grosse **planète type
    Jupiter** (bandes orange/beige, grande tache) avec le satellite ; plan 2 un **anneau se forme autour du satellite et
    tourne, tourne, tourne** de plus en plus vite ; plan 3 il **tire** (rayon qui part vers le bas) ; plan 4 vue du sol
    sur l'impact : **énorme explosion** (dôme). Textures générées par code dans `textures/effect/cinema/**`.
- **Écran de paramètres** : bouton « Config » dans la liste des mods (ConfigScreenHandler.ConfigScreenFactory) avec les
  options de `SkyClientConfig` (on/off), libellés traduisibles.

## 4. Polish (module polish = weapon sauf BombRack/WeaponHud, + ground)
Traçantes du canon des jets bien visibles (rendu de traçante lumineuse ou particules), caméra 3e personne des tanks qui ne
se colle plus à la coque quand on lève la vue (pivot de caméra plus haut / distance adaptée), minors de
docs/reports/v3-16.md (détonation du missile TV fiable, ligne de vue sans charger de chunks, portée de verrouillage
cohérente avec la distance de suivi).

## 5. Propriété des fichiers (V4)
| Module | Fichiers |
|---|---|
| intégrateur | registres, config/*, client/SkyKeys, util/*, build, sounds(.json), tools/test/** |
| flight | `jet/**`, `heli/**`, `data/skyforce/aircraft/{faucon,gerfaut,marteau,corbeau,frelon}.json` |
| bombs | `bombs/**`, `weapon/BombRack.java`, `weapon/client/WeaponHud.java`, `assets/skyforce/textures/effect/bombs/**` |
| cinema | `cinema/**` (nouveau), `strike/**`, `orbital/**`, `assets/skyforce/textures/effect/**` sauf `bombs/` |
| polish | `weapon/**` sauf BombRack.java et client/WeaponHud.java, `ground/**`, ground JSONs |
| assets | `tools/**` (sauf tools/test), `assets/skyforce/objects/**`, `textures/entity/**`, `textures/item/**` |
| data | lang, item models, recipes, tags, advancements, `docs/RECIPES.md`, `docs/CONTROLES.md` |
