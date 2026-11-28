# SkyForce — crédits des sons

Les 12 sons V5 (`assets/skyforce/sounds/v5/*.ogg`) sont faits **uniquement** à partir de sons libres existants.
Aucun son V5 n'a été généré par une IA. Les sons V1-V4 (générés avant V5) sont listés dans `docs/sounds-elevenlabs.md`.

Toutes les sources ci-dessous sont sous **Creative Commons 0 (CC0 1.0, domaine public)** : usage commercial permis,
modification permise, attribution non obligatoire. On crédite quand même chaque auteur. La licence a été lue sur la
page de chaque son (lien `creativecommons.org/publicdomain/zero/1.0` affiché) le **2026-11-28**, jour du téléchargement.

Pour Freesound, le fichier utilisé est l'aperçu « HQ » public de la page (`cdn.freesound.org/previews/...-hq.ogg`).
Pour Kenney, c'est l'archive officielle `kenney_sci-fi-sounds.zip` (fichier `License.txt` inclus : CC0).

## Sources

| # | Son (titre exact) | Auteur | Lien | Licence | Utilisé dans |
|---|---|---|---|---|---|
| 1 | Ion Cannon | qubodup | https://freesound.org/people/qubodup/sounds/814049/ | CC0 1.0 | `jupiter_cannon_fire` |
| 2 | Plasma Cannon Blast | Qvantor | https://freesound.org/people/Qvantor/sounds/881259/ | CC0 1.0 | `jupiter_cannon_fire` |
| 3 | Space Explosion | qubodup | https://freesound.org/people/qubodup/sounds/814054/ | CC0 1.0 | `plasma_impact` |
| 4 | Comet, Asteroid or Rocket | IENBA | https://freesound.org/people/IENBA/sounds/698696/ | CC0 1.0 | `meteor_entry` |
| 5 | meteor flyby | humanoide9000 | https://freesound.org/people/humanoide9000/sounds/329029/ | CC0 1.0 | `meteor_entry` |
| 6 | Cinematic Trailer Hit Explosion CC0.mp3 | Wakerone | https://freesound.org/people/Wakerone/sounds/513110/ | CC0 1.0 | `meteor_impact` |
| 7 | World Ender Explosion | qubodup | https://freesound.org/people/qubodup/sounds/814057/ | CC0 1.0 | `meteor_impact` |
| 8 | Black hole.wav | vumseplutten1709 | https://freesound.org/people/vumseplutten1709/sounds/202877/ | CC0 1.0 | `black_hole_open` |
| 9 | Void of a Black Hole (fictional) | ericnorcross81 | https://freesound.org/people/ericnorcross81/sounds/568574/ | CC0 1.0 | `black_hole_open` |
| 10 | Fantasy Implosion | qubodup | https://freesound.org/people/qubodup/sounds/814047/ | CC0 1.0 | `black_hole_collapse` |
| 11 | Black Portal - Dark Dimension Rift | LilMati | https://freesound.org/people/LilMati/sounds/657653/ | CC0 1.0 | `portal_open` |
| 11b | Ghastly Presence - Haunted Horror Ambience (source de #11) | MATRIXXX_ | https://freesound.org/people/MATRIXXX_/sounds/657652/ | CC0 1.0 | (via #11) |
| 12 | Sci Fi portal | Bzourk | https://freesound.org/people/Bzourk/sounds/322059/ | CC0 1.0 | `portal_open` |
| 13 | Large energy beam 3 | LPHypeR | https://freesound.org/people/LPHypeR/sounds/651108/ | CC0 1.0 | `mothership_beam` |
| 14 | Rocket Launch Boost and Burning (Version B) | TheLittleCrow | https://freesound.org/people/TheLittleCrow/sounds/774270/ | CC0 1.0 | `cruise_boost` |
| 15 | Rocket Launch Boost and Burning (Version A) | TheLittleCrow | https://freesound.org/people/TheLittleCrow/sounds/774245/ | CC0 1.0 | `mirv_launch` |
| 16 | Far Away Rocket Launch | qubodup | https://freesound.org/people/qubodup/sounds/211617/ | CC0 1.0 | `mirv_launch` |
| 17 | Double Whoosh | qubodup | https://freesound.org/people/qubodup/sounds/60028/ | CC0 1.0 | `mirv_split` |
| 18 | Basic Fire Whoosh 2 | LookIMadeAThing | https://freesound.org/people/LookIMadeAThing/sounds/260555/ | CC0 1.0 | `mirv_split` |
| 19 | Sci-Fi Sounds 1.0 : `spaceEngineLow_000`, `spaceEngineLarge_000` | Kenney (www.kenney.nl) | https://kenney.nl/assets/sci-fi-sounds | CC0 1.0 | `mothership_hum` |
| 20 | Sci-Fi Sounds 1.0 : `lowFrequency_explosion_000`, `lowFrequency_explosion_001` | Kenney (www.kenney.nl) | https://kenney.nl/assets/sci-fi-sounds | CC0 1.0 | couche grave de `plasma_impact`, `black_hole_collapse`, `cruise_boost`, `mirv_launch` |

Note : certaines pages de qubodup disent « See profile for CC BY attribution requirements ». La licence affichée sur
la page de chaque son utilisé est bien CC0 ; le crédit ci-dessus suffit dans tous les cas.

## Fichiers produits (OGG Vorbis **mono**, 44,1 kHz, q4)

| Événement (`sounds.json`) | Fichier | Durée | Montage |
|---|---|---|---|
| `jupiter_cannon_fire` | `v5/jupiter_cannon_fire.ogg` | 6,5 s | #1 + #2 à -4 dB (balayage plasma descendant), fondu de sortie 1,1 s |
| `plasma_impact` | `v5/plasma_impact.ogg` | 8,3 s | #3 + sub #20 (`_000`) à -4 dB, fondu de sortie 1,5 s |
| `meteor_entry` | `v5/meteor_entry.ogg` | 14 s | #4 passe-bas 900 Hz, crescendo linéaire sur 10 s + #5 (0-7,2 s) placé à 6,8 s : le souffle culmine en fin de fichier (juste avant l'impact) |
| `meteor_impact` | `v5/meteor_impact.ogg` | 8,4 s | #6 (attaque) + #7 décalé de 80 ms à -3 dB (queue), fondu 2 s |
| `black_hole_open` | `v5/black_hole_open.ogg` | 12 s | #8 passe-bas 7 kHz (rugissement 0-7 s) + #9 à -3 dB (bourdon sombre jusqu'à 12 s) |
| `black_hole_collapse` | `v5/black_hole_collapse.ogg` | 8,3 s | #10 + sub #20 (`_001`) à -6 dB, fondu 1,5 s |
| `portal_open` | `v5/portal_open.ogg` | 5,2 s | #11 (déchirure, 0-3 s) puis #12 à -3 dB dès 0,5 s (tourbillon), fondu 1,2 s |
| `mothership_hum` | `v5/mothership_hum.ogg` | 18 s | #19 Low + Large (-8 dB), boucle de 4,5 s fondue à puissance constante, pitch ×0,75, trémolo 0,5 Hz, 3 périodes de 6 s : **boucle sans couture** |
| `mothership_beam` | `v5/mothership_beam.ogg` | 11 s | #13 de 4,0 à 15,0 s (fin de la charge puis rayon plein dès ~0,6 s), passe-bas 10 kHz, fondu 2 s |
| `cruise_boost` | `v5/cruise_boost.ogg` | 5 s | #14 (0-5 s) + sub #20 (`_001`) à -6 dB pour l'allumage, fondu 1,5 s |
| `mirv_launch` | `v5/mirv_launch.ogg` | 14 s | #15 (allumage proche, fondu 2,5-5 s) + sub #20 (`_000`) à -6 dB + #16 (grondement lointain qui prend le relais), fondu 3 s |
| `mirv_split` | `v5/mirv_split.ogg` | 2,65 s | #17 + #18 à -5 dB décalé de 450 ms, fondu 0,8 s |

Traitement (ffmpeg uniquement) : coupe, passage en mono 44,1 kHz, passe-haut 32 Hz, chaque couche mise à -16 LUFS,
mixage, niveau final entre -13 et -17,6 LUFS (comme les sons existants du mod), limiteur à -1 dBFS, encodage
`libvorbis -q:a 4`. Total des 12 fichiers : environ 0,87 Mo.
