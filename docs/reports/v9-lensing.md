# V9 lensing — trou de ver + trou noir

## Fait
1. **Vraie déformation de l'image** : `fx/client/LensFx` + shader `assets/skyforce/shaders/core/lens_distort.{json,vsh,fsh}`.
   Après les particules, l'image déjà rendue est copiée puis redessinée tordue autour de chaque centre projeté à l'écran
   (lentille en 1/r + ondulation d'air chaud), jusqu'à 4 lentilles par image. Le trou noir et le trou de ver poussent
   leur lentille avec `LensFx.add(centre, rayon, force)`. Active par défaut (`SkyClientConfig.DISTORTION`).
   Bascule silencieuse sur la version simulée (sprites actuels, inchangés) si : option coupée, pack de shaders actif
   (réflexion sur `net.irisshaders.iris.api.v0.IrisApi.isShaderPackInUse`, sans dépendance), graphismes « Fabuleux »,
   shader non chargé, ou toute exception pendant la passe (désactivée jusqu'au prochain rechargement des ressources).
   Pas de déformation si des blocs cachent le centre (lancer de rayon, 192 blocs max).
2. **Trou noir 3D** (`BlackHoleVisuals`) : le disque passe de 3 à 5 anneaux (orange dehors, blanc dedans, vitesses en
   r^-1.5, côté qui approche plus lumineux) et devient épais (3 couches empilées). Ombre sphérique, arches du disque
   arrière au-dessus et en dessous, anneau de photons : déjà présents (V8), conservés.
3. **Sons** (`BlackHoleEntity`, côté serveur, sons existants) : grondement grave en boucle (`quake_rumble` pitch 0.5),
   aspiration dont le volume et la hauteur montent avec la taille (`portal.ambient` vanilla + `smoke_hiss`), implosion
   renforcée (`generic.explode` pitch 0.4 + `quake_rumble` pitch 0.4, en plus de `black_hole_collapse`).
4. **Arrivée par le trou de ver** : `WormholeRenderer` pousse une lentille (force suivant l'ouverture), donc tout trou de
   ver (vaisseau-mère, aliens) a la déformation.

## Fichiers
- nouveau : `src/main/java/com/craftostudio/skyforce/fx/client/LensFx.java`
- nouveau : `src/main/resources/assets/skyforce/shaders/core/lens_distort.json`, `.vsh`, `.fsh`
- modifié : `space/wormhole/client/WormholeRenderer.java`, `space/blackhole/client/BlackHoleVisuals.java`,
  `space/blackhole/BlackHoleEntity.java`

## Clés de langue
Aucune nouvelle clé.
```json
{}
```

## Tester en jeu
- Trou noir : `/give @s skyforce:black_hole_remote`, clic droit vers le sol au loin. Regarder le décor se tordre autour
  de l'ombre, écouter le grondement, l'aspiration qui monte, puis l'implosion.
- Trou de ver : `/summon skyforce:wormhole ~ ~20 ~30` (ou déclencher une invasion alien).
- Bascule : couper « distortion » dans la config client `skyforce-client.toml`, ou passer en graphismes Fabuleux, ou
  activer un pack de shaders Oculus : l'effet simulé seul doit rester, sans écran noir.

## Non vérifié
- Rien n'a été lancé en jeu (interdit par le contrat) : seule la compilation `compileJava processResources` passe.
  Le shader GLSL n'est donc pas compilé par un pilote ; s'il échoue, le code retombe sur la version simulée.
- Réglage visuel (force 0.6 trou noir / 0.4 trou de ver, portée 5 rayons) et niveaux sonores à l'oreille.
- Les nuages et la pluie sont dessinés après la passe : ils ne sont pas tordus. La main du joueur non plus.
- Le trou de ver est lui-même légèrement tordu par sa lentille (il est dessiné avant la passe).
- Mode Fabuleux : pas de vraie déformation (version simulée).
- Plus de 4 lentilles visibles en même temps : les suivantes sont ignorées.
- Identifiants `skyforce:black_hole_remote` / `skyforce:wormhole` des commandes ci-dessus non revérifiés.
- `graphify update .` non lancé (pour ne pas créer de conflits de fusion entre worktrees).
