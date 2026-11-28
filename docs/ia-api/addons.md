# Existing Immersive Aircraft addons as reference (Forge 1.20.1)

Target: `skyforce` addon (package `com.craftostudio.skyforce`) on Immersive Aircraft (IA) `1.5.0+1.20.1` Forge.

Every IA signature quoted below was checked against the shipped jar
(`scratchpad/ref/ia.jar`, javap JDK 17) unless marked *source-only*. The IA source branch `1.20.1`
(commit `df3d78a`, changelog head = `# 1.5.0`) matches the jar for every class used here.

---

## 1. Sources

| Addon | Repo / branch | Commit | Local clone | Code licence |
|---|---|---|---|---|
| Man of Many Planes (MoMP) | `https://github.com/Luke100000/Man-of-Many-Planes` branch `1.20.1` | `fad6c38` (2026-09-09) | `C:\Users\Sayan\AppData\Local\Temp\claude\89d6f6adfb8dfaf7\91ce9c38-0051-4ae7-b2fa-a419cb071c1d\scratchpad\ref\addons\man-of-many-planes` | Code **CC0**. Assets CC BY-NC-SA 4.0 (README). |
| Immersive Machinery (IM) | `https://github.com/Luke100000/ImmersiveMachinery` branch `1.20.1` | `7ed648f` (2026-09-09) | `...\scratchpad\ref\addons\immersive-machinery` | GPL-3.0 (`LICENSE`). Read it for patterns. Do not copy code. |

Other branches exist on both repos (`1.19.2`/`1.21.1`/`26.1.2`/`26.2`). A GitHub search found no other public IA addon.

### References inside IA
* `ia-src/gradle.properties`: `man_of_many_planes_version=1.20.1-SNAPSHOT`, `immersive_machinery=1.20.1-SNAPSHOT`.
* `ia-src/fabric/build.gradle:49-50`: the only use. Both are **commented-out** `modRuntimeOnly` lines, used for dev testing.
* `ia-src/README.md:20-33`: the "addon" section. It lists `InventoryVehicleEntity`, `VehicleStat`, `VehicleInventoryDescription`, `SlotRenderer`, `JsonConfig`, `NetworkHandler` and `Registration`, and links both addons.
* `grep -ri "man_of_many_planes|immersive_machinery|machinery"` over all IA `.java`/`.json` finds **no compat code**. IA knows nothing about its addons. Everything goes through public IA registries.

---

## 2. How they declare the IA dependency

Both use **Architectury Loom multi-project** builds (`common/`, `fabric/`, `forge/`). We use a **ForgeGradle MDK** (`scratchpad/ref/mdk.zip`, FG `[6.0,6.2)`, forge `47.3.0`), so section 2.3 translates the setup.

### 2.1 MoMP
* `gradle.properties`: `immersive_aircraft_version=1.3.3+1.20.1`, `forge_version=47.2.20`.
  **MoMP's code still compiles against 1.3.3.** All IA members it uses still exist in 1.5.0 (verified, §4).
* `build.gradle` repositories: `maven { url "https://maven.conczin.net/Artifacts" }`.
* `common/build.gradle`: `modImplementation("net.conczin:immersive_aircraft:${rootProject.immersive_aircraft_version}+common")`
* `forge/build.gradle`: `modImplementation("net.conczin:immersive_aircraft:${rootProject.immersive_aircraft_version}+forge")`
* `forge/mods.toml` is the template. `afterEvaluate` copies it to `src/main/resources/META-INF/mods.toml` and substitutes `@LOADER_MAJOR@` and similar tokens:
  ```toml
  [[dependencies.man_of_many_planes]]
  modId = "immersive_aircraft"
  mandatory = true
  versionRange = "[1.1.0,)"
  ordering = "NONE"
  side = "BOTH"
  ```
* `forge/src/main/resources/pack.mcmeta`: `pack_format 10`, `forge:resource_pack_format 9`, `forge:data_pack_format 10`.
* Mixin configs are empty (`man_of_many_planes.mixins.json`).

### 2.2 IM
* `gradle.properties`: `immersive_aircraft_version=1.20.1-SNAPSHOT`, `forge_version=47.0.3`.
* `forge/build.gradle`:
  ```groovy
  forgeRuntimeLibrary 'org.mariuszgromada.math:MathParser.org-mXparser:5.2.1'
  modImplementation("net.conczin:immersive_aircraft:${immersive_aircraft_version}+forge")
  ```
  IA's bbmodel animation code needs **mXparser** at runtime (`BBAnimationVariables.REGISTRY` is a `Map<String, org.mariuszgromada.math.mxparser.Argument>`). It is not on the dev classpath automatically.
* `forge/src/main/resources/META-INF/mods.toml`:
  ```toml
  [[dependencies.immersive_machinery]]
  modId = "immersive_aircraft"
  mandatory = true
  versionRange = "[1.2.0,)"
  ordering = "AFTER"
  side = "BOTH"
  ```
  `ordering = "AFTER"` matters because IM registers from its **mod constructor** (§3).
* Access widener `immersive_machinery.accessWidener` (`ServerPlayer.containerCounter`, `nextContainerCounter`). The IA jar ships the same as an AT (`META-INF/accesstransformer.cfg`: `public ...ServerPlayer f_8940_` / `m_9217_()V`). We only need our own AT if *our* code opens container menus manually.

