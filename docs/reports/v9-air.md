# V9 air — Harfang et Albatros

## Fait
- **Harfang** (`skyforce:harfang`) : chasseur furtif bi-réacteur, dérives inclinées, soutes fermées (portes de soute
  ventrales et d'épaule modélisées). `Stealthy` (verrouillage 2x plus long), le plus maniable de la flotte
  (roulis 8°/tick, lacet 4.2, tangage 4.6), postcombustion, blindage 5. 5 emplacements d'arme : n°1 canon de nez,
  n°2 à 5 dans le fuselage (missiles en soute, rien ne dépasse).
- **Albatros** (`skyforce:albatros`) : cargo quadri-turbopropulseur à aile haute. Lent et lourd (~1,6 b/t en palier,
  plafond 3 b/t, décrochage 0,6 b/t, blindage 12). 1 pilote + 7 passagers, soute 54 emplacements (9x6),
  4 hélices animées (groupes `prop_1..4`), rampe arrière qui s'abaisse quand l'avion est vide (groupe `canopy`),
  cabine creuse avec 8 sièges et 2 caisses. Pas d'arme : son unique emplacement d'arme n'accepte que le
  lance-leurres (touche G) ; tout autre objet est rejeté au sol par le serveur.
- Pour chacun : entité, modèle cubique + texture (pipeline `sfspec` → peinture → Blender → `.bbmodel`), icône,
  item, recette, onglet créatif (automatique via `SkyItems.ORDER`).

## Fichiers
- Nouveaux : `jet/HarfangEntity.java`, `jet/AlbatrosEntity.java`, `tools/blender/specs/v9_air.py`,
  `tools/blender/build_v9_air.py`, `tools/blender/blend/{harfang,albatros}.blend`,
  `assets/skyforce/objects/{harfang,albatros}.bbmodel`, `textures/entity/*.png`, `textures/item/*.png`,
  `models/item/*.json`, `data/skyforce/aircraft/{harfang,albatros}.json`, `data/skyforce/recipes/{harfang,albatros}.json`,
  `docs/previews/{harfang,albatros}_*.png`.
- Modifiés : `jet/client/JetRenderer.java` (hélices), `jet/client/JetClient.java` (2 renderers),
  `registry/SkyEntities.java`, `registry/SkyItems.java` (2 lignes chacun, noms de classe complets pour ne pas
  toucher aux imports : conflits de fusion limités).
- Régénérer les modèles : `python tools/blender/build_v9_air.py [harfang|albatros] [--paint-only]`.

## Clés de langue
```json
{
  "item.skyforce.harfang": ["Harfang (chasseur furtif)", "Harfang (stealth fighter)"],
  "entity.skyforce.harfang": ["Harfang", "Harfang"],
  "item.skyforce.albatros": ["Albatros (avion cargo)", "Albatros (cargo plane)"],
  "entity.skyforce.albatros": ["Albatros", "Albatros"]
}
```

## Recettes
- Harfang : `SRS / JHJ / SLS` — S panneau furtif, R radar, J réacteur, H coque IA, L train amélioré IA.
- Albatros : `PEP / HCH / LHL` — P hélice IA, E moteur IA, H coque IA, C coffre, L train amélioré IA.

## Tester en jeu
- `/give @s skyforce:harfang` et `/give @s skyforce:albatros`, poser au sol (clic droit), ou
  `/summon skyforce:harfang ~ ~1 ~`, `/summon skyforce:albatros ~ ~1 ~`.
- Harfang : monter, plein gaz, Ctrl gauche = postcombustion, Q/D roulis, flèches ; HUD affiche « FURTIF ».
  `/give @s skyforce:jet_gun`, `/give @s skyforce:missile_pod` dans l'inventaire de l'avion (touche d'inventaire IA).
- Albatros : la rampe est baissée à vide et se relève quand quelqu'un monte ; faire monter 8 joueurs/entités ;
  ouvrir l'inventaire (54 cases) ; `/give @s skyforce:flare_launcher` + `skyforce:flare_cartridge`, touche G ;
  mettre un `jet_gun` dans l'emplacement d'arme : il doit retomber au sol en moins d'une seconde.

## Non vérifié
- Rien n'a été lancé en jeu : compilation (`compileJava processResources`) et rendus Blender
  (`docs/previews/*`) seulement.
- Réglages de vol (vitesses, distance de décollage) estimés d'après les autres avions, non simulés.
- Écran d'inventaire de l'Albatros (grille 9x6 sous la rangée de slots) : hauteur calculée par IA, non vue à l'écran.
- Positions des 8 sièges et vue du pilote de l'Albatros (pare-brise) non vues en jeu ; pointe de rampe ouverte
  proche du sol (peut effleurer le terrain).
- Sens/vitesse de rotation des hélices (`engineRotation * 100`, comme les hélices d'IA) non vus en jeu.
- Armes en soute du Harfang : les modèles d'arme (échelle 1,5) peuvent dépasser un peu sous le ventre.
- Son de l'Albatros = boucle réacteur existante au pitch 0,55 (aucun son ajouté). Si un vrai son de turbopropulseur
  est voulu, chercher « turboprop loop » en CC0 sur freesound.org (filtre licence Creative Commons 0).
- Les 2 recettes ne sont pas ajoutées à `data/skyforce/advancements/recipes/skyforce.json` (fichier partagé) :
  ajouter `skyforce:harfang` et `skyforce:albatros` à la fusion pour le livre de recettes.
- `tools/validate/contract.txt` et `tools/textures_v6.py` (passe de détail V6) non étendus aux 2 modèles.
- `graphify update .` non lancé (graphify-out est suivi par git : conflits entre worktrees).
