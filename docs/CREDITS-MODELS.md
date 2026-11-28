# SkyForce V5 — crédits et notes des modèles 3D (rôle modeler-3d)

## Crédits

| Modèle | Fichier | Source | Licence |
|---|---|---|---|
| Vaisseau-mère alien | `assets/skyforce/objects/mothership.bbmodel` | Création originale SkyForce (code : `tools/blender/specs/space_v5.py`) | Celle du mod |
| Roche de lune (météore) | `assets/skyforce/objects/meteor_rock.bbmodel` | Création originale : forme générée par bruit + voxels, aucun scan | Celle du mod |
| Missile de croisière | `assets/skyforce/objects/cruise_missile.bbmodel` | Création originale | Celle du mod |
| ICBM MIRV | `assets/skyforce/objects/mirv_missile.bbmodel` | Création originale | Celle du mod |
| Ogive de rentrée | `assets/skyforce/objects/mirv_warhead.bbmodel` | Création originale | Celle du mod |
| Station du canon de Jupiter | `assets/skyforce/objects/jupiter_station.bbmodel` | Création originale | Celle du mod |

Les textures (`assets/skyforce/textures/entity/<id>.png`, aussi intégrées dans chaque `.bbmodel`) sont peintes
par le code (`tools/blender/space_v5_paint.py` + `tools/textures/materials.py`). Aucune image externe.

**Aucun fichier tiers n'a été téléchargé pour la V5 (2026-11-28).** Aucun modèle, aucune texture, aucun scan.
Raisons :
- dans le Blender de Sayan, les bibliothèques du Blender MCP (Poly Haven, Poly Pizza, Sketchfab) sont désactivées
  (`get_addon_status` : `"polyhaven": "off"`, `"polypizza": "off"`, `"sketchfab": "off"`) ;
- une forme cubique Minecraft se construit mieux directement en cubes qu'en convertissant un maillage low-poly ;
- tout reste sous la licence du mod, sans attribution à suivre.

Les candidats CC0 listés dans `docs/V5-RESEARCH.md` (section c) **n'ont pas été utilisés**. Si on veut en reprendre
un plus tard, la règle reste : CC0 seulement, licence relue sur la page de l'asset le jour du téléchargement, et
une ligne dans le tableau ci-dessus (titre, auteur, URL, licence, date, modifications).

## Reconstruire

```
python tools/blender/build_v5.py            # peint, construit dans Blender, exporte, rend les aperçus, planche
python tools/blender/build_v5.py meteor_rock
powershell -File tools/validate/validate.ps1 # parseur réel d'Immersive Aircraft ("ALL MODELS OK")
python tools/blender/check_uv_v5.py         # UV des 6 modèles V5 (gère les éléments tournés)
```
Il faut Python 3 avec Pillow + numpy et Blender 5.x (`$env:BLENDER` pour changer le chemin).
Sorties : `.bbmodel`, `textures/entity/<id>.png`, `tools/blender/blend/<id>.blend`, `docs/previews/<id>_*.png`,
`docs/previews/contact_sheet_v5.png`.

`check_uv.py` (V1-V4) suppose qu'aucun élément n'est tourné. Il signale donc à tort les maillages tournés de la V5.
`check_uv_v5.py` applique la même rotation qu'IA avant de comparer.

## Notes pour les modules (unités : px du modèle, 16 px = 1 bloc ; +X gauche, +Y haut, +Z nez)

Tous les modèles sont centrés sur l'origine, à l'échelle 1 (`Model.scale` = 1). Les pièces lumineuses sont dans un
groupe racine `glow` (convention V4). Il est conseillé de les dessiner pleine lumière et sans ombrage directionnel.