### 2.3 Translation to our ForgeGradle MDK (verified facts plus untested recommendation)
Verified on `maven.conczin.net`:
* The artifact `net.conczin:immersive_aircraft:1.5.0+1.20.1+forge` exists. Its jar is byte-identical in size (2,441,036 B) to our `ia.jar`, so it is the **SRG/production** jar.
* Its POM declares `mezz.jei:jei-1.20.1-forge-api:15.2.0.27` (compile) and `me.shedaniel:RoughlyEnoughItems-forge:12.0.684` (runtime). **Use `transitive = false`.**
* The jar Jar-in-Jars mXparser (`META-INF/jarjar/metadata.json`: `org.mariuszgromada.math:MathParser.org-mXparser` `[5.2.1,)`, at `META-INF/jars/MathParser.org-mXparser-5.2.1.jar`).
* The jar has mixins (`immersive_aircraft.mixins.json`, refmap `immersive_aircraft-common-refmap.json` in SRG).

Recommended `build.gradle` additions (not executed here):
```groovy
repositories { maven { url "https://maven.conczin.net/Artifacts" } }
dependencies {
    implementation fg.deobf("net.conczin:immersive_aircraft:1.5.0+1.20.1+forge") { transitive = false }
    minecraftLibrary "org.mariuszgromada.math:MathParser.org-mXparser:5.2.1"   // IM needed this in dev
}
minecraft { runs { configureEach {
    property 'mixin.env.remapRefMap', 'true'
    property 'mixin.env.refMapRemappingFile', "${projectDir}/build/createSrgToMcp/output.srg"
} } }
```
The two mixin properties let IA's SRG refmap work in an official-mappings dev run. If the jar is put in `libs/` instead, use `flatDir` + `fg.deobf("blank:ia:1.5.0")` or similar.

Our mods.toml should copy IM, not MoMP:
`modId="immersive_aircraft"`, `mandatory=true`, `versionRange="[1.5.0,)"`, `ordering="AFTER"`, `side="BOTH"`.

---

## 3. Bootstrap and registration on Forge (the critical part)

IA's Forge glue (`ia-src/forge/src/main/java/immersive_aircraft/forge/CommonForge.java`) installs its platform impls in a **static initializer**:
```java
static { Main.MOD_LOADER = "forge"; new RegistrationImpl(); new NetworkHandlerImpl(); new CobaltFuelRegistryImpl(); }
```
`immersive_aircraft.cobalt.registration.Registration` (jar-verified):
```java
public static <T extends Entity> void register(EntityType<T>, EntityRendererProvider<T>);        // -> EntityRenderers.register
public static <T> Supplier<T> register(Registry<? super T>, ResourceLocation, Supplier<T>);       // -> DeferredRegister
public static void registerDataLoader(String, PreparableReloadListener);    // id is Main.locate(...), i.e. IA namespace
public static void registerResourceLoader(String, PreparableReloadListener);
```
`forge/.../RegistrationImpl.java` keeps one `DeferredRegister` per **namespace × registry**. On first use it calls `def.register(FMLJavaModLoadingContext.get().getModEventBus())`.

That leads to two rules:
1. **Call `Registration.register(...)` while *our* mod is the active loading context** (our `@Mod` constructor, as in IM). If you call it elsewhere, the DeferredRegister attaches to whichever mod bus is active.
2. **IA's `CommonForge` must be class-initialised first.** Otherwise `Registration.INSTANCE` is null and you get an NPE. IM relies on `ordering="AFTER"`. On Fabric, IM forces it explicitly with `new immersive_aircraft.fabric.CommonFabric();` in `fabric/.../CommonFabric.java:103`.

How each addon does it:
* **IM** (`forge/src/main/java/immersive_machinery/forge/CommonForge.java`): the constructor calls `Common.init(); Items.bootstrap(); Sounds.bootstrap(); Entities.bootstrap(); Messages.loadMessages();`. The `bootstrap()` methods are no-ops whose only job is to class-load the `interface Items/Entities/Sounds`, whose static fields call `Registration.register`. It then registers its own `DeferredRegister<CreativeModeTab>` on the mod bus.
* **MoMP** (`forge/.../ManOfManyPlanesForge.java`): a `@SubscribeEvent onRegistryEvent(RegisterEvent)` with a `registered` guard calls `ManOfManyPlanes.init()`. This is lazy: it adds DeferredRegisters while RegisterEvents are already being dispatched. It works only because the first RegisterEvent (sound events) fires before items and entity types. Fragile. **Do not copy.**

For a Forge-only addon, plain Forge `DeferredRegister`s are equally valid, because `Registration` is only a thin wrapper. IA classes work with any registry source. Only `Registration.register(EntityType, EntityRendererProvider)` adds anything, and Forge's `EntityRenderersEvent.RegisterRenderers` replaces it.

Client side:
* MoMP `ManOfManyPlanesForgeClient`: `@SubscribeEvent setup(EntityRenderersEvent.RegisterRenderers)` → `Registration.register(TYPE.get(), Renderer::new)`.
* IM `ClientForge`: `FMLClientSetupEvent` → `event.enqueueWork(Client::init)`. Also `EntityRenderersEvent.RegisterRenderers` → `Renderer.bootstrap()`, and `RegisterKeyMappingsEvent` → `KeyBindings.list.forEach(event::register)`.
* IA itself registers renderers in `FMLClientSetupEvent` and item colours in `RegisterColorHandlersEvent.Item` (`ia-src/forge/.../ClientForge.java`).

---

## 4. Entity subclassing

