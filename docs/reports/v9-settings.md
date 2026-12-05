# V9 settings — rapport

## Fait
1. **Écran de paramètres à onglets** (`CinemaConfigScreen`, même classe, même entrée Mods > SkyForce Warfare > Config) :
   - Cinématiques : frappe orbitale, frappe aérienne, armes spatiales, bombe nucléaire, lance-missiles, invasion alien.
   - Effets : distorsion (`DISTORTION`).
   - Explosions : effets de souffle (`BLAST_EFFECTS`), tremblement d'écran (`SCREEN_SHAKE`).
   - Commandes : `ROLL_ARROWS` + bouton qui ouvre l'écran des touches vanilla.
   - Sons : cockpit étouffé (`COCKPIT_MUFFLE`).
   - Langue : Français / English (même code que l'écran du premier lancement, via `LanguageChoiceScreen.apply`).
   Chaque interrupteur est enregistré dès le clic. `LANGUAGE_CHOSEN` n'a pas d'interrupteur : il passe à vrai quand on choisit une langue.
2. **Touche O** (`SkyKeys.OPEN_SETTINGS`, catégorie SkyForce Warfare, contexte « en jeu ») : ouvre l'écran à pied comme en véhicule.
3. **`ROLL_ARROWS` désactivé (défaut)** : Q/D penchent l'avion vers un angle cible et il tourne (virage coordonné, ailes
   remises à plat au relâchement, retour à l'endroit si on est sur le dos sans tirer), formules reprises du code d'avant V8b.
   Les flèches ne font alors rien. **Activé** : comportement V8b inchangé (Q/D lacet, flèches roulis/tangage).
   B (tonneau) et L (atterrissage auto) passent par le même code dans les deux modes.

## Fichiers
- `cinema/client/CinemaConfigScreen.java` (réécrit en onglets)
- `client/SkyKeys.java` (touche O + ouverture de l'écran)
- `client/lang/LanguageChoiceScreen.java` (`apply(code)` public, réutilisé)
- `jet/JetEntity.java` (`setClassicBank`, branche classique dans `flyKeyboard`)
- `jet/client/JetClient.java` (lit `ROLL_ARROWS` à chaque tick)
- `config/SkyClientConfig.java` et `docs/V9-CONTRACT.md` : **copiés tels quels depuis le dépôt principal** (ils n'étaient pas
  commités, donc absents du worktree ; sans eux rien ne compile). Aucun changement de ma part dedans.

## Clés de langue
```json
{
  "key.skyforce.open_settings": ["Paramètres SkyForce", "SkyForce settings"],
  "config.skyforce.tab.cinematics": ["Cinématiques", "Cinematics"],
  "config.skyforce.tab.effects": ["Effets", "Effects"],
  "config.skyforce.tab.explosions": ["Explosions", "Explosions"],
  "config.skyforce.tab.controls": ["Commandes", "Controls"],
  "config.skyforce.tab.sounds": ["Sons", "Sounds"],
  "config.skyforce.tab.language": ["Langue", "Language"],
  "config.skyforce.cinematic_nuke": ["Cinématique de la bombe nucléaire", "Nuclear bomb cinematic"],
  "config.skyforce.cinematic_nuke.tooltip": ["Le joueur qui largue la bombe nucléaire la regarde tomber et exploser.", "The player who drops the nuclear bomb watches it fall and go off."],
  "config.skyforce.cinematic_launcher": ["Cinématique du lance-missiles", "Missile launcher cinematic"],
  "config.skyforce.cinematic_launcher.tooltip": ["Le joueur qui tire au lance-missiles suit le missile jusqu'à sa cible.", "The player who fires the missile launcher follows the missile to its target."],
  "config.skyforce.cinematic_aliens": ["Cinématique de l'invasion alien", "Alien invasion cinematic"],
  "config.skyforce.cinematic_aliens.tooltip": ["Le joueur qui appelle l'invasion regarde le trou de ver s'ouvrir.", "The player who calls the invasion watches the wormhole open."],
  "config.skyforce.distortion": ["Distorsion de l'espace", "Space distortion"],
  "config.skyforce.distortion.tooltip": ["Le trou de ver et le trou noir déforment vraiment l'image derrière eux. Se coupe tout seul avec un pack de shaders.", "The wormhole and the black hole really bend the picture behind them. Switched off by itself with a shader pack."],
  "config.skyforce.blast_effects": ["Effets de souffle", "Blast effects"],
  "config.skyforce.blast_effects.tooltip": ["Flash blanc, vue floue et oreilles qui sifflent quand une grosse explosion éclate près de toi.", "White flash, blurred view and ringing ears when a big explosion goes off near you."],
  "config.skyforce.roll_arrows": ["Roulis aux flèches", "Roll with the arrow keys"],
  "config.skyforce.roll_arrows.tooltip": ["Désactivé : gauche/droite penchent et tournent l'avion. Activé : gauche/droite le tournent à plat, les flèches font le roulis et le tangage. Le tonneau et l'atterrissage auto marchent dans les deux cas.", "Off: left/right bank and turn the jet. On: left/right turn it flat, the arrow keys roll and pitch. Barrel roll and auto-landing work either way."],
  "config.skyforce.keys": ["Touches...", "Key bindings..."]
}
```
Déjà présentes dans les fichiers de langue, réutilisées : `config.skyforce.title`, `cinematic_orbital`, `cinematic_airstrike`,
`cinematic_space`, `screen_shake`, `cockpit_muffle` (+ `.tooltip`).

## Tester en jeu
- À pied : touche **O** → écran, 6 onglets, cliquer chaque interrupteur, fermer, rouvrir : les valeurs restent
  (`config/skyforce-client.toml`). Aussi par Mods > SkyForce Warfare > Config depuis le menu principal.
- Onglet Langue : English puis Français, les textes changent après le rechargement des ressources.
- Onglet Commandes : « Touches... » ouvre l'écran vanilla, Échap revient aux paramètres.
- Avion : `/summon skyforce:faucon`, monter, décoller. Roulis aux flèches **désactivé** : Q/D penchent et tournent, relâcher
  remet les ailes à plat, flèches sans effet, B tonneau, L atterrissage auto. **Activé** : Q/D lacet à plat, flèches roulis/tangage.

## Non vérifié
- Rien n'a été lancé en jeu : seul `compileJava processResources` passe (1 compilation, sans erreur).
- Sensation du mode classique en vol (angle, vitesse de virage, sortie de boucle et de tonneau) : formules d'avant V8b
  greffées sur le contrôleur V8b, à essayer.
- Largeur des 6 onglets sur une très petite fenêtre (largeur GUI < 330) : les libellés peuvent être coupés.
- Touche O : conflit possible avec un autre mod, non vérifié.
- `graphify update .` non lancé (éviterait des conflits de fusion entre worktrees sur `graphify-out/`).
