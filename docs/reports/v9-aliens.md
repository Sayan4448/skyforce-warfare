# V9 aliens — rapport

## Fait
1. **3 modes** sur la télécommande d'invasion : accroupi + clic droit fait défiler Précis → Large → Contrôle
   (`AlienEntity.MODE_CONTROL = 2`, tag `AlienMode` borné 0..2).
2. **Mode Contrôle** : clic droit (sans s'accroupir) sur un bloc ou une entité vivante = ordre. Les drones et tripodes
   de CE joueur y vont : le centre de la zone de combat se déplace sur la cible.
   - Entité visée : l'escouade la suit et l'attaque tant qu'elle reste une cible valide (`isFoe` : pas le propriétaire,
     PvP `mayAffect`, pas un alien).
   - Bloc visé : l'escouade s'y rend, attaque ce qui s'y trouve, et tire sur le point pendant 10 s s'il n'y a personne
     (rayon du tripode = cratères via `SpaceBlast.start`, tirs de drones via `directHit` : mêmes protections qu'avant).
   - Pas de recharge pour un ordre ; aucun lancement d'invasion en mode Contrôle.
   - Marqueur court visible du seul joueur : anneau vert + ligne montante + bip.
   - Le vaisseau-mère n'est pas un `AlienEntity` : il n'obéit pas.
3. **Cinématique** : `CinemaHooks.alienInvasion(user, target, portal, mode)` appelé au lancement, seulement hors zone de
   danger.

## Validation de l'ordre (serveur)
Pas de nouveau message réseau : l'ordre passe par le paquet vanilla « utiliser l'objet » (`use`), donc le client n'envoie
aucun champ. Tout est calculé côté serveur :
- télécommande dans la main qui a cliqué, en mode Contrôle ; joueur vivant, pas spectateur ;
- visée par lancer de rayon serveur, portée 256 plafonnée par la distance de simulation, sans traverser de chunk non chargé ;
- cible là où les entités tournent (`isPositionEntityTicking`) ;
- 1 ordre / 10 ticks par joueur ;
- seuls les aliens dont `ownerId()` est le joueur, vivants et pas en train de repartir.

## Fichiers
- `aliens/AlienEntity.java` : `MODE_CONTROL`, `order(point, target)`, cible ordonnée prioritaire dans `tick`.
- `aliens/AlienInvasionRemoteItem.java` : cycle 3 modes, `use` + `order` (mode Contrôle), appel `CinemaHooks`.
- `aliens/AlienTripodEntity.java` : tire sur un point ordonné ; la laisse laisse toujours revenir vers le centre.
- `aliens/AlienDroneEntity.java` : tire sur un point ordonné.
- `cinema/CinemaHooks.java` : **copie à l'identique du squelette** (absent de la branche de base, nécessaire pour compiler).
  À la fusion, garder la version du domaine cinema.

## Clés de langue
```json
{
  "message.skyforce.alien.mode.control": ["CONTRÔLE (ordres)", "CONTROL (orders)"],
  "message.skyforce.alien.order": ["Ordre envoyé : %s aliens à l'attaque", "Order sent: %s aliens attacking"],
  "message.skyforce.alien.order.none": ["Aucun alien sous tes ordres : lance d'abord une invasion (mode Précis ou Large)", "No aliens under your command: call an invasion first (Precise or Wide mode)"],
  "tooltip.skyforce.alien.control_hint": ["Mode Contrôle : vise un bloc ou une entité, clic droit y envoie tes aliens", "Control mode: aim at a block or an entity, right click sends your aliens there"]
}
```

## Tester en jeu
1. `/give @s skyforce:alien_invasion_remote`
2. Mode Précis ou Large, clic droit sur un bloc à 40+ blocs : l'invasion arrive.
3. Accroupi + clic droit jusqu'à « CONTRÔLE (ordres) ».
4. Viser un bloc éloigné + clic droit : anneau vert, « Ordre envoyé : N aliens », drones et tripodes s'y rendent et tirent.
5. `/summon minecraft:zombie ~20 ~ ~`, viser le zombie + clic droit : l'escouade le suit et l'attaque.
6. Cliquer en rafale : un seul ordre toutes les 10 ticks. Sans invasion en cours : message « Aucun alien sous tes ordres ».
7. À deux joueurs : l'ordre de A ne déplace pas les aliens de B.

## Non vérifié / à savoir
- Rien n'a été testé en jeu (compilation seulement, 1 passe, sans erreur).
- L'ancienne cinématique (drapeau `FLAG_CINEMATIC` du premier tripode, `aliens/client/AlienCinematic`) n'est plus
  déclenchée, pour ne pas doubler celle du domaine cinema. Tant que `CinemaHooks.alienInvasion` est vide, l'invasion n'a
  donc aucune cinématique.
- L'ordre n'est pas sauvegardé (NBT) : après un redémarrage, l'escouade garde le nouveau centre mais oublie la cible.
- Des ordres enchaînés peuvent emmener l'escouade loin de son trou de ver ; elle repart quand même (délai de 25 s puis
  disparition), comme avant.
- Viser une entité à plus de 100 blocs est difficile (marge de 0,6 bloc autour de la boîte).
- `graphify update .` non lancé (évite des conflits de fusion entre worktrees).
- Pas de scénario `tools/test/scenarios` : un ordre demande une visée de joueur.