Hierarchy (jar): `Entity` → `VehicleEntity` → `DyeableVehicleEntity` → `InventoryVehicleEntity` → `EngineVehicle` → `AircraftEntity` → `AirplaneEntity` / `Rotorcraft`.

Constructors (jar):
```java
public EngineVehicle(EntityType<? extends EngineVehicle>, Level, boolean canExplodeOnCrash)
public AircraftEntity(EntityType<? extends AircraftEntity>, Level, boolean)
public AirplaneEntity(EntityType<? extends AircraftEntity>, Level, boolean)
public Rotorcraft(EntityType<? extends AircraftEntity>, Level, boolean)
```
Abstract in `VehicleEntity`: `protected abstract void updateVelocity();` and `protected abstract void updateController();`. `AircraftEntity` implements both. `EngineVehicle` implements **neither**.

### 4.1 MoMP: fixed-wing planes extend `AirplaneEntity`
Files: `common/src/main/java/net/conczin/man_of_many_planes/entity/EconomyPlaneEntity.java` and `ScarletBiplaneEntity.java`.
```java
public class ScarletBiplaneEntity extends AirplaneEntity {
    public ScarletBiplaneEntity(EntityType<? extends AircraftEntity> entityType, Level world) { super(entityType, world, true); }
    @Override public Item asItem()                 // VehicleEntity: public Item asItem()   -> our item supplier .get()
    @Override public List<Trail> getTrails()       // AircraftEntity: public List<Trail> getTrails()  (own List.of(new Trail(40),...))
    @Override public void tick()                   // super.tick(); client-only trails + LARGE_SMOKE particles
    @Override public double getZoom()              // VehicleEntity: public double getZoom()  (3rd-person camera distance)
    @Override public int getDefaultDyeColor()      // DyeableVehicleEntity: public int getDefaultDyeColor()  (0xEF2323)
}
```
Helpers used (jar, VehicleEntity):
* `protected Vector4f transformPosition(Matrix4f, float, float, float)`
* `protected Vector3f transformVector(Matrix3f, float, float, float)`
* `public Matrix4f getVehicleTransform()`
* `public Matrix3f getVehicleNormalTransform()`
* `public boolean isWithinParticleRange()`
* `protected static final Vector4f ZERO_VEC4`
* `public final InterpolatedFloat pressingInterpolatedX`

Also `EngineVehicle.getEnginePower()`.

**1.5.0 note:** trails are data-driven now. `VehicleData` parses an optional `"trails"` array (`{x,y,z,size,rotate,gray,length}`), and `AircraftEntity` has `private List<Trail> trails` and `recordTrail(Matrix4f,int,TrailDescriptor)`. MoMP's manual trail code is a pre-1.5 leftover. For new aircraft, put trails in the JSON (see IA `biplane.json`) and **do not override `getTrails()`**.

### 4.2 IM: ground, water and drone machines extend `EngineVehicle` via `MachineEntity`
`common/src/main/java/immersive_machinery/entity/MachineEntity.java` is the **ground-vehicle template**:
```java
public abstract class MachineEntity extends EngineVehicle {
    public MachineEntity(EntityType<? extends MachineEntity> t, Level w, boolean canExplodeOnCrash) { super(t, w, canExplodeOnCrash); }
    @Override public void tick()                    // roll: onGround -> setZRot(roll*0.9f); airborne -> -pressingX*ROLL_FACTOR*speed; then super.tick()
    @Override protected void updateController()     // engine always on, yaw from A/D, forward thrust only when onGround()
    protected float getSpeed()                      // pow(getEnginePower(),2) * ENGINE_SPEED
    @Override protected void updateVelocity()       // friction/gravity/decay
    public ItemStack addItem(ItemStack)             // inventory helper (uses Container API of InventoryVehicleEntity)
}
```
Subclasses:
* `TunnelDigger extends MachineEntity`: tracked mining vehicle with a pilot. **This is the tank analogue.**
* `Copperfin extends MachineEntity`: submarine. Overrides `worksUnderWater()`, `getGravity()`, `getForwardDirection()`/`getRightDirection()`, and passenger add/remove.
* `NavigatingMachine extends MachineEntity`: pilotless, AI-driven. It holds `PilotNavigator`, which wraps a vanilla `PathFinder` with `WalkNodeEvaluator`/`FlyNodeEvaluator` and a dummy `Bee` mob. Used by `RedstoneSheep` (ground walker) and `BambooBee` (flyer). This is a usable pattern for AI ground vehicles and drones.

---

## 5. How ground movement works (IM `TunnelDigger` / `MachineEntity`)

The pipeline comes from IA `VehicleEntity.tick()` (`ia-src/common/.../entity/VehicleEntity.java:395-475`):
1. If there are passengers, `tickPilot()` runs on the **local pilot client**. It reads `KeyBindings.left/right/up/down/forward/backward`, or `push/pull` when `useAirplaneControls()` is true, and calls `public void setInputs(float x, float y, float z)`. That sets `protected float movementX/movementY/movementZ`.
2. `super.tick()` runs the vanilla Entity tick.
3. `if (isControlledByLocalInstance()) { updateVelocity(); [applyBoost()]; updateController(); move(MoverType.SELF, getDeltaMovement()); }`. **Physics is client-authoritative for the pilot.** Other clients interpolate (`handleClientSync`).
4. `pressingInterpolatedX/Y/Z.update(movementX/Y/Z)` smooths the inputs. Physics reads `.getSmooth()`.

