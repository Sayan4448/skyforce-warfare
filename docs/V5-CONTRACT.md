# SkyForce V5 — contrat partagé (s'ajoute à V1/V2/V3/V4)

Sayan a joué la V4 (0.4.0). Ses demandes V5, résumées :
1. **Cinématique orbitale refaite** : « un vrai anneau AUTOUR DE JUPITER où un truc commence à se former, puis ce truc
   fait des tours, des tours, des tours… puis il tire ». Dans la cinématique spatiale de la télécommande orbitale :
   un anneau planétaire autour de Jupiter elle-même (plus autour du satellite) ; sur l'anneau un cœur d'énergie lumineux
   se forme (naît d'étincelles), puis fait de nombreux tours de Jupiter le long de l'anneau, de plus en plus vite, avec
   des traînées de lumière ; puis il quitte l'anneau et file vers la petite planète Minecraft bleue ; le plan au sol
   existant (rayon + dôme) reste.
2. **Six nouvelles télécommandes** (items), chacune : puissance 1-5 (sneak + molette / sneak + clic droit) qui règle la
   taille de l'explosion ; clic droit sur un bloc à portée ; recharge conservée à la reconnexion (comme la frappe
   aérienne) ; durabilité ; propriétaire = l'utilisateur ; protections (ExplosionEvent / BreakEvent avec FakePlayer),
   PvP, config, budget de blocs par tick ; visible de loin (message s2c aux joueurs à ~512 blocs) ; cinématique pour
   l'utilisateur si `CINEMATIC_SPACE` (jamais quand il est dans la zone d'explosion) :
   - a. `jupiter_cannon_remote` « Canon de Jupiter » : une station sur l'anneau de Jupiter charge et tire une boule de
     plasma géante ; dans le monde une énorme sphère bleu-blanc lumineuse avec une longue traînée descend en diagonale
     du ciel → explosion plasma + cratère. Cinématique : station qui charge sur l'anneau, tir qui quitte Jupiter, traverse
     l'espace jusqu'à la planète bleue, impact au sol.
   - b. `meteor_remote` « Frappe planétaire » : un énorme fragment rocheux de lune (gros modèle cubique, très agrandi)
     sort de son orbite, entre lentement dans l'atmosphère avec une traînée de feu/plasma et de la fumée ; impact =
     cratère énorme + onde de choc au sol + débris (blocs qui tombent, budgétés) + nuage de poussière. Cinématique : vue
     de l'espace, entrée atmosphérique, impact vu de loin.
   - c. `black_hole_remote` « Trou noir » : un trou noir s'ouvre au-dessus de la cible : cœur noir, disque d'accrétion
     brillant qui tourne, anneau de photons, halo de lentille (look physique générique, aucune copie de film), aspire
     entités et blocs non fixés pendant plusieurs secondes (budget, protections), grossit, puis s'effondre : flash
     d'implosion + onde de choc. Reprendre/adapter la logique de `bombs.SingularityBehavior`.
   - d. `mothership_remote` « Vaisseau-mère alien » : un portail trou noir (vortex sombre qui tourne, liseré
     violet/vert) s'ouvre haut dans le ciel ; un vaisseau-mère gigantesque (~60-100 blocs de large) en sort, plane
     au-dessus de la cible, ouvre son cœur lumineux, charge (anneaux de lumière qui tournent), tire un énorme rayon vert
     → explosion géante ; puis remonte dans le portail, qui se ferme. Cinématique.
   - e. `cruise_missile_remote` « Missile de croisière piloté » : lance un gros missile de croisière depuis
     l'utilisateur (booster puis croisière), piloté depuis sa caméra de nez au clavier (Z/S tangage, Q/D virage,
     Espace boost, F détoner, Maj abandon), longue portée, puissance = ogive. Reprendre les patterns du missile TV
     (`weapon.MissileRemoteItem`, `TvMissileEntity`, `weapon.client.TvMissileControl`).
   - f. `mirv_remote` « Missile à têtes multiples » : un ICBM décolle verticalement près de l'utilisateur avec une
     colonne de fumée, sort du ciel, rentre au-dessus de la cible et se sépare en 4 + 2×puissance ogives qui pleuvent en
     anneau → chaîne d'explosions. Cinématique : lancement, bus à haute altitude qui lâche les ogives, pluie de feu vue
     du sol.