| Modèle | Taille (px) | Échelle de rendu conseillée | Groupes racine (pivot en blocs) |
|---|---|---|---|
| `mothership` | 172 × 64 × 182 | ×7 (≈ 75 × 28 × 80 blocs) ; ×6 à ×9 restent dans 60-100 | `hull`, `glow`, `doors` (`door_px` 1.375,-0.9375,0 ; `door_nx` -1.375,-0.9375,0 ; `door_pz` 0,-0.9375,1.375 ; `door_nz` 0,-0.9375,-1.375), `rings` (0,-1.375,0) |
| `meteor_rock` | 48 × 40 × 60 | ×5 (≈ 15 × 12 × 19 blocs) ; ×8 pour ≈ 30 blocs | `rock` |
| `cruise_missile` | 42 × 17 × 72 | ×1 (4,5 blocs de long) | `missile`, `wings` (`wing_l` 0.156,0.031,0.125 ; `wing_r` -0.156,0.031,0.125), `booster` (0,0,-1.625), `glow` |
| `mirv_missile` | 34 × 34 × 105 | ×1 (6,6 blocs, corps 1,25 bloc) | `stage1` (0,0,-0.5), `stage2` (0,0,-0.1875), `bus` (0,0,1.5625), `fairing_l` (0.5375,0,1.5625), `fairing_r` (-0.5375,0,1.5625), `glow` |
| `mirv_warhead` | 11 × 10 × 25 | ×1 (1,6 bloc) | `warhead`, `glow` |
| `jupiter_station` | 196 × 95 × 135 | libre (accessoire de cinématique) | `station`, `glow` |

- **Vaisseau-mère** : soucoupe octogonale en étages (ventre en gradins, bande de rebord, coque haute, dôme de
  commandement, flèche) et proue en coin vers +Z. Sous le ventre : cœur lumineux (vert), 4 pétales d'iris ouverts
  (faces intérieures à circuits verts), 4 pointes de focalisation, 2 anneaux de charge octogonaux, anneaux lumineux
  au ras du ventre et du rebord, points lumineux peints. À l'arrière : 2 nacelles moteur (lueur violette), dérives,
  lames en flèche. Axe du rayon : x = z = 0 ; point de focalisation (0, -31, 0) px, soit 13,6 blocs sous l'origine à
  ×7. Les pétales sont **ouverts** dans le modèle. Pour les fermer, tourner `door_px` / `door_nx` autour de Z et
  `door_pz` / `door_nz` autour de X, sur leur charnière (pivot du groupe). `rings` tourne autour de Y.
  143 éléments (81 cubes + 62 maillages), texture 1024 × 512.
- **Roche** : masse voxel (cellules de 4 px fusionnées, faces cachées retirées), une face de fracture plane,
  6 cratères creusés et peints, 5 éclats inclinés à demi enfoncés. Veines de magma peintes surtout sur l'avant (+Z =
  sens du vol) et calotte avant carbonisée. 83 cubes, texture 256 × 256.
- **Missile de croisière** : fenêtre de caméra sous le nez, centre (0, -2.9, 23.5) px ; pointe du nez z = +29 px.
  Prise d'air ventrale, ailes **déployées** (pour les replier, tourner `wing_l` / `wing_r` autour de Y), empennage en
  X, booster arrière avec bande de danger (groupe `booster`, à masquer après la combustion), lueur de tuyère dans
  `glow`.
- **ICBM** : 3 étages, damier noir/blanc, 4 ailerons, 4 tuyères (lueurs dans `glow`), coiffe coupée en deux moitiés
  (`fairing_l`/`fairing_r`, à ouvrir en tournant autour de Z sur leur pivot), bus doré dessous. Nez z = +48,5 px.
- **Ogive** : cône de rentrée carbonisé, bronze vers le nez, pointe chaude (`glow`). Nez z = +11,8 px.
- **Station** : moyeu, long canon le long de +Z avec 5 bobines d'accélération bleues et bouche plasma (`glow`, à
  faire pulser pendant la charge), anneau d'habitat octogonal, ailes solaires, radiateurs, condensateurs dorés,
  antenne + balise. Bouche du canon z = +82,6 px.
