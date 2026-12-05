# V9 tank — char lourd « Bison »

## Fait
- **Entité** `skyforce:bison` (`BisonEntity extends RhinoEntity`) : mêmes commandes et même HUD que le Rhino.
  - Blindage : 60 % seulement de chaque coup passe (`hurt`), durabilité 10 (Rhino 6), résistance au feu 0.7.
  - Plus lent : `engineSpeed` 0.036 (Rhino 0.05), `yawSpeed` 1.8 (2.5), accélération 0.35 (0.5), masse 12, tourelle 4.5°/tick (6).
  - Canon (`BisonCannon`) : dégâts directs 24 (Rhino 15), explosion x1.5 de `SkyConfig.SHELL_POWER`, obus plus rapide (3.2),
    rechargement 80 ticks (Rhino 60), même munition `tank_shell`. L'explosion passe par `SkyExplosions` comme l'obus du Rhino.
  - Mitrailleuse coaxiale : `CoaxGun` du Rhino (poudre à canon).
  - Chenilles animées : groupes `track_0..3` (rendu partagé `TurretVehicleRenderer`).
  - Fumée d'échappement : 2 pots arrière, fumée côté client quand le moteur tourne, plus dense à plein régime.
  - Son du canon : `tank_cannon` existant, pitch 0.7-0.8 (plus grave). Aucun son ajouté.
- **Modèle** cubique 155 éléments (`objects/bison.bbmodel`) : tourelle plate et anguleuse, nez en coin, joues inclinées,
  nuque longue, 5 plaques de jupe par côté, canon long avec manchon et frein de bouche, 6 galets.
- **Texture** `textures/entity/bison.png` (peinture V6, schéma woodland) et icône `textures/item/bison.png`.
- **Item** `skyforce:bison` (onglet créatif : automatique via `SkyItems.reg`), **recette** `recipes/bison.json`
  (5 plaques de blindage, distributeur, moteur, 2 chenilles, bloc de fer), ajoutée à l'avancement des recettes.

## Fichiers
Nouveaux : `ground/BisonEntity.java`, `ground/BisonCannon.java`, `ground/client/BisonRenderer.java`,
`data/skyforce/aircraft/bison.json`, `data/skyforce/recipes/bison.json`, `assets/skyforce/models/item/bison.json`,
`assets/skyforce/objects/bison.bbmodel`, `assets/skyforce/textures/{entity,item}/bison.png`,
`tools/blender/specs/bison.py`, `tools/blender/build_bison.py`, `tools/blender/blend/bison.blend`, `docs/previews/bison_*.png`.

Modifiés (petit) : `ground/RhinoEntity.java` (3 méthodes surchargeables : `createCannon`, `reloadTicks`, `barrelLength`),
`ground/client/TurretHud.java` (utilise `tank.reloadTicks()`), `ground/client/GroundClientSetup.java` (renderer),
`registry/SkyEntities.java`, `registry/SkyItems.java` (1 entrée chacun, après TAUREAU),
`advancements/recipes/skyforce.json` (1 ligne après taureau).

Reconstruire le modèle : `python tools/blender/build_bison.py` (peinture + Blender), `--paint-only` pour la texture seule.

## Clés de langue
```json
{
  "item.skyforce.bison": ["Char lourd Bison", "Bison Heavy Tank"],
  "entity.skyforce.bison": ["Char lourd Bison", "Bison Heavy Tank"]
}
```
Le HUD réutilise les clés `hud.skyforce.rhino.*` existantes.

## Tester en jeu
- `/give @s skyforce:bison` puis clic droit au sol, ou `/summon skyforce:bison`.
- `/give @s skyforce:tank_shell 32`, `/give @s minecraft:gunpowder 16`, charbon dans la chaudière ; mettre obus et poudre dans l'inventaire du char.
- Touches du Rhino : canon (F), mitrailleuse (C), tourelle à la souris.
- À vérifier : chenilles qui défilent, fumée aux 2 pots arrière, recul du canon, anneau de rechargement plus lent (4 s),
  cratère plus gros que le Rhino, le char encaisse plus de coups.

## Non vérifié
- Rien n'a été lancé en jeu : seule la compilation (`compileJava processResources`) est passée.
- Position du siège (y 2.15), boîtes de collision et point de fumée : calculés depuis le modèle, pas vus en jeu.
- Équilibrage (blindage 0.6, dégâts 24, explosion x1.5) : valeurs de départ.
- Obus lourd : sous-classe serveur du type `tank_shell` ; un obus sauvegardé en vol redevient un obus normal (durée de vie 10 s).
- Pas de scénario `tools/test/scenarios` ajouté. `graphify update .` non lancé (évite les conflits de fusion sur `graphify-out`).
- `registry/SkyEntities.java`, `SkyItems.java` et `advancements/recipes/skyforce.json` sont partagés avec le domaine air : conflit de fusion possible.