`MachineEntity.updateController()` (IM, quoted logic):
```java
setEngineTarget(1.0f);                                                   // EngineVehicle: public void setEngineTarget(float)
setYRot(getYRot() - getProperties().get(VehicleStat.YAW_SPEED) * pressingInterpolatedX.getSmooth());
if (onGround()) {
    Vector3f direction = getForwardDirection();                          // VehicleEntity: public Vector3f getForwardDirection()
    float speed = getSpeed() * pressingInterpolatedZ.getSmooth();
    setDeltaMovement(getDeltaMovement().add(toVec3d(direction.mul(speed))));   // public Vec3 toVec3d(Vector3f)
}
```
`MachineEntity.updateVelocity()`:
```java
float decay = 1.0f - getProperties().get(VehicleStat.FRICTION);
float gravity = getGravity();                                // VehicleEntity: protected float getGravity()  (-0.04f, ad_astra aware)
if (wasTouchingWater) { gravity *= 0.25f; decay = 0.9f; }
else if (onGround()) { decay = getProperties().get(VehicleStat.GROUND_FRICTION); }
float hd = getProperties().get(VehicleStat.HORIZONTAL_DECAY), vd = getProperties().get(VehicleStat.VERTICAL_DECAY);
Vec3 v = getDeltaMovement();
setDeltaMovement(v.x * decay * hd, v.y * decay * vd + gravity, v.z * decay * hd);
float rf = decay * getProperties().get(VehicleStat.ROTATION_DECAY);
pressingInterpolatedX.decay(0.0f, 1.0f - rf); pressingInterpolatedZ.decay(0.0f, 1.0f - rf);
```
`TunnelDigger` extras:
* `setMaxUpStep(1.1f or 0.55f)` in `tick()` to climb blocks.
* `isPushedByFluid()` returns false.
* Client-side `updateController()` snaps yaw to 90° and centres on a block when idle.
* It sends `TunnelDiggerControlsUpdate` (c2s) when drill state changes.
* `getDismountLocationForPassenger` tries rear, sides, then front.
* `isTrackMoving()` = `getSpeedVector().lengthSqr() > 1e-5` drives track animation.
* `setAnimationVariables(float)` writes `BBAnimationVariables.set("drill", ...)`.
* `getEngineSound()` swaps between two sounds.

Vehicle JSON for the ground stats: `data/immersive_machinery/aircraft/tunnel_digger.json`.
* `properties`: `durability 4`, `drillingSpeed 8` (a custom stat), `fuel 3.0`, `yawSpeed 7.0`, `engineSpeed 0.1`, `verticalSpeed 0.025`, `rollFactor 5.0`, `mass 5.0`, `groundFriction 0.8`.
* `boundingBoxes: []` uses only the EntityType hitbox (`sized(2.8f, 2.8f)`).
* The directory is still called `aircraft/`, even for ground machines.

**Implications for skyforce tanks and cars:**
* Extend `EngineVehicle` (not `AircraftEntity`) and implement `updateController()`/`updateVelocity()` like `MachineEntity`.
* Add turret yaw/pitch through IA's built-in animation variables `turret_yaw`/`turret_pitch` (registered in `BBAnimationVariables`), or through your own.
* A mouse-aim mode can override `tickPilot`'s result by calling `setInputs(...)` (public) from our client tick. `tickPilot` itself is `private`.

---

## 6. Items

Jar signatures:
```java
public class VehicleItem extends DescriptionItem {
  public VehicleItem(Item.Properties, VehicleItem.VehicleConstructor);
  public VehicleItem(Item.Properties, VehicleItem.VehicleConstructor, boolean onWater);   // onWater: raycast hits fluids
}
public interface VehicleItem.VehicleConstructor { VehicleEntity create(Level); }
public class AircraftItem extends VehicleItem { public AircraftItem(Item.Properties, AircraftItem.AircraftConstructor); }
public interface AircraftItem.AircraftConstructor extends VehicleConstructor { AircraftEntity create(Level); }
public class DyeableAircraftItem extends AircraftItem implements DyeableLeatherItem { public DyeableAircraftItem(Item.Properties, AircraftItem.AircraftConstructor); }
public class WeaponItem extends DescriptionItem { public WeaponItem(Item.Properties, WeaponMount.Type); public WeaponMount.Type getMountType(); }
public interface immersive_aircraft.Items {
  List<Supplier<Item>> items;                        // feeds IA's creative tab (getSortedItems)
  static Supplier<Item> register(String, Supplier<Item>);   // registers under immersive_aircraft namespace: do NOT use for our items
  static Item.Properties baseProps();
}
```
* MoMP (`ManOfManyPlanes.java`): `new DyeableAircraftItem(baseProps().stacksTo(1), world -> new ScarletBiplaneEntity(SCARLET_BIPLANE_ENTITY.get(), world))`. It registers with its own namespace through `Registration.register(BuiltInRegistries.ITEM, locate(name), item)`, then calls `Items.items.add(register)` so the item shows in **IA's** creative tab.
* IM (`Items.java`): `MachineryItem extends VehicleItem` (an empty subclass), built with `new Item.Properties().stacksTo(1)`. IM has its own creative tab and keeps its own `List<Supplier<Item>> items`.
* `VehicleItem.use` (source): raycasts, calls `constructor.create(world)`, `setPos(hit)`, `setYRot(user.getYRot())`, then `addFreshEntity`.
* `DescriptionItem` adds the tooltip from lang key `getDescriptionId() + ".description"`, for example `item.skyforce.f16.description`.
* Item tint, MoMP way (`ManOfManyPlanesClient`): a static block calls `ItemColors.ITEM_COLORS.put(item.get(), getDyeColor(0xEF2323))`. Signatures: `public static Map<Item, ItemColor> ITEM_COLORS`, `public static Map<Supplier<Item>, ItemColor> ITEM_COLOR_PROVIDERS`, `public static ItemColor getDyeColor(int)`. IA reads these maps in **its own** `RegisterColorHandlersEvent.Item` handler. There is a timing risk if the put happens later. For Forge-only, subscribe our own `RegisterColorHandlersEvent.Item` and call `event.register(ItemColors.getDyeColor(c), item)`.