3. **Explosions plus grandes/petites** : config serveur `explosionScale` (0.25-4.0, défaut 1.0) qui multiplie le rayon
   de TOUTES les explosions/cratères SkyForce (bombes, missiles, obus, orbital, nouvelles armes), en plus de la
   puissance de la télécommande.
4. **Gros modèles** : « prendre des modèles existants et les rendre beaucoup plus gros » : le rôle 3D peut partir de
   modèles gratuits **CC0 uniquement** (Poly Pizza, Poly Haven, Kenney ; chaque source + licence dans
   `docs/CREDITS-MODELS.md`), importés via le Blender MCP, reconstruits en style cubique Minecraft (cubes bbmodel comme
   les modèles existants) et rendus très agrandis.
5. **Sons** : NE PAS en générer (pas d'ElevenLabs). Sons libres existants (CC0 ou libres d'usage commercial, notés dans
   `docs/CREDITS-SOUNDS.md`, convertis en **OGG MONO**) ou sons vanilla / déjà dans le mod.

Lire : docs/V4-CONTRACT.md, V3, V2, V1, docs/ia-api/ADDON-GUIDE.md, docs/INTEGRATION-TODO.md (propriétaire,
protections, PvP), docs/reports/v4-*.md (bugs corrigés à ne pas réintroduire), docs/V5-RESEARCH.md (idées de rendu,
modèles CC0 et sons candidats).

---

## 0. Déjà fourni par l'architecte (ne pas modifier, utiliser)

### 0.1 Registres (noms FIXES)
| Quoi | Id | Classe / champ |
|---|---|---|
| item | `jupiter_cannon_remote` | `space.cannon.JupiterCannonRemoteItem` / `SkyItems.JUPITER_CANNON_REMOTE` |
| item | `meteor_remote` | `space.meteor.MeteorRemoteItem` / `SkyItems.METEOR_REMOTE` |
| item | `black_hole_remote` | `space.blackhole.BlackHoleRemoteItem` / `SkyItems.BLACK_HOLE_REMOTE` |
| item | `mothership_remote` | `space.mothership.MothershipRemoteItem` / `SkyItems.MOTHERSHIP_REMOTE` |
| item | `cruise_missile_remote` | `guided.CruiseMissileRemoteItem` / `SkyItems.CRUISE_MISSILE_REMOTE` |
| item | `mirv_remote` | `guided.MirvRemoteItem` / `SkyItems.MIRV_REMOTE` |
| entité | `plasma_ball` | `space.cannon.PlasmaBallEntity` / `SkyEntities.PLASMA_BALL` (2×2, suivi 32 chunks) |
| entité | `meteor` | `space.meteor.MeteorEntity` / `SkyEntities.METEOR` (6×6, 32) |
| entité | `black_hole` | `space.blackhole.BlackHoleEntity` / `SkyEntities.BLACK_HOLE` (2×2, 32) |
| entité | `mothership` | `space.mothership.MothershipEntity` / `SkyEntities.MOTHERSHIP` (8×4, 32) |
| entité | `cruise_missile` | `guided.CruiseMissileEntity` / `SkyEntities.CRUISE_MISSILE` (0.6, 16) |
| entité | `mirv_missile` | `guided.MirvMissileEntity` / `SkyEntities.MIRV_MISSILE` (1.4×6, 32) |
| entité | `mirv_warhead` | `guided.WarheadEntity` / `SkyEntities.MIRV_WARHEAD` (0.6, 24) |

Toutes les entités : `updateInterval(1)`, `fireImmune`. Items : durabilité 8, rareté EPIC, dans l'onglet créatif (ordre
d'enregistrement). Packages sous `com.craftostudio.skyforce`.

