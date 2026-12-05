# V9 explosions — rapport

## Fait
1. **Cratère nucléaire** (`bombs/NukeCrater.java`, branché dans `NukeBehavior`) : bord irrégulier (3 lobes sinus + bruit par
   colonne, graine = UUID de la bombe), cuvette en pente douce plus creusée au centre, tout ce qui dépasse est rasé
   (`CLEAR_UP` 40). Sol = terre brûlée : basalte + braises (magma) au centre, puis gravier/tuf/cendre, terre stérile dehors,
   bande brûlée hors du bord. Plus de blackstone/verre vert, plus d'anneau de terre.
2. **Effets joueur** (`BlastShock`, `BlastShockMessage` s2c, `client/BlastShockClient`) : nucléaire (6 R), titan (3 R),
   thermobarique (2,5 R), explosions spatiales de rayon >= 10 (3 R). Serveur : lenteur + fatigue de minage selon la distance
   (pas en créatif), PvP `mayAffect`. Client (coupé par `BLAST_EFFECTS`) : écran blanc qui s'efface, flou en 3 paliers
   (`shaders/post/blast_blur_1..3.json`, programme `blur` vanilla), sifflement (carillons d'améthyste aigus + balise),
   autres sons étouffés via `audio/CockpitMuffle.deaf`.
3. **Blocs qui s'envolent** (`bombs/FlyingBlocks.java`, appelé par `Crater` et `SpaceBlast.throwDebris`) : 40 % se reposent,
   35 % cassent à l'impact, 25 % cassent en vol. Jamais d'objet lâché. Avec `FLYING_BLOCKS_RESPECT_PROTECTION` : repos
   seulement où le propriétaire en ligne peut construire (`mayEdit` + événement de pose FakePlayer), sinon ils cassent ;
   sans budget pour vérifier, ils cassent aussi. Bornes : 300 en vol, 96 par cratère, 200 pour le nucléaire.
4. **Structures flottantes** (`Collapse`) : `hanging` facture 1 unité de `BlockBudget` par nœud visité et renvoie `LATER`
   (re-mis en file) si le budget est épuisé ; recherche de support 64 -> 192 ; tout le disque du cratère est scanné ;
   feuilles orphelines : tick planifié pour la décomposition vanilla ; 1 bloc sur 3 casse sur place au lieu de tomber.
5. **Anti-bunker** : traverse gratuitement air/feuilles/plantes/neige/verre/eau (4 par tick, un seul bloc percé), ne compte
   que le sol solide (14 à 19 blocs, avant 8 à 12), cratère 1,3 R, dégâts 12 + 70 (avant 8 + 45), colonne de poussière et
   fumée par le trou d'entrée pendant 50 ticks. Sauvegardes V8 lues.
6. `CinemaHooks.nukeDetonated(level, owner, center, radius)` appelé à l'âge 0 de la détonation nucléaire.

## Fichiers
Nouveaux : `bombs/NukeCrater.java`, `bombs/FlyingBlocks.java`, `bombs/BlastShock.java`, `bombs/BlastShockMessage.java`,
`bombs/client/BlastShockClient.java`, `assets/skyforce/shaders/post/blast_blur_{1,2,3}.json`.
Modifiés : `bombs/{NukeBehavior,Crater,Collapse,BunkerBusterBehavior,TitanBehavior,ThermobaricBehavior,BombSetup}.java`,
`bombs/client/BombClientSetup.java`, `space/SpaceBlast.java`, `audio/CockpitMuffle.java` (champ `deaf`).

## Clés de langue
Aucune nouvelle clé.
```json
{}
```

## Tester en jeu
- Bombes : `/give @s skyforce:` + Tab pour l'objet de la bombe (nucléaire, titan, thermobarique, anti-bunker), larguer
  depuis un avion (touche de bombe) ou tirer au lance-missiles.
- Nucléaire sur plaine + forêt + village : bord irrégulier, sol brûlé, rien qui flotte au bord après ~10 s.
- Se tenir à 2 R, 4 R, 6 R : écran blanc, flou, sifflement, lenteur, fatigue de minage. Option `blastEffects` coupée :
  seulement les potions.
- Anti-bunker sur forêt, toit en verre, neige : il doit exploser sous terre, pas dans les feuilles.
- `flyingBlocksRespectProtection = true` + zone de spawn protégée : aucun bloc ne se pose dedans.

## Non vérifié
- Rien testé en jeu (compilation seule) : aspect du cratère, dosage des effets, lisibilité du flou.
- Flou avec un pack de shaders (Oculus) : `loadEffect` peut ne rien afficher ; pas de crash attendu, non testé.
- Conflit possible avec le post-traitement du domaine lensing : un seul `PostChain` vanilla à la fois, le flou cède la place.
- Charge serveur d'un cratère nucléaire à grand rayon avec `Collapse` à 1200 vérifications par tick.
- Blocs au repos : posés par la logique vanilla du bloc qui tombe ; la position vérifiée est celle d'un tick avant l'impact.
- Pas de scénario `tools/test/scenarios/v9_explosions.txt`. `graphify update` non lancé (éviter les conflits de fusion).