---

## 7. Entity types

Both addons use identical code (`ManOfManyPlanes.java` / IM `Entities.java`):
```java
static <T extends Entity> Supplier<EntityType<T>> register(String name, EntityType.Builder<T> builder) {
    ResourceLocation id = new ResourceLocation(MOD_ID, name);
    return Registration.register(BuiltInRegistries.ENTITY_TYPE, id, () -> builder.build(id.toString()));
}
EntityType.Builder.of(ScarletBiplaneEntity::new, MobCategory.MISC).sized(2.25f, 3.5f).clientTrackingRange(12).fireImmune()
```
The entity-type id is the data key. `VehicleEntity` sets `identifier = BuiltInRegistries.ENTITY_TYPE.getKey(getType())` and looks up `VehicleDataLoader.get(identifier)`. So `skyforce:f16` reads `data/skyforce/aircraft/f16.json`.

---

## 8. Renderers

Jar signatures:
```java
abstract class VehicleEntityRenderer<T extends VehicleEntity> extends EntityRenderer<T> {
  protected abstract ModelPartRenderHandler<T> getModel(T);
  protected abstract ResourceLocation getModelId();                 // bbmodel id
  public void renderOptionalObject(String, BBModel, MultiBufferSource, T, PoseStack, int, float);
}
abstract class DyeableVehicleEntityRenderer<T extends DyeableVehicleEntity> {
  public void renderDyed(BBModel, BBObject, MultiBufferSource, T, PoseStack, int light, float time, boolean highlight, boolean hideWhenUndyed);
  public void renderUndyed(BBModel, BBObject, MultiBufferSource, T, PoseStack, int, float);
}
abstract class InventoryVehicleRenderer<T extends InventoryVehicleEntity> extends DyeableVehicleEntityRenderer<T>   // banners, sails
abstract class AircraftEntityRenderer<T extends AircraftEntity> extends InventoryVehicleRenderer<T> {
  protected abstract ModelPartRenderHandler<T> getModel(AircraftEntity);    // note: param is AircraftEntity, not T
}
class ModelPartRenderHandler<T extends Entity> {
  add(String, ModelPartRenderer.AnimationConsumer<T>);   // void run(T, float yaw, float tickDelta, PoseStack)
  add(String, ModelPartRenderer.RenderConsumer<T>);      // void run(BBModel, BBObject, MultiBufferSource, T, PoseStack, int light, float time, ModelPartRenderHandler<T>)
  add(String, AnimationConsumer<T>, RenderConsumer<T>);
}
BBModelRenderer: public static <T extends VehicleEntity> void renderObject(BBModel, BBObject, PoseStack, MultiBufferSource, int, float, T, ModelPartRenderHandler<T>, float r, float g, float b, float a);
```
Usage:
* **MoMP** `ScarletBiplaneEntityRenderer extends AircraftEntityRenderer<ScarletBiplaneEntity>`:
  * `private static final ResourceLocation ID = locate("scarlet_biplane")`
  * `getModelId()` returns `ID`
  * `getModel(AircraftEntity)` returns a handler that maps bone names `"dyed_body"`/`"dyed_body_highlights"` to `renderDyed(...)`.
* **MoMP** `EconomyPlaneEntityRenderer`:
  * An `AnimationConsumer` on `"engine_block"` adds vibration via `matrixStack.translate`.
  * A `RenderConsumer` on `"belt"` picks one child frame of a `BBBone` and calls `renderObject(...)`.
* **IM** `MachineryRenderer<T extends MachineEntity> extends InventoryVehicleRenderer<T>`, used for non-aircraft vehicles. `TunnelDiggerRenderer`:
  * Implements `getModel(T)`.
  * Sets `this.shadowRadius = 1.5f`.
  * Does frame-swap animation by naming objects `right_track_anim_0..3` and calling `renderOptionalObject("right_track_anim_" + (moving ? tickCount % 4 : 0), ...)`.

How a bone name maps to custom code: `ModelPartRenderHandler` keys are matched against bbmodel object and bone names.

---

## 9. Sounds

IM `Sounds.java`:
```java
static Supplier<SoundEvent> register(String name) {
    ResourceLocation id = Common.locate(name);
    return Registration.register(BuiltInRegistries.SOUND_EVENT, id, () -> SoundEvent.createVariableRangeEvent(id));
}
```
* `assets/immersive_machinery/sounds.json` has entries like `"tunnel_digger": {"sounds":[{"name":"immersive_machinery:tunnel_digger","attenuation_distance":24}]}`.
* Files live at `assets/immersive_machinery/sounds/*.ogg`.
* Hooks in `EngineVehicle` (jar): `protected SoundEvent getEngineStartSound()`, `protected SoundEvent getEngineSound()`, `protected float getEngineVolume()`, `protected float getEnginePitch()`, `protected float getEngineReactionSpeed()`.

MoMP adds no sounds, so it inherits IA's engine sounds.

---

## 10. Assets and data under the addon's own namespace

