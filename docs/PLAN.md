# SkyForce Warfare — plan (addon Immersive Aircraft 1.5.0, Forge 1.20.1)

modid `skyforce`, package `com.craftostudio.skyforce`, licence GPL-3.0 (IA est GPL-3.0).
Style : cubique Minecraft (modèles en cubes faits dans Blender, convertis en `.bbmodel` pour le loader d'IA).
Sons : ElevenLabs (docs/sounds-elevenlabs.md), OGG mono dans assets/skyforce/sounds.

## V1 (cette session, testée)
| Chose | Contrôles | Modèle / anim | Armes | Recette |
|---|---|---|---|---|
| Chasseur « Faucon » (jet polyvalent) | 2 modes : souris arcade (l'avion suit la caméra, Z/S gaz) ou clavier IA classique ; touche V = changer de mode ; Espace maintenu = postcombustion | fuselage, ailes delta, dérive, gouvernes animées, train d'atterrissage rentré en vol, flamme de tuyère | canon, missiles guidés, bombes (slots IA) | réacteur ×1, plaques de blindage, hull IA |
| Char « Rhino » | ZQSD conduire, la tourelle suit la souris, clic gauche canon, clic droit mitrailleuse | caisse, chenilles (texture qui défile), tourelle + canon qui tournent | obus explosif, mitrailleuse | chenilles ×2, plaques, moteur |
| Jeep « Mule » | ZQSD, 2 places | caisse, 4 roues qui tournent et braquent | — | roues ×4, moteur |
| Télécommande satellite | clic droit sur un bloc (portée 256) : 3 s d'anneaux qui se forment, méga rayon 2 s, dôme qui explose et tue tout | anneaux tournants, rayon, dôme translucide qui grandit | — | étoile du Nether + pièces |

Explosions : cratère, coupable par config (`skyforce-common.toml` : `explosionsBreakBlocks`, `orbitalRadius`).

## V2 (testée, puis pause pour les retours de Sayan)
Chasseur lourd, avion d'attaque au sol (style A-10), bombardier furtif (aile volante), char anti-aérien, artillerie mobile, leurres (flares), arme orbitale montée sur le bombardier + armes « de ouf » en plus.

## V3+ (après les retours)
Corrections + derniers véhicules / armes demandés.

## Checklist captures (V1)
- [ ] Chaque véhicule posé au sol (3e personne) + gros plan texture
- [ ] Chasseur : décollage, vol, train rentré, flamme postcombustion
- [ ] Mode souris vs clavier (HUD indique le mode)
- [ ] Canon (traçantes), missile qui suit une cible, bombe + cratère
- [ ] Char : tourelle tournée, tir d'obus + explosion, mitrailleuse
- [ ] Jeep : roues braquées, conduite
- [ ] Satellite : anneaux (charge), rayon, dôme, après (cratère, mobs morts)
- [ ] Recettes visibles (JEI ou table)
- [ ] Logs : zéro erreur skyforce (serveur + client)