Sons (`registry.SkySounds`, sous-titres `subtitles.skyforce.<nom>`) : `JUPITER_CANNON_FIRE, PLASMA_IMPACT,
METEOR_ENTRY, METEOR_IMPACT, BLACK_HOLE_OPEN, BLACK_HOLE_COLLAPSE, PORTAL_OPEN, MOTHERSHIP_HUM, MOTHERSHIP_BEAM,
CRUISE_BOOST, MIRV_LAUNCH, MIRV_SPLIT`. Dans `sounds.json` ils pointent d'abord vers des OGG existants
(`orbital_beam`, `thermobaric_blast`, `jet_flyby`, `nuke_blast`, `singularity_hum`, `big_explosion`, `orbital_charge`,
`jet_afterburner`, `missile_launch`, `flare_launch`), `attenuation_distance` 96-512. Le module sound remplace le
`"name"` de ces 12 entrées par ses fichiers (garder les clés et les sous-titres).

### 0.2 Config
- `config.SkyConfig` (SERVEUR, synchronisée aux clients) :
  - `EXPLOSION_SCALE` (`explosions.explosionScale`, 0.25-4.0, défaut 1.0) ;
    `static float explosionScale()`, `static float scaled(float)`, `static double scaled(double)` (repli 1.0 sans monde).
  - section `space` : `SPACE_COOLDOWN_TICKS` (`spaceCooldownTicks`, défaut 1200), `SPACE_BREAK_BLOCKS`
    (`spaceBreakBlocks`, défaut true) ; `static int spaceCooldownTicks()`, `static boolean spaceBreaksBlocks()`
    (= `explosionsBreakBlocks` ET `spaceBreakBlocks`).
- `config.SkyClientConfig` (CLIENT) : `CINEMATIC_SPACE` (`cinematicSpace`, défaut true) + `static boolean
  cinematicSpace()` ; aussi `static boolean screenShake()`. Bouton dans `cinema.client.CinemaConfigScreen`.