### 10.1 bbmodel location and namespace (IA `resources/BBModelLoader.java`)
* A client **resource** reload listener calls `listResources("objects", path ends ".bbmodel")`. The id is `<namespace>:<path minus "objects/" and ".bbmodel">`.
* So `assets/skyforce/objects/f16.bbmodel` becomes `skyforce:f16`, which is what `getModelId()` returns.
* Subfolders work: `objects/jets/f16.bbmodel` becomes `skyforce:jets/f16`.
* Texture (`BBTexture`): if the bbmodel texture `name` contains `:`, it is used as a full ResourceLocation. Otherwise it resolves to `<bbmodel namespace>:textures/entity/<name>`. Example: `economy_plane.png` resolves to `man_of_many_planes:textures/entity/economy_plane.png`.
* **Name the texture in Blockbench exactly like the png.**
* Formats seen: MoMP uses `meta.model_format "modded_entity"`, IM uses `"free"`. Both are format_version 4.10 with `box_uv`.
* Animation: one looping animation named `"animation"` whose keyframes are **mXparser expressions** over registered variables. Examples: `variable.engine_rotation * 50` on `prop`, `pressing_interpolated_x * 60` on `controller_x`, `variable.drill * 1.7`.
* IA's built-in variables (`BBAnimationVariables`): `time, engine_rotation, pressing_interpolated_x/y/z, yaw, pitch, roll, velocity_x/y/z, turret_yaw, turret_pitch, turret_cooldown, balloon_pitch, balloon_roll, chest, ...`.
* Custom variables: `BBAnimationVariables.register(String)` at init (IM `Common.init()`), then `BBAnimationVariables.set(String, float)` inside an `@Override public void setAnimationVariables(float tickDelta)` that calls `super` first.

### 10.2 Vehicle stat JSON (`data/<ns>/aircraft/<entity_id>.json`, IA `data/VehicleDataLoader` + `entity/misc/VehicleData.java`)
* Required keys: `properties` (object), `inventorySlots`, `weaponMounts`, `passengerPositions`, `boundingBoxes` (arrays). Each is read with `getAsJsonArray(...).forEach`, so a missing key causes an NPE.
* Optional key: `trails`.
* `properties`: any registered `VehicleStat` name. A missing stat falls back to `stat.defaultValue()`.
* `weaponMounts[i]` binds to the i-th `"weapon"` slot, in order (`weaponSlots.remove(0)`). **There must be ≥ as many weapon slots as weaponMounts entries.**
  * Keys are `WeaponMount.Type` names `ROTATING` / `FRONT` / `DROP`.
  * Each mount is `{x,y,z[,yaw,pitch,roll][,blocking]}` (MoMP uses `"roll": 180`).
* `passengerPositions[n]`: the seat layout when n+1 passengers are aboard. The first seat is the pilot.
* `inventorySlots`: `{"type": "...", "x": .., "y": ..}`. Inventory slots also take `"cols"`, `"rows"`, and `"boxed": true` (IM).
  * Built-in types: `inventory`, `boiler`, `weapon`, `upgrade`, `booster`, `banner`, `dye`.
  * Custom types are allowed (IM `im_shards`, `im_filter`).
* Examples:
  * MoMP `data/man_of_many_planes/aircraft/scarlet_biplane.json`: 2 weapon slots, 2 weaponMounts entries, 14 bounding boxes.
  * IM `data/immersive_machinery/aircraft/tunnel_digger.json`.

### 10.3 Upgrade JSON (`data/<ns>/aircraft_upgrades/<item_path>.json`, IA `data/UpgradeDataLoader.java`)
* The file id is the **item id** (`BuiltInRegistries.ITEM.containsKey(identifier)`, otherwise "There is no item ... to make it an upgrade!" is logged).
* The body is a map of `statName -> modifier`. Examples: IM `diamond_drill.json` = `{"drillingSpeed": 0.4}`, IA `nether_engine.json` = `{"engineSpeed": 0.4, "fuel": 0.3}`.
* The upgrade item is a **plain `Item`** (IM `IRON_DRILL = register("iron_drill", () -> new Item(new Item.Properties().stacksTo(8)))`).
* IM ships `iron_drill` as an item with **no** upgrade JSON. It is a crafting ingredient only.

### 10.4 Other files
* Item models: `assets/<ns>/models/item/<id>.json`, `parent: item/generated`.
  * Dyeable items use 2 layers. MoMP: `layer0: man_of_many_planes:item/economy_plane_color` (tinted), `layer1: man_of_many_planes:item/economy_plane`.
* Lang (`assets/<ns>/lang/en_us.json`): `item.<ns>.<id>`, `item.<ns>.<id>.description`, `entity.<ns>.<id>`. IM adds `itemGroup.<ns>.<ns>_tab`, `key.<ns>.horn`, `gui.<ns>.slot.<slotType>`.
* Recipes: `data/<ns>/recipes/<id>.json` (vanilla `crafting_shaped`, using IA parts `immersive_aircraft:hull|engine|propeller|sail|industrial_gears`).
* Advancement that unlocks recipes: MoMP `data/man_of_many_planes/advancements/misc/expanded_aircraftery.json` (`parent minecraft:recipes/root`, rewards.recipes, `inventory_changed iron_ingot`).
* Tag: IM `data/immersive_machinery/tags/item/machinery.json`. That path is singular `item`. Vanilla 1.20.1 reads `tags/items/`, so as written this file is **not loaded by vanilla on 1.20.1**. Use `tags/items/`.