- `explosionScale` est DÉJÀ appliqué (ne pas le réappliquer) : `util.SkyExplosions.explode` (toutes les bombes
  normales, roquettes, missiles, missile TV, obus, obus d'artillerie ; puissance vanilla plafonnée à 40),
  `bombs.BombEffectEntity.spawn` (rayon des 12 bombes spéciales, nuke comprise), cratères fixes de
  `ThermobaricBehavior` / `SingularityBehavior`, `orbital.OrbitalStrikeEntity.spawn` (rayon, max porté à
  `OrbitalStrikeEntity.MAX_RADIUS` = 128, même borne côté client), tooltip/zone de danger de l'orbitale et de la
  frappe aérienne, `SpaceBlast.radius`.

### 0.3 `space.SpaceRemoteItem` (classe abstraite des 6 télécommandes)
```java
public abstract class SpaceRemoteItem extends Item implements SelectableRemote
  public static final int MIN_POWER = 1, MAX_POWER = 5, DEFAULT_POWER = 3;
  public static final String POWER_TAG = "PowerLevel";
  public static final double DEFAULT_RANGE = 256.0, DANGER_MARGIN = 6.0;
  public static final int CREATIVE_COOLDOWN_TICKS = 20;
  // à écrire par le module :
  public abstract boolean launch(ServerLevel level, ServerPlayer user, Vec3 target, int power, boolean cinematic);
  public abstract float blastRadius(int power);          // EXPLOSION_SCALE inclus : utiliser SpaceBlast.radius(...)
  protected abstract String descriptionFallback();       // anglais si la langue n'a pas tooltip.skyforce.<id>.desc
  // optionnel :
  public double range()            // 256 (plafonnée par la distance de simulation)
  public boolean needsTarget()     // true ; false = tiré depuis l'utilisateur sans bloc visé (missile de croisière)
  public int cooldownTicks()       // SkyConfig.spaceCooldownTicks()
  @Nullable protected Component launchedMessage(int power)  // ligne d'actionbar après un tir réussi (null = rien)
  // utilitaires :
  public static int power(ItemStack), clampPower(int)
  public boolean inDangerZone(Vec3 pos, Vec3 target, int power)
  public static boolean withinDanger(Vec3 pos, Vec3 target, float radius)   // client : rayon reçu dans un visuel
  public int rechargeLeft(ServerPlayer), public void syncRecharge(ServerPlayer)
```
Ce que fait déjà la base (copié de l'orbitale et de la frappe aérienne) : sélection de puissance (sneak + molette sans
boucle, sneak + clic droit en boucle, via `cinema.RemoteSelectMessage`, marche aussi pendant la recharge), actionbar
« <nom> power: ■■■□□ 3/5 (radius N blocks) », tooltip (description, usage, puissance, touches, recharge, avertissement),
visée `cinema.RemoteTargeting` (refus si le bloc n'est pas dans une zone où les entités tickent : rien n'est facturé),
recharge par joueur dans les données persistantes (`skyforce:<id item>_used`, survit à la reconnexion, à la mort et au
changement de dimension ; le cooldown vanilla n'est que son miroir client, restauré à la connexion), créatif = 20 ticks
anti double-clic et pas d'usure, durabilité −1, stat, zone de danger **décidée avant `launch`** (dans la zone :
`cinematic = false` + ligne rouge DANGER), affichage « Recharging: N s » côté client quand le cooldown bloque `use()`.
`launch` ne coûte rien quand il renvoie false (dire pourquoi en actionbar).
**Chaque module remplace le PLACEHOLDER de son `launch`** (aujourd'hui : un simple `SpaceBlast` sur la cible ; le
missile de croisière répond « Not available yet »).

### 0.4 `space.SpaceBlast` (impact serveur partagé)
```java
SpaceBlast.Spec spec = SpaceBlast.spec(float radiusAtMaxPower)   // rayon à puissance 5 AVANT explosionScale
    .damage(60f)        // dégâts au centre à puissance 5 (chute linéaire jusqu'à 10 % au bord)
    .reach(1.3f)        // portée des dégâts = reach × rayon du cratère
    .knockback(1.5f)    // poussée (blocs/tick au centre), 0 = aucune
    .squash(1.0f)       // rayon horizontal / vertical du cratère (≥ 1 ; 2 = deux fois moins profond)
    .grow(-1)           // ticks pour que le front atteigne la taille finale (-1 = rayon/2, 4 à 40)
    .noBlocks()         // pas de cratère
    .nuclear()          // l'obsidienne & co partent aussi (jamais la bedrock)
    .fire(0.1f)         // chance de feu par bloc du fond + entités enflammées
    .debris(48)         // jusqu'à N blocs de surface du bord projetés (FallingBlockEntity, pas de drop)
    .kind(SpaceBlast.Kind.BLAST | FIRE | LIGHTNING)
    .style(SpaceBlast.STYLE_FIRE | STYLE_PLASMA | STYLE_ALIEN | STYLE_VOID | STYLE_ROCK)
    .sound(SoundEvent, float volume, float pitch, float farVolume);
SpaceBlast blast = SpaceBlast.start(ServerLevel level, Vec3 center, @Nullable ServerPlayer owner,
                                    @Nullable Entity direct, int power, Spec spec);
blast.radius(); blast.center(); blast.power(); blast.armed(); blast.visualKey();
static float SpaceBlast.radius(float radiusAtMaxPower, int power)   // ×power/5 (min 3) ×explosionScale, max 160
static float SpaceBlast.damage(float damageAtMaxPower, int power)   // 20 % à P1 … 100 % à P5
```
`start` fait tout : son proche + copie longue portée (`FarEffects`, jusqu'à `FAR_RANGE` = 512), particules proches +
forcées au loin, visuel lointain partagé (`SpaceVisualMessage.BLAST` : flash, anneaux de choc au sol = 1 par niveau de
puissance, lueur, tremblement de caméra), **un seul veto** `onExplosionStart` (source = `direct` sinon le
propriétaire), vague de dégâts (hook Detonate, PvP `mayAffect`, propriétaire à ses risques, créatif/spectateur
épargnés), cratère sphérique/aplati par coquilles sous le budget partagé `bombs.BlockBudget`, chaque bloc vérifié
(chargé, bordure, `mayInteract`, `BreakEvent` avec le FakePlayer du propriétaire), sans drop, conteneurs vidés.
Propriétaire absent ou veto = désarmé (rien n'est blessé ni cassé). Les explosions en cours sont sauvegardées avec le
niveau (`data/skyforce_space_blasts.dat`) et reprennent ; elles attendent tant que leur centre n'est pas simulé.

Règles partagées publiques (pour les effets continus : aspiration du trou noir, rayon du vaisseau-mère, ogives…) :
```java
@Nullable Explosion veto(ServerLevel, @Nullable Entity source, Vec3 c, float radius, boolean blocks, boolean fire) // 1 fois par effet
List<Entity> targets(ServerLevel, Explosion blast, Vec3 c, double radius, Predicate<Entity> filter)  // + hook Detonate
boolean isTarget(Entity)             // vivant, pas item/XP/bloc qui tombe/éclair, pas créatif/spectateur, pas ignoreExplosion()
boolean mayAffect(ServerPlayer owner, Entity target)               // PvP (joueurs et véhicules qui portent des joueurs)
@Nullable DamageSource source(ServerLevel, Kind, @Nullable Entity direct, Entity target, ServerPlayer owner)
boolean hurt(ServerLevel, Kind, @Nullable Entity direct, Entity target, ServerPlayer owner, float amount)
void push(Entity, Vec3 velocity); Vec3 away(Vec3 c, Entity e); double distToBox(Vec3 p, AABB b)
FakePlayer fake(ServerLevel, ServerPlayer owner)                   // 1 fois par tick
boolean mayEdit(ServerLevel, BlockPos, BlockState, ServerPlayer owner, FakePlayer fake)
boolean breakable(ServerLevel, BlockPos, BlockState); boolean blastProof(BlockState)
void remove(ServerLevel, BlockPos, BlockState, int flags)          // INNER_FLAGS / RIM_FLAGS
```
Budget : tout travail de blocs passe par `bombs.BlockBudget.left()` / `take(n)` / `spend(n)` (désormais publics) ;
curseur réutilisable : `bombs.EllipsoidCursor` (public).

### 0.5 `space.SpaceEntity` (base des 7 entités stub)
```java
public abstract class SpaceEntity extends Entity
  protected int age; @Nullable protected UUID ownerId; protected Vec3 target; protected boolean cinematic;
  protected static final EntityDataAccessor<Integer> DATA_POWER;     // synchronisé
  public <T extends SpaceEntity> T setup(Vec3 pos, @Nullable ServerPlayer owner, int power, Vec3 target, boolean cinematic)
  public int getPower(); setPower(int); getAge(); getTarget(); getOwnerId(); isOwnedBy(Entity); cinematicAllowed()
  @Nullable public ServerPlayer getOwner(ServerLevel)                // null = fail closed
  protected abstract float cullRadius();                             // demi-taille du visuel (culling)
  protected int maxAge()                                             // 6000 ticks, puis discard (sécurité)
```
Déjà réglé : `noPhysics`, pas de gravité, jamais blessée/poussée/visée/explosée (`ignoreExplosion` = true : exclue de
`SpaceBlast`), boîte de culling gonflée, rendu jusqu'à 512 blocs, NBT op-only, sauvegarde Age/Power/Owner/Target/
Cinematic. Le module surcharge `tick()` (appeler `super.tick()` d'abord), `defineSynchedData()` (appeler `super`),
`read/addAdditionalSaveData` (appeler `super`). Le missile de croisière peut changer de base (ex. `TvMissileEntity`)
en gardant le constructeur `(EntityType<? extends X>, Level)`.

Rendu : `space.client.SpaceClientSetup` enregistre un `NoopRenderer` de **repli** pour les 7 entités en priorité
HIGHEST ; chaque module enregistre son vrai renderer dans son propre client setup (priorité normale, il remplace le
repli). Modèles : `BBModelLoader.MODELS.get(new ResourceLocation("skyforce", "<nom>"))` (null = modèle absent →
repli : rien ou un billboard, sans planter) puis `weapon.client.BBProjectileRenderer.renderModel(BBModel, PoseStack,
MultiBufferSource, int light, boolean near)` après `pose.scale(s, s, s)` (nez/avant = +Z).

### 0.6 `space.SpaceVisualMessage` (visuel lointain générique, s2c, canal `skyforce_space`)
```java
new SpaceVisualMessage(int kind, int key, Vec3 pos, float radius, int power, int age, int flags, Vec3 dir, int data)
static void broadcast(ServerLevel, double range, int kind, int key, Vec3 pos, float radius, int power, int age,
                      int flags, Vec3 dir, int data, @Nullable UUID user, int userFlags)
kinds : BLAST = 0 (SpaceBlast), PLASMA_BALL = 1, METEOR = 2, BLACK_HOLE = 3, MOTHERSHIP = 4, CRUISE_MISSILE = 5, MIRV = 6
flags : FLAG_USER = 1 (c'est toi qui as tiré), FLAG_END = 2 (retiré), FLAG_CINEMATIC = 4 (hors zone : cinématique
        permise), FLAG_A..FLAG_D libres ; DEFAULT_RANGE = 512
getters : kind(), key(), position(), radius(), power(), age(), flags(), has(flag), direction(), data()
```
Côté client : `space.client.SpaceVisuals.register(int kind, Handler handler)` (dans le FMLClientSetupEvent du module),
`Handler.receive(SpaceVisualMessage)` sur le thread client. Envoyer toutes les ~5-10 ticks tant que l'effet vit (même
`key` = l'id de l'entité), le premier avec `user = owner`, `userFlags = FLAG_USER | (cinematic ? FLAG_CINEMATIC : 0)`.
Le client démarre la cinématique seulement si FLAG_USER + FLAG_CINEMATIC + `SkyClientConfig.cinematicSpace()` + sa
propre vérification `SpaceRemoteItem.withinDanger(...)` (défense en profondeur, comme V4).

---

## 1. Ce que chaque module doit faire / appeler

### orbital-anim (`orbital/client/OrbitalCinematic.java`, `orbital/client/SpaceScene.java`, `textures/effect/cinema/**`)
Refaire les plans spatiaux : anneau planétaire incliné (~15°) **autour de Jupiter** (texture `jupiter_ring` du rôle
textures ou générée), cœur d'énergie (`energy_core`) qui naît d'étincelles sur l'anneau, tours à ω(t) = ω0·e^(k·t)
avec traînée ∝ vitesse, sortie par raccord Hermite vers la petite planète bleue, puis le plan sol existant. Garder le
timing serveur (`OrbitalTimeline` : rien côté serveur ne change ; la cinématique suit `OrbitalVisual` comme en V4).

### cannon-meteor (`space/cannon/**`, `space/meteor/**`)
- `JupiterCannonRemoteItem.launch` : spawn `PlasmaBallEntity` (via `setup(...)`, owner = user), descente diagonale
  depuis le ciel (départ dans une zone qui tick : rester dans `RemoteTargeting.serverRange` horizontalement), visuel
  lointain kind `PLASMA_BALL`, à l'impact `SpaceBlast.start(..., spec(RADIUS).style(STYLE_PLASMA).sound(PLASMA_IMPACT…))`.
  Sons `JUPITER_CANNON_FIRE`, `PLASMA_IMPACT`. Cinématique (station `jupiter_station` sur l'anneau, tir, traversée,
  impact) avec `cinema.client.CinematicDirector.play(Cinematic.of(shots...))`, `Shot`, `SceneRenderer`.
- `MeteorRemoteItem.launch` : `MeteorEntity` (modèle `meteor_rock` très agrandi), entrée lente, visuel kind `METEOR`,
  impact `SpaceBlast` avec `.squash(1.3f).debris(...)` + `STYLE_ROCK` + `METEOR_IMPACT`, poussière (particules).
  `METEOR_ENTRY` en approche.

### blackhole-mothership (`space/blackhole/**`, `space/mothership/**`)
- `BlackHoleRemoteItem.launch` : `BlackHoleEntity` au-dessus de la cible ; aspiration (porter `SingularityBehavior` sur
  les règles publiques de `SpaceBlast` : `veto` une fois, `targets`, `mayAffect`, `push`, blocs arrachés sous
  `BlockBudget` + `mayEdit`, débris d'affichage qui ne se posent jamais), croissance, effondrement →
  `SpaceBlast.start(...STYLE_VOID, BLACK_HOLE_COLLAPSE)`. Visuel kind `BLACK_HOLE`. Son `BLACK_HOLE_OPEN`.
- `MothershipRemoteItem.launch` : portail (`PORTAL_OPEN`), `MothershipEntity` (modèle `mothership`, 60-100 blocs),
  `MOTHERSHIP_HUM`, charge, rayon vert (`MOTHERSHIP_BEAM`, dégâts continus via `veto`/`targets`/`hurt`), puis
  `SpaceBlast.start(...STYLE_ALIEN)`, remontée, fermeture. Visuel kind `MOTHERSHIP` (doit se voir à 512 blocs).

### missiles (`guided/**`)
- `CruiseMissileRemoteItem` (`needsTarget()` = false déjà) : `launch` spawn `CruiseMissileEntity` piloté (reprendre
  `weapon.TvMissileEntity` / `TvMissileControlMessage` / `TvMissileViewMessage` / `client.TvMissileControl` /
  `TvMissileHud` : caméra de nez, Z/S/Q/D = `options.keyUp/keyDown/keyLeft/keyRight`, Espace = `keyJump`,
  F = `SkyKeys.FIRE_PRIMARY` lu comme le missile TV, Maj = `keyShift` ; valider chaque message c2s : expéditeur =
  pilote du missile, valeurs bornées, débit limité). Booster `CRUISE_BOOST`. Impact `SpaceBlast` (rayon selon la
  puissance). Messages propres sur un canal `skyforce_guided`. Visuel kind `CRUISE_MISSILE` si utile.
- `MirvRemoteItem.launch` : `MirvMissileEntity` (décollage vertical près de l'utilisateur, `MIRV_LAUNCH`), sortie du
  ciel, rentrée au-dessus de la cible, `MIRV_SPLIT`, `4 + 2×power` `WarheadEntity` lâchées une à une en anneau, chacune
  `SpaceBlast.start` à l'impact. `blastRadius` doit couvrir anneau + rayon d'une ogive (zone de danger). Visuel kind
  `MIRV`.

### modeler-3d (`assets/skyforce/objects/{mothership,meteor_rock,cruise_missile,mirv_missile,mirv_warhead,jupiter_station}.bbmodel`, `tools/blender/**`, `docs/CREDITS-MODELS.md`)
CC0 uniquement, style cubique bbmodel comme les modèles existants, nez/avant = +Z, groupes `lod0`/`lod1` optionnels.

### textures (`textures/item/<6 ids>.png`, `textures/effect/space/**`)
`plasma, plasma_trail, accretion_disk, lensing_ring, portal_vortex, alien_glow, alien_beam, meteor_fire, rock_dust,
warhead_trail, jupiter_ring, energy_core` (PNG avec alpha, puissance de 2).

### sound (`assets/skyforce/sounds/**` nouveaux fichiers, les 12 entrées V5 de `sounds.json`, `docs/CREDITS-SOUNDS.md`)
Libres (CC0 / commercial OK), OGG **mono**, `stream: true` au-delà de ~10 s, garder `attenuation_distance` ≥ 160 pour les
gros événements (les copies longue portée de `SpaceBlast` en dépendent).

### data (lang fr_fr/en_us, models/item, recettes, `docs/RECIPES.md`, `docs/CONTROLES.md`)
Les clés listées dans le rapport de l'architecte (items, entités, sous-titres, config, tooltips, messages) ; modèles
d'item `item/generated` vers `skyforce:item/<id>` ; recettes chères (à base de `orbital_core`).

---

## 2. Règles (rappel V1-V4 + V5)
- **Sécurité** (docs/INTEGRATION-TODO.md) : propriétaire = UUID résolu via la liste des joueurs, absent = rien ne
  blesse ni ne casse ; un veto d'explosion par effet ; hook Detonate avant chaque passe de dégâts ; `BreakEvent` avec
  FakePlayer par bloc ; PvP via `mayAffect` ; créatif/spectateur épargnés ; pas de drop ni de duplication.
  `SpaceBlast` et ses helpers le font : ne pas réécrire ces règles à la main.
- **Budget** : jamais de gros scan en un tick ; blocs via `BlockBudget` ; entités projetées plafonnées.
- **Zones simulées** : une entité hors distance de simulation ne tick pas ; spawn uniquement où
  `ServerLevel.isPositionEntityTicking` est vrai (départ dans le ciel au-dessus d'une zone simulée).
- **Visible de loin** : le suivi d'entités est borné par la view-distance serveur → `SpaceVisualMessage` à 512 blocs,
  rendu client par `RenderLevelStageEvent` (pas seulement par l'entité). Entités géantes : culling gonflé (déjà dans
  `SpaceEntity`).
- **Rendu** (bugs V4) : à `AFTER_WEATHER` la rotation caméra est déjà dans le model-view de RenderSystem → dessiner
  depuis une `PoseStack` identité ; à `AFTER_PARTICLES` utiliser `event.getPoseStack()` avec des positions relatives
  à la caméra (comme `bombs.client.BombVisuals` / `space.client.SpaceVisuals`) ; `GuiGraphics.fill` désactive le blend
  après lui → `RenderSystem.enableBlend()` avant le blit suivant ; quads lointains dans le far plane
  (`BombDraw.flush`).
- **Cinématiques** : jamais dans la zone de danger (décidé serveur avant le spawn + recontrôle client) ; le joueur
  reste immobile et en sécurité, la scène s'arrête s'il est blessé (CinematicDirector) ; réglage `CINEMATIC_SPACE`.
- **Code serveur sûr** : aucune classe client atteignable depuis le code commun (DistExecutor + lambdas, comme
  `SpaceVisualMessage.receive`) ; valider chaque message c2s.
- **Réseau** : un canal par module (`skyforce_<module>`), messages enregistrés dans un ordre fixe au
  FMLCommonSetupEvent ; `skyforce_space` est réservé à l'architecte.
- **Sons** : aucun son généré ; sons libres crédités ou vanilla/existants.
- **Modèles** : CC0 uniquement, crédités ; repli propre si le modèle manque.

## 3. Propriété des fichiers (V5) — modifier uniquement les siens, le reste = demandes d'intégration
| Rôle | Fichiers |
|---|---|
| architect | `registry/*`, `config/*`, `client/SkyKeys`, `util/*`, `space/SpaceRemoteItem`, `space/SpaceBlast`, `space/SpaceVisualMessage`, `space/SpaceEntity`, `space/SpaceSetup`, `space/client/SpaceVisuals`, `space/client/SpaceClientSetup`, stubs d'entités (jusqu'à reprise par le module), `SkySounds` + `sounds.json` (initial), `cinema/client/CinemaConfigScreen`, `docs/V5-CONTRACT.md` |
| orbital-anim | `orbital/client/OrbitalCinematic.java`, `orbital/client/SpaceScene.java`, `textures/effect/cinema/**` |
| cannon-meteor | `space/cannon/**`, `space/meteor/**` |
| blackhole-mothership | `space/blackhole/**`, `space/mothership/**` |
| missiles | `guided/**` |
| modeler-3d | `assets/skyforce/objects/<les 6 nouveaux modèles>`, `tools/blender/**`, `docs/CREDITS-MODELS.md` |
| textures | `textures/item/<6 icônes>`, `textures/effect/space/**` |
| sound | `assets/skyforce/sounds/**` (nouveaux fichiers), les entrées V5 de `sounds.json`, `docs/CREDITS-SOUNDS.md` |
| data | lang fr_fr/en_us, `models/item`, recettes, `docs/RECIPES.md`, `docs/CONTROLES.md` |

Retouches minimales faites par l'architecte hors de ses dossiers (pour `explosionScale` et la réutilisation) :
`util/SkyExplosions`, `bombs/{BombEffectEntity,ThermobaricBehavior,SingularityBehavior,BlockBudget,EllipsoidCursor}`,
`orbital/{OrbitalStrikeEntity,OrbitalRemoteItem}`, `orbital/client/OrbitalVisuals`,
`strike/AirstrikeRemoteItem`, `strike/client/AirstrikeCinematic`, `weapon/client/BBProjectileRenderer` (helper
`renderModel`).