---

## 11. Extension registries used (custom stats, slots, GUI, network, keys)

All signatures below are jar-verified.

* **Custom stat:** `public static VehicleStat VehicleStat.register(String name, boolean positive, float defaultValue)`. IM: `DRILLING_SPEED = register("drillingSpeed", true, 1.0f)`. Read it with `getProperties().get(Common.DRILLING_SPEED)`, where `VehicleProperties.get(VehicleStat)` returns a float.
  * Built-ins include `engineSpeed, verticalSpeed, yawSpeed, pitchSpeed, pushSpeed, brakeFactor, acceleration, durability, fireResistance, fuel, friction, glideFactor, lift, rollFactor, groundPitch, stabilizer, wind, mass, hud, dials, groundFriction, waterFriction, lavaFriction, rotationDecay, horizontalDecay, verticalDecay`.
* **Custom slot type:** `public static String VehicleInventoryDescription.registerSlotType(String, SlotDescription.SlotDescriptionFactory, SlotDescription.SlotDescriptionDecoder)`.
  * IM: `registerSlotType("im_shards", (type, index, x, y, json) -> new IngredientSlotDescription(type, index, x, y, json, Ingredient.of(Items.AMETHYST_SHARD), 64), IngredientSlotDescription::new)`.
  * Read slot contents with `public List<ItemStack> getSlots(String)`.
* **Slot renderer (client):** `SlotRenderer.register(String type, SlotRenderer.Renderer)`. See IM `MachinerySlotRenderer.render(VehicleScreen, GuiGraphics, SlotDescription, int, int, float)`.
* **Custom vehicle GUI (client):** `VehicleScreenRegistry.register(Class<?>, OpenGuiRequestHandler)`. The handler is `void handle(InventoryVehicleEntity, LocalPlayer, OpenGuiRequest)`.
  * IM `Client.java` builds `(VehicleScreenHandler) vehicle.createMenu(message.getSyncId(), inv, player)`, then `new TunnelDiggerScreen(...) extends VehicleScreen`, then `client.setScreen`.
  * Without registration, `VehicleScreenRegistry.DEFAULT` is used (MoMP).
* **Network:** `NetworkHandler.registerMessage(String namespace, Class<T>, Function<FriendlyByteBuf,T>)`. The Forge impl makes one `SimpleChannel` `<namespace>:main`, protocol "1".
  * `Message` requires `encode(FriendlyByteBuf)` and `receive(Player)`. The sender is the `ServerPlayer` for c2s.
  * Send with `sendToServer(Message)`, `sendToPlayer(Message, ServerPlayer)`, `sendToTrackingPlayers(Message, Entity)`.
  * Register in the mod constructor (IM `Messages.loadMessages()`).
* **Keybinds:** IM's own `KeyMapping`s (`key.immersive_machinery.horn`, GLFW_KEY_H, category = tab lang key) are registered via `RegisterKeyMappingsEvent`. They are polled with `consumeClick()` inside the client-side `updateController()`.
* **Mixins:** IM has 2 (Copperfin-specific `Entity.isEyeInFluid`, `LocalPlayer.getWaterVision`). MoMP has 0. Mixins are **not needed** for a basic vehicle addon.

---

## 12. Weapons

**Neither addon adds weapons.** MoMP only *mounts* IA weapons through the `weaponMounts` JSON plus `"weapon"` slots. IM has none. The IA API an addon would use (jar-verified, `ia-src/common/.../WeaponRegistry.java`, `WeaponRendererRegistry.java`):
```java
public static void WeaponRegistry.register(ResourceLocation itemId, WeaponRegistry.WeaponConstructor);
public interface WeaponConstructor { Weapon create(VehicleEntity, ItemStack, WeaponMount, int slot); }
public static WeaponConstructor WeaponRegistry.get(ItemStack)      // keyed by BuiltInRegistries.ITEM.getKey(stack.getItem())
public static void WeaponRendererRegistry.register(ResourceLocation itemId, WeaponRenderer<? extends Weapon>);
public SimpleWeaponRenderer(ResourceLocation modelId)             // the (String) ctor uses Main.locate, i.e. the IA namespace; use the RL ctor
public abstract class Weapon {
  public Weapon(VehicleEntity, ItemStack, WeaponMount, int);
  public abstract void tick(); public abstract void fire(Vector3f direction); public abstract void clientFire(int index);
  public <T extends VehicleEntity> void setAnimationVariables(T, float);
}
```
* IA registers its own weapons as `new WeaponItem(baseProps().stacksTo(1), WeaponMount.Type.ROTATING|FRONT|DROP)` in `Items.java`.
* The `"weapon"` slot accepts any `WeaponItem` subclass (`TypedSlotDescription(..., WeaponItem.class, 1)`).
* A weapon model is a bbmodel looked up through `BBModelLoader.MODELS.get(getModelId())`, so it goes in `assets/skyforce/objects/<weapon>.bbmodel`.
* Built-in implementations to study: `entity/weapon/{BulletWeapon, RotaryCannon, HeavyCrossbow, BombBay, Telescope, RotationalManager}`.

Pattern for skyforce:
1. Register a `WeaponItem` under `skyforce:`.
2. Call `WeaponRegistry.register(skyforce:id, MyWeapon::new)` (common).
3. Call `WeaponRendererRegistry.register(skyforce:id, new SimpleWeaponRenderer(skyforce:id))` (client).
4. Add weapon slots and `weaponMounts` to the vehicle JSON.

---

## 13. Minimal skyforce file list (Forge-only, mirrors IM structure plus MoMP simplicity)

```
build.gradle                        MDK + conczin maven + fg.deobf(IA 1.5.0 forge){transitive=false} + minecraftLibrary mXparser + mixin refmap props (§2.3)
gradle.properties                   mod_id=skyforce, mod_group_id=com.craftostudio.skyforce, forge 47.x
src/main/resources/META-INF/mods.toml   dependency immersive_aircraft mandatory, [1.5.0,), ordering="AFTER", side BOTH
src/main/resources/pack.mcmeta      pack_format 15 (1.20.1) or MoMP's 10 + forge keys
src/main/java/com/craftostudio/skyforce/
  Skyforce.java                     @Mod("skyforce"): ctor -> class-load registries (ModItems/ModEntities/ModSounds), register network messages,
                                    custom VehicleStat/slot types/BBAnimationVariables, WeaponRegistry.register(...), creative tab DeferredRegister
  ModEntities.java                  Registration.register(BuiltInRegistries.ENTITY_TYPE, rl, () -> EntityType.Builder.of(F16Entity::new, MobCategory.MISC).sized(w,h).clientTrackingRange(12).fireImmune().build(id))
                                    (or plain Forge DeferredRegister<EntityType<?>>)
  ModItems.java                     AircraftItem / DyeableAircraftItem for jets, VehicleItem for ground vehicles, WeaponItem for weapons, plain Item for upgrades;
                                    optionally immersive_aircraft.Items.items.add(supplier) to appear in IA's tab
  ModSounds.java                    SoundEvent.createVariableRangeEvent(rl)
  entity/F16Entity.java             extends AirplaneEntity: ctor(EntityType<? extends AircraftEntity>, Level){super(t,w,true)}; asItem(); getZoom(); [tick() particles]
  entity/GroundVehicleEntity.java   abstract extends EngineVehicle: updateController(), updateVelocity(), tick() roll, getSpeed()  (MachineEntity pattern §5)
  entity/TankEntity.java            extends GroundVehicleEntity: asItem(), getEngineSound(), setAnimationVariables(float), getDismountLocationForPassenger
  weapon/*.java                     extends Weapon (or IA BulletWeapon), registered by item id
  network/*.java                    extends immersive_aircraft.cobalt.network.Message (control-mode / missile lock packets)
  client/SkyforceClient.java        @EventBusSubscriber(value=CLIENT, bus=MOD): RegisterRenderers, RegisterKeyMappingsEvent, RegisterColorHandlersEvent.Item,
                                    FMLClientSetupEvent -> WeaponRendererRegistry.register, SlotRenderer.register, VehicleScreenRegistry.register
  client/render/F16Renderer.java    extends AircraftEntityRenderer<F16Entity>: getModelId()=skyforce:f16, getModel(AircraftEntity)
  client/render/TankRenderer.java   extends InventoryVehicleRenderer<TankEntity>: getModelId()=skyforce:tank, getModel(TankEntity)
src/main/resources/assets/skyforce/
  objects/f16.bbmodel, objects/tank.bbmodel, objects/<weapon>.bbmodel   (Blockbench; texture names == png names)
  textures/entity/f16.png, tank.png, <weapon>.png
  textures/item/*.png  (+ *_color.png for dyeable)
  models/item/<id>.json
  sounds.json, sounds/*.ogg
  lang/en_us.json      item.skyforce.<id>, item.skyforce.<id>.description, entity.skyforce.<id>, itemGroup.skyforce.*, key.skyforce.*
src/main/resources/data/skyforce/
  aircraft/<entity_id>.json         one per vehicle entity id (jets AND ground vehicles), all 5 required arrays
  aircraft_upgrades/<item_id>.json  stat modifiers for upgrade items
  recipes/<id>.json
  advancements/misc/<name>.json     optional recipe unlock
  tags/items/<name>.json            optional
```

---

## 14. Gotchas / risks

1. **Registration context.** `RegistrationImpl` binds DeferredRegisters to `FMLJavaModLoadingContext.get().getModEventBus()` at first call. Call it only from our constructor. Use `ordering="AFTER"` so IA's static init has run. The Fabric-only workaround (`new CommonFabric()`) shows that this is a real failure mode.
2. **MoMP's `RegisterEvent` bootstrap is fragile.** Do not copy it.
3. **IA's `Items.register` / `Registration.registerDataLoader` / `SimpleWeaponRenderer(String)` hard-code the IA namespace** (`Main.locate`). Use the `ResourceLocation` overloads or our own registration.
4. **Dev runtime needs mXparser** (IM adds `forgeRuntimeLibrary`) and the mixin refmap remap properties. Both are untested in our MDK.
5. **The maven POM pulls JEI/REI.** Use `transitive=false`.
6. **Vehicle JSON**: the five arrays are mandatory. `weaponMounts.length` must not exceed the number of `"weapon"` slots.
7. **1.5.0 data-driven trails.** Don't override `getTrails()` like MoMP (pre-1.5 code).
8. **Physics runs on the pilot client** (`isControlledByLocalInstance`). Server-only state (drill, missile lock) needs a c2s `Message`, as in `TunnelDiggerControlsUpdate`. Validate it server-side, because `receive` trusts the client.
9. The IM tag path `tags/item/` is the 1.21 layout. Use `tags/items/` on 1.20.1.
10. **Licensing.** MoMP code is CC0 and may be copied. IM is GPL-3.0, so reimplement its patterns rather than copying.
