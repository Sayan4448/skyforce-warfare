# skyforce on Immersive Aircraft 1.5.0 (Forge 1.20.1): implementation guide

This guide replaces the five reports in this folder where they disagree. It covers mod `skyforce`, package `com.craftostudio.skyforce`, Forge 47.3.0 with official mappings, against IA `1.5.0+1.20.1-forge`.

- The detail behind each section is in `entities-physics.md`, `weapons.md`, `rendering-models.md`, `registration-forge.md` and `addons.md`.
- Every IA signature below was checked against both the IA source (tag `1.5.0+1.20.1`, `ia-src/common/src/main/java/immersive_aircraft/`) and `ia.jar` with `javap` (see §0).
- Forge behaviour was checked in `forge-1.20.1-47.3.0-sources.jar` from the Gradle cache.
- **Nothing here was compiled or run in game.** Code blocks are skeletons built only from verified signatures.

---

## 0. Verification and errata

### 0.1 Signatures checked in source and jar (javap, JDK 17)

| # | Signature | Source file:line |
|---|---|---|
| 1 | `public void VehicleEntity.setInputs(float x, float y, float z)` | `entity/VehicleEntity.java:857` |
| 2 | `protected abstract void updateVelocity()`, `protected abstract void updateController()` | `VehicleEntity.java:582,588` |
| 3 | `public EngineVehicle(EntityType<? extends EngineVehicle>, Level, boolean canExplodeOnCrash)` | `entity/EngineVehicle.java:80` |
| 4 | `public AirplaneEntity(EntityType<? extends AircraftEntity>, Level, boolean canExplodeOnCrash)` | `entity/AirplaneEntity.java:12` |
| 5 | `protected void applyFriction()`, `public void clientFireWeapons(Entity)`, `public void fireWeapon(int slot, int index, Vector3f direction)` | `entity/InventoryVehicleEntity.java:292,413,424` |
| 6 | `public static void WeaponRegistry.register(ResourceLocation id, WeaponConstructor constructor)` | `WeaponRegistry.java:16` |
| 7 | `public Weapon(VehicleEntity, ItemStack, WeaponMount, int slot)`; abstract `tick()`, `fire(Vector3f)`, `clientFire(int)` | `entity/weapon/Weapon.java:15,46-50` |
| 8 | `public WeaponItem(Item.Properties, WeaponMount.Type)` | `item/WeaponItem.java:16` |
| 9 | `public VehicleItem(Item.Properties, VehicleConstructor, boolean onWater)` | `item/VehicleItem.java:36` |
| 10 | `protected abstract ModelPartRenderHandler<T> AircraftEntityRenderer.getModel(AircraftEntity)` | `client/render/entity/renderer/AircraftEntityRenderer.java:17` |
| 11 | `AnimationConsumer<T>.run(T entity, float yaw, float time, PoseStack)` | `client/render/entity/renderer/utils/ModelPartRenderer.java:15` |
| 12 | `public SimpleWeaponRenderer(ResourceLocation)`, `public static void BBAnimationVariables.register(String)`, `public static VehicleStat register(String, boolean, float)`, `public static <T extends Message> void NetworkHandler.registerMessage(String, Class<T>, Function<FriendlyByteBuf,T>)` | respective files |

All of these match exactly. In the jar, vanilla overrides carry SRG names (`tick` is `m_8119_`), so you must depend on IA through `fg.deobf`.

### 0.2 Contradictions between the reports, resolved

| Topic | Reports said | Ruling (evidence) |
|---|---|---|
| When to call IA's static registries | addons.md: from the mod constructor (IM style). registration-forge/weapons: in setup events | **Setup events, `enqueueWork`.** `ModStateProvider.java:54-57` declares CONSTRUCT as a `ParallelTransition`, and IA's registries are plain `HashMap`s. IA commit `fd80689` ("maybe fixed addon loading") exists for this race. |
| How content is registered | addons.md: `Registration.register` or `Items.items.add` | **Our own Forge `DeferredRegister`s.** IA recognises vehicles by `instanceof` plus the entity-type id, not by registration path. |
| `BBAnimationVariables.register` timing | rendering/weapons: in the mod constructor | **`FMLClientSetupEvent#enqueueWork`.** `ClientModLoader.java:79-82` runs `loadMods` (common and client setup) before the reload barrier. `BBModelLoader.apply` parses models and compiles expressions only after that barrier. Not run-tested. |
| `AnimationConsumer` third argument | addons.md: `tickDelta` | **Seconds:** `(gameTime % 24000 + tickDelta) / 20` (`VehicleEntityRenderer.java:62`). Weapon renderers, by contrast, get `tickDelta` (`InventoryVehicleRenderer.renderLocal`). |
| Mouse-aim injection | addons.md: call `setInputs` from a client tick | That gets overwritten. The private `tickPilot` calls `setInputs(...)` on every entity tick (`VehicleEntity.java:544-557`). **Override `setInputs` in the vehicle** (§9). |
| mXparser in dev | addons.md: always add `minecraftLibrary`. registration-forge: only if needed | **Only if `runClient` throws `NoClassDefFoundError: org/mariuszgromada/...`.** Two copies (JiJ plus library) can cause a duplicate-package error. IA's own dev build adds it with `forgeRuntimeLibrary` (`ia-src/forge/build.gradle:32`). |
| Network registration | addons.md: in the constructor | **Common setup** (`NetworkHandler.registerMessage("skyforce", ...)`). Forge locks channels only at `NETWORK_LOCK` (COMPLETE phase, `ForgeStatesProvider.java:27`). |
| Weapon-mount completeness | entities-physics did not mention it | **Every weapon slot needs all three of ROTATING, FRONT and DROP.** `VehicleData.populateWeaponMounts` pre-fills empty lists, so a missing type stores an empty `ArrayList`. The next tick, `weapon.get(0)` throws `IndexOutOfBoundsException` (`InventoryVehicleEntity.tick`). Every IA JSON defines all three. |
| Built-in slot types | registration-forge listed 6 | There are 8: `inventory, boiler, weapon, upgrade, booster, banner, dye, ingredient`. |

### 0.3 Gaps that blocked implementation, now filled from source
- The car (no report covered it): §5.
- The 360° tank turret: the turret gunner is clamped to ±105° by `VehicleEntity.copyEntityData` (`VehicleEntity.java:679`), which `positionRider` and `onPassengerTurned` call on **both** sides. Override it unconditionally (§4).
- Inventory sync: only slots `0 .. lastSyncIndex-1` ever reach clients. `lastSyncIndex` is the index of the last non-`inventory` slot (`SparseSimpleInventory.java:61-63`). If `lastSyncIndex == 0`, nothing syncs. The client then has no weapon and cannot fire, because `clientFire` runs on the client (§8).
- Remote players see no roll or control-surface motion: `pressingInterpolated*` updates only on the controlling side, and roll is not synced (§9.4).

---

## 1. build.gradle (FG6 MDK 47.3.0)

```groovy
repositories {
    exclusiveContent {
        forRepository { maven { name = 'Modrinth'; url = 'https://api.modrinth.com/maven' } }
        filter { includeGroup 'maven.modrinth' }
    }
}

dependencies {
    minecraft "net.minecraftforge:forge:${minecraft_version}-${forge_version}"
    // IA 1.5.0+1.20.1 FORGE. Use the Modrinth version id: the number "1.5.0+1.20.1" resolves to a Fabric jar.
    implementation fg.deobf('maven.modrinth:immersive-aircraft:aDUlOdzA')
    // Alternative with a sources jar: maven { url 'https://maven.conczin.net/Artifacts' } +
    //   implementation(fg.deobf('net.conczin:immersive_aircraft:1.5.0+1.20.1+forge')) { transitive = false }  // POM drags JEI/REI
    // Only if runClient throws NoClassDefFoundError org/mariuszgromada/...:
    // minecraftLibrary 'org.mariuszgromada.math:MathParser.org-mXparser:5.2.1'
}

minecraft {
    runs {
        configureEach {
            // IA ships an SRG mixin refmap (3 common + 11 client mixins, defaultRequire 1 = fatal if unmapped)
            property 'mixin.env.remapRefMap', 'true'
            property 'mixin.env.refMapRemappingFile', "${projectDir}/build/createSrgToMcp/output.srg"
            // keep the MDK's existing configureEach lines
        }
    }
}
```
- If `build/createSrgToMcp/output.srg` is missing on the first run, run `gradlew createSrgToMcp` once.
- You only need the Mixin Gradle plugin if skyforce adds its own mixins. Mixins that target IA classes need `remap = false`.

## 2. mods.toml dependency

```toml
[[dependencies.${mod_id}]]
    modId="immersive_aircraft"
    mandatory=true
    versionRange="[1.5.0,)"
    ordering="AFTER"
    side="BOTH"
```
- `pack.mcmeta`: keep the MDK's `"pack_format": 15`.
- `gradle.properties`: `mod_id=skyforce`, `mod_group_id=com.craftostudio.skyforce`.

## 3. Package layout

```
com.craftostudio.skyforce
  SkyForce.java                    @Mod: DeferredRegisters (ctor), commonSetup -> IA registries + messages
  registry/SkyEntities|SkyItems|SkySounds|SkyTabs.java
  entity/jet/F16Entity.java        extends immersive_aircraft.entity.AirplaneEntity
  entity/ground/GroundVehicleEntity.java  abstract, extends immersive_aircraft.entity.EngineVehicle
  entity/ground/TankEntity|CarEntity|AntiAirEntity|ArtilleryEntity.java
  entity/projectile/MissileEntity|ShellEntity.java   extends immersive_aircraft.entity.bullet.BulletEntity
  entity/projectile/FlareEntity.java                 extends vanilla ThrowableProjectile (NOT BulletEntity)
  weapon/JetGun|BombRack|MissileLauncher|FlareLauncher|OrbitalStrike|TankCannon.java  extend BulletWeapon / Weapon
  control/ControlMode.java         common: public static boolean mouseAim; selected weapon group
  network/*.java                   extends immersive_aircraft.cobalt.network.Message
  config/SkyConfig.java            ForgeConfigSpec SERVER (balance, synced)
  client/SkyForceClient.java       MOD bus: renderers, keys, overlays, item colours, client setup
  client/ClientEvents.java         FORGE bus: ClientTickEvent -> key handling
  client/render/*Renderer.java, client/hud/SkyHud.java, client/sound/JetLoopSound.java
resources/assets/skyforce/objects/*.bbmodel, textures/entity/*.png, textures/item/*.png, models/item/*.json,
          lang/en_us.json, sounds.json, sounds/*.ogg
resources/data/skyforce/aircraft/<entity_id>.json   (ground vehicles too; the folder is still "aircraft")
          aircraft_upgrades/<item_id>.json, recipes/*.json, tags/items/*.json
```

### 3.1 Bootstrap (registration rules)

```java
@Mod(SkyForce.MOD_ID)
public final class SkyForce {
    public static final String MOD_ID = "skyforce";
    public static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, MOD_ID);
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, MOD_ID);
    public static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, MOD_ID);
    public static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MOD_ID);

    public SkyForce() {
        IEventBus bus = FMLJavaModLoadingContext.get().getModEventBus();
        ENTITIES.register(bus); ITEMS.register(bus); SOUNDS.register(bus); TABS.register(bus);
        bus.addListener(this::commonSetup);
        // Do NOT touch immersive_aircraft.Items/Entities/Sounds/WeaponRegistry/BBAnimationVariables here (parallel CONSTRUCT).
    }

    private void commonSetup(FMLCommonSetupEvent e) {
        e.enqueueWork(() -> {
            WeaponRegistry.register(new ResourceLocation(MOD_ID, "jet_gun"), JetGun::new);   // key = ITEM id
            // ... one per WeaponItem; VehicleStat.register("afterburner", true, 0.0f); registerSlotType(...)
            NetworkHandler.registerMessage(MOD_ID, LockTargetMessage.class, LockTargetMessage::new); // channel skyforce:main
        });
    }
}
```
- Entity types: `EntityType.Builder.<F16Entity>of(F16Entity::new, MobCategory.MISC).sized(3.0f, 1.5f).clientTrackingRange(16).fireImmune().build("skyforce:f16")`. The entity-type id selects `data/skyforce/aircraft/f16.json`.
  - Guided projectiles need `.updateInterval(1)`.
- Items, all `stacksTo(1)`:
  - Jet: `new AircraftItem(props, level -> new F16Entity(SkyEntities.F16.get(), level))`. Use `DyeableAircraftItem` with the same constructor if the jet is dyeable.
  - Ground vehicle: `new VehicleItem(props, level -> new TankEntity(SkyEntities.TANK.get(), level), false)`. Pass `false` so it cannot be placed on water.
  - Weapon: `new WeaponItem(props, WeaponMount.Type.FRONT)`. Use `DROP` or `ROTATING` as needed.
  - Upgrade: a plain `Item` plus `data/skyforce/aircraft_upgrades/<id>.json`.
- Every vehicle must override `public Item asItem()`. The default returns `Items.STICK`, which then drops on destruction and shows as the pick result.
- Lang keys:
  - `item.skyforce.<id>`, plus `item.skyforce.<id>.description` (`DescriptionItem` tooltip) for every vehicle and weapon item.
  - `entity.skyforce.<id>`
  - `key.skyforce.*`
  - `immersive_aircraft.upgrade.<stat>` for each custom stat.
- Creative tab: our own tab. To also list items in IA's tab, use `BuildCreativeModeTabContentsEvent` with key `immersive_aircraft:immersive_aircraft`.

---

## 4. (a) Fighter jet

Base: `immersive_aircraft.entity.AirplaneEntity`. It provides fixed-wing lift (`getGravity()` = `max(0, 1 - 1.5·speed)·(-0.04)`), throttle on Space/Shift (±0.1 per tick; Shift also brakes), taxiing and pitch/yaw/visual roll.

```java
public class F16Entity extends AirplaneEntity {
    public F16Entity(EntityType<? extends AircraftEntity> type, Level level) { super(type, level, true); }

    @Override public Item asItem() { return SkyItems.F16.get(); }
    @Override public double getZoom() { return 6.0; }                         // extra 3rd-person distance
    @Override protected SoundEvent getEngineSound() { return SoundEvents.EMPTY; } // play own loop client-side (§9.5)
    @Override protected float getInputInterpolationSteps() { return 4.0f; }   // called from super ctor: constant only

    // Mouse-aim hooks: §9.2 (setInputs, copyEntityData, tick)
}
```
- **Tuning, steady level flight (derived from source; check in game):**
  - Each tick, `applyFriction` multiplies velocity by `(1-friction)·horizontalDecay`, then thrust adds `enginePower²·engineSpeed`. Top speed is therefore `v ≈ engineSpeed / (1 - (1-friction)·horizontalDecay)` blocks/tick.
  - Stock biplane: 0.03 / (1 - 0.985·0.97) ≈ 0.67 b/t.
  - Jet example: friction 0.005 and horizontalDecay 0.995 give ≈ 0.01 in the denominator, so engineSpeed 0.03 gives ≈ 3 b/t (60 m/s).
  - Hard ceiling: dedicated servers reject vehicle moves above about **10 b/t** ("moved too quickly").
- `lift` is the rate at which velocity aligns with the nose. Higher means tighter turns.
- Afterburner:
  1. Keep a plain `boolean afterburner` field on the entity, set from the client key handler.
  2. In `updateController()`, call `super.updateController()`, then add `getForwardDirection()`·extra.
  3. Physics runs on the pilot's client, so the server needs the flag only for fuel or effects. Send it through your own message.
- Roll is cosmetic: `AircraftEntity.tick` sets it from the X input. For bank-to-turn, compute roll yourself after `super.tick()`.

## 5. (b, c) Ground vehicles: shared base, tank, car

No IA vehicle drives on the ground. Extend `EngineVehicle`, not `AircraftEntity`, to avoid wind, glide, lift, input roll and trails. This follows Immersive Machinery's `MachineEntity` design; IM is GPL, so the code below is written fresh.

```java
public abstract class GroundVehicleEntity extends EngineVehicle {
    protected GroundVehicleEntity(EntityType<? extends GroundVehicleEntity> type, Level level) {
        super(type, level, true);
        setMaxUpStep(1.05f);                       // default 0.55f (VehicleEntity ctor); 1 block climb
    }
    @Override public boolean isPushedByFluid() { return false; }

    /** degrees of yaw to subtract this tick; input +1 = left key */
    protected abstract float steer(float input, double forwardSpeed);
    protected float lateralGrip() { return 0.8f; } // 0..1 of sideways velocity removed per tick on ground

    @Override protected void updateController() {
        if (!isVehicle()) return;
        if (canTurnOnEngine(getControllingPassenger())) setEngineTarget(1.0f);  // no-op without fuel if boilers exist
        Vec3 fwd = toVec3d(getForwardDirection());
        double forwardSpeed = getDeltaMovement().dot(fwd);
        setYRot(getYRot() - steer(pressingInterpolatedX.getSmooth(), forwardSpeed));
        if (onGround()) {
            float thrust = (float) (Math.pow(getEnginePower(), 2) * getProperties().get(VehicleStat.ENGINE_SPEED))
                    * pressingInterpolatedZ.getSmooth();                          // W=+1, S=-1 (reverse)
            setDeltaMovement(getDeltaMovement().add(fwd.scale(thrust)));
        }
    }

    @Override protected void updateVelocity() {
        applyFriction();                            // the ONLY gravity (-0.04): isNoGravity() is true for IA vehicles
        if (onGround()) {
            Vec3 v = getDeltaMovement(), side = toVec3d(getRightDirection());
            setDeltaMovement(v.subtract(side.scale(v.dot(side) * lateralGrip())));
        }
    }
}
```
- Controls: `useAirplaneControls()` stays false, so W/S/A/D are forward, back, left and right. Space/Shift give `movementY` = ±1, which is free for turret elevation or a handbrake.
- Ground top speed: `engineSpeed / (1 - groundFriction·horizontalDecay)` b/t. The ground decay is `GROUND_FRICTION` only while ridden; an empty vehicle uses 0.75.
- Tank: groundFriction 0.9, horizontalDecay 0.97, engineSpeed 0.05 give ≈ 0.39 b/t.
- Car: groundFriction 0.95, horizontalDecay 0.98, engineSpeed 0.07 give ≈ 1 b/t.
- IA provides no hull pitch or roll on slopes. Leave the hull flat (then `getForwardDirection()` is flat), or sample the terrain yourself.

### 5.1 Tank with turret (built-in cannon, Warship pattern)

```java
public class TankEntity extends GroundVehicleEntity {
    public final InterpolatedFloat turretYaw = new InterpolatedFloat(5), turretPitch = new InterpolatedFloat(5);
    private final TankCannon cannon;

    public TankEntity(EntityType<? extends TankEntity> type, Level level) {
        super(type, level);
        adaptPlayerRotation = false;   // view (= turret aim) independent of hull turning, no camera roll
        cannon = new TankCannon(this, ItemStack.EMPTY, new WeaponMount(new Matrix4f(), false), -1);   // slot -1 = built-in
    }
    @Override public Item asItem() { return SkyItems.TANK.get(); }
    @Override protected float steer(float in, double v) { return getProperties().get(VehicleStat.YAW_SPEED) * in; } // pivot turn

    @Override public void tick() {
        super.tick();
        Entity g = getGunner(0);       // last passenger: pilot if alone, seat 2 if crewed
        if (g != null) {
            turretYaw.update(Mth.wrapDegrees(g.getYHeadRot() - getYRot()));
            turretPitch.update(Mth.clamp(g.getXRot(), -20f, 10f));  // +xRot = down
        }
        cannon.tick();
        cannon.getMount().transform().identity().translate(0f, 1.6f, 0f)       // turret pivot, vehicle-local blocks
                .rotateY((float) Math.toRadians(-turretYaw.get(1f)))
                .rotateX((float) Math.toRadians(turretPitch.get(1f)));
    }
    // 360° turret: the default clamps every rider to ±105° of the hull on BOTH sides -> turret desync. Skip the clamp.
    @Override public void copyEntityData(Entity e) { e.setYBodyRot(getYRot()); }

    @Override public void clientFireWeapons(Entity e) { if (e == getGunner(0)) cannon.clientFire(0); super.clientFireWeapons(e); }
    @Override public void fireWeapon(int slot, int index, Vector3f dir) { if (slot == -1) cannon.fire(dir); else super.fireWeapon(slot, index, dir); }
}
```
- The turret angles are computed on every side from the gunner's synced head rotation, so no packet is needed.
- The barrel sign conventions are the same as `WarshipEntity` (`turret.getMount().transform().identity().translate(..).rotate(..)`). Check the visual signs in game.
- `TankCannon` is described in §7.3.
- Anti-air uses the same class with `turretPitch` clamped to about `[-85, 5]` and a fast `BulletWeapon`. Artillery uses the same class with a slow, gravity-affected shell (§7.3) and a pitch clamp of about `[-60, 0]`.

### 5.2 Car

```java
public class CarEntity extends GroundVehicleEntity {
    public float wheelSpin, prevWheelSpin;   // degrees, for the renderer
    public CarEntity(EntityType<? extends CarEntity> type, Level level) { super(type, level); }
    @Override public Item asItem() { return SkyItems.CAR.get(); }
    @Override protected float lateralGrip() { return 0.6f; }  // a bit of drift
    // Steering scales with speed (no turning in place); sign flips in reverse automatically.
    @Override protected float steer(float in, double v) {
        return getProperties().get(VehicleStat.YAW_SPEED) * in * (float) Mth.clamp(v / 0.25, -1.0, 1.0);
    }
    @Override public void tick() {
        super.tick();
        prevWheelSpin = wheelSpin;  // position delta works on every client (deltaMovement does not)
        double d = new Vec3(getX() - xo, 0, getZ() - zo).dot(toVec3d(getForwardDirection()));
        wheelSpin += (float) (d / 0.4 * 57.3);   // wheel radius 0.4 blocks
    }
}
```
A car needs no fuel if its JSON has no `boiler` slot. A vehicle with zero boilers always reports `getFuelUtilization() == 1`.

---

## 6. (e) Renderer and bbmodel

### 6.1 Model file (`assets/skyforce/objects/<id>.bbmodel` → `skyforce:<id>`, loaded automatically)
- The file is Blockbench JSON.
  - Required: `meta.{format_version, model_format:"free", box_uv}`, `resolution`, `textures[]`, `elements[]` (`cube` or `mesh`) and `outliner[]`.
  - `animations` is optional, and only `animations[0]` is used.
- Every group needs `"visibility": true`. Without it, the group and everything under it is invisible.
- Mesh faces must be quads in perimeter order. Write triangles as `[a,b,c,c]`. Shading is flat, one normal per face.
- Cube faces need all six keys. Face UV rotation is ignored, and `inflate` is read as an int.
- Textures:
  - A `name` without a colon resolves to `skyforce:textures/entity/<name>`, so ship that PNG. The embedded base64 is ignored.
  - Rendering is cutout only by default. For glass or emissive parts, use `vertexConsumerProvider(...)`, or `LightTexture.FULL_BRIGHT` in a `RenderConsumer`.
- Axes:
  - 1 px = 1/16 block, and model origin = entity position.
  - +Y is up, +Z is the nose, and +X is the pilot's **left**.
  - From Blender (nose −Y, up +Z): `bb = (x, z, -y)·16`, `v_px = (1-v)·H`.
- Animated parts:
  - Names that Java hooks (`add(name, ...)`) can sit at any depth.
  - Names used with `renderOptionalObject` (for example track or afterburner variants) must be elements or **top-level** groups, because `objectsByName` holds only those.
  - `lod0` and `lod1` groups switch at 32 blocks.
- Built-in bbmodel expressions (mXparser, linear, `variable.<name>`):
  - Available: `engine_rotation`, `pressing_interpolated_x/y/z`, `velocity_x/y/z`, `time`, `turret_yaw/pitch`.
  - An unknown variable evaluates to NaN and the part vanishes.
  - Prefer Java `AnimationConsumer`s for skyforce-specific parts: gear, flaps, turret, wheels, canopy.
- `rendering-models.md` §10 has a minimal model that was checked through IA's parser, and §11 has the load-test harness. The harness lives in the scratchpad, which is session-only.

### 6.2 Renderers

```java
public class TankRenderer extends InventoryVehicleRenderer<TankEntity> {     // ground: InventoryVehicleRenderer (draws slot weapons + dye)
    private static final ResourceLocation ID = new ResourceLocation("skyforce", "tank");
    private float tickDelta;   // AnimationConsumer gets seconds, not tickDelta
    private final ModelPartRenderHandler<TankEntity> model = new ModelPartRenderHandler<TankEntity>()
            .add("turret", (e, yaw, time, pose) -> pose.mulPose(Axis.YP.rotationDegrees(-e.turretYaw.getSmooth(tickDelta))))
            .add("barrel", (e, yaw, time, pose) -> pose.mulPose(Axis.XP.rotationDegrees(e.turretPitch.getSmooth(tickDelta))));
    public TankRenderer(EntityRendererProvider.Context ctx) { super(ctx); shadowRadius = 2.0f; }
    @Override public void renderLocal(TankEntity e, float yaw, float td, PoseStack ps, PoseStack.Pose peek, MultiBufferSource buf, int light) {
        tickDelta = td; super.renderLocal(e, yaw, td, ps, peek, buf, light);
    }
    @Override protected ModelPartRenderHandler<TankEntity> getModel(TankEntity e) { return model; }
    @Override protected ResourceLocation getModelId() { return ID; }
}

public class F16Renderer extends AircraftEntityRenderer<F16Entity> {          // jets: AircraftEntityRenderer (+ wind wobble, trails)
    private static final ResourceLocation ID = new ResourceLocation("skyforce", "f16");
    private final ModelPartRenderHandler<F16Entity> model = new ModelPartRenderHandler<F16Entity>()
            .add("gear", (e, yaw, time, pose) -> pose.mulPose(Axis.XP.rotationDegrees(e.gearAngle)))        // your field
            .add("afterburner", (m, obj, src, e, pose, light, time, h) -> {
                if (e.afterburner) BBModelRenderer.renderObjectInner(m, obj, pose, src, LightTexture.FULL_BRIGHT, time, e, null, 1, 1, 1, 1);
            });
    public F16Renderer(EntityRendererProvider.Context ctx) { super(ctx); shadowRadius = 1.5f; }
    @Override protected ModelPartRenderHandler<F16Entity> getModel(AircraftEntity e) { return model; }  // param is AircraftEntity
    @Override protected ResourceLocation getModelId() { return ID; }
    @Override protected double getCullingBoundingBoxInflation() { return 4.0; }
}
```
- `AnimationConsumer`s run at the group's `origin`, which is its pivot.
- Car wheels: `.add("wheel_fl", (e, y, t, p) -> p.mulPose(Axis.XP.rotationDegrees(Mth.lerp(tickDelta, e.prevWheelSpin, e.wheelSpin))))`.
- Tank tracks: there is no UV scrolling. Swap between frames with `renderOptionalObject("track_" + frame, ...)`, as Immersive Machinery's `TunnelDiggerRenderer` does.
- Client registration (MOD bus, `Dist.CLIENT`):
  - `EntityRenderersEvent.RegisterRenderers#registerEntityRenderer(SkyEntities.TANK.get(), TankRenderer::new)`.
  - Projectiles that extend `BulletEntity` can use `BulletEntityRenderer::new`.
  - Dyeable items: `RegisterColorHandlersEvent.Item#register(ItemColors.getDyeColor(0xA0A8B0), item)`.
  - Vehicle item models are flat `item/generated` sprites; dyeable ones use a tinted `layer0` mask and an untinted `layer1`.

---

## 7. (d) Weapons

### 7.1 Pipeline
1. An item `WeaponItem(props, type)` sits in a `weapon` slot.
2. On both sides, `InventoryVehicleEntity.tick()` looks up `WeaponRegistry.get(stack)` by **item id** and builds one `Weapon` per mount of that type.
3. On the client, IA's `use` key (default right mouse) calls `clientFireWeapons(player)`, which calls `weapon.clientFire(index)` for that gunner's weapons. This happens every tick while the key is held, only with an empty main hand, and only after 20 ticks aboard.
4. `clientFire` sends `new FireMessage(getSlot(), index, dir)`.
5. On the server, `fireWeapon(slot, index, dir)` calls `weapon.fire(dir)`.

The server checks nothing, so **every `fire()` must re-check cooldown and ammo and normalise `dir`.**

### 7.2 Per-weapon recipe
1. Item: `WeaponItem`, `stacksTo(1)`, plus lang keys and the `.description` key.
2. Logic: extend `BulletWeapon` for weapons that spawn entities and use `spentAmmo(Map<String,Integer>, int)`, or `Weapon` for the rest. Register with `WeaponRegistry.register(itemId, Ctor::new)` in common setup.
3. Visual: `WeaponRendererRegistry.register(itemId, new SimpleWeaponRenderer(new ResourceLocation("skyforce", "<model>")))` in `FMLClientSetupEvent#enqueueWork`.
   - **Use the `ResourceLocation` constructor.** The `String` one resolves to the `immersive_aircraft` namespace.
   - A missing model causes an NPE that crashes the client.
4. Vehicles: IA aircraft accept skyforce weapons automatically by mount type. Skyforce vehicles need `weapon` slots plus complete `weaponMounts` entries (§8).

| skyforce weapon | Mount | Base | Notes |
|---|---|---|---|
| Jet gun | FRONT | `BulletWeapon` | `getBullet` returns `new BulletEntity(immersive_aircraft.Entities.BULLET.get(), level)` plus `setDamage`, `shoot(...)`, `setOwner(vehicle)`. Rate: client counter in `clientFire` plus a server game-time check in `fire`. |
| Bombs | DROP | `BulletWeapon` | Drop direction is `(0,1,0)·mount·vehicle`, as in `BombBay`. Use an entity with gravity: a `PrimedTnt` subclass or our own. |
| Guided missile | FRONT | `BulletWeapon` + `MissileEntity extends BulletEntity` | `updateInterval(1)`. `getInertia()` returns 1. Steer toward a synced target id each server tick. Explode in `onHit`. Retarget onto `FlareEntity`s nearby. Set `vehicle.mslWarning = 10` on the target's client for IA's MSL cue. Code: `weapons.md` §14.2. |
| Flares | DROP | `BulletWeapon`, `getBulletCount()` 2-4 | `FlareEntity extends ThrowableProjectile`. **Not** `BulletEntity`, which discards itself below about 0.32 b/t. Fire from our own key (§9.3). `clientFire` is a no-op. |
| Orbital strike | ROTATING | `Weapon` + `RotationalManager` | `fire`: `level.clip` along the aim, then `level.explode(...)` honouring `Config.getInstance().weaponsAreDestructive`, with a long server cooldown. Beam visual through an s2c message. Code: `weapons.md` §14.4. |

### 7.3 Built-in vehicle guns (tank, AA, artillery: `slot = -1`)

```java
public class TankCannon extends BulletWeapon {
    private static final Map<String, Integer> AMMO = Map.of("skyforce:tank_shell", 100);   // 1 item = 1 shot
    private int clientCooldown; private long lastServerFire = Long.MIN_VALUE;
    public TankCannon(VehicleEntity v, ItemStack s, WeaponMount m, int slot) { super(v, s, m, slot); }
    @Override public void tick() { if (clientCooldown > 0) clientCooldown--; }
    @Override public void clientFire(int index) {
        if (clientCooldown > 0) return; clientCooldown = 60;
        Vector3f dir = new Vector3f(0, 0, 1).mul(new Matrix3f(getMount().transform())).mul(getEntity().getVehicleNormalTransform());
        NetworkHandler.sendToServer(new FireMessage(getSlot(), index, dir));   // getSlot() == -1
    }
    @Override public void fire(Vector3f dir) {                                  // SERVER
        long now = getEntity().level().getGameTime();
        if (now - lastServerFire < 60 || !spentAmmo(AMMO, 100)) return;
        lastServerFire = now; super.fire(dir.normalize());
    }
    @Override protected Vector4f getBarrelOffset() { return new Vector4f(0, 0, 2.5f, 1); }   // mount space
    @Override protected Entity getBullet(Entity shooter, Vector4f p, Vector3f d) {
        ShellEntity s = SkyEntities.SHELL.get().create(shooter.level());
        s.setPos(p.x(), p.y(), p.z()); s.setOwner(shooter); s.setDamage(20f); s.shoot(d.x(), d.y(), d.z(), 3.0f, 0f);
        return s;
    }
}
```
- `ShellEntity extends BulletEntity`. It explodes in `onHit` and uses `getInertia()` = 1.
- Artillery: in `tick()` add `(0, -0.05, 0)` to `deltaMovement` before `super.tick()`. Keep horizontal speed ≥ 0.4 b/t, or the `< 0.1` lengthSqr discard kills the shell at the apex.
- A built-in gun is not in `getWeapons()`, so `WeaponRendererRegistry` never draws it. Draw it in the vehicle bbmodel (§6.2).

---

## 8. (f) Vehicle stats JSON (`data/skyforce/aircraft/<entity_id>.json`)

Rules, from `VehicleData` and `VehicleInventoryDescription`:
1. `properties`, `inventorySlots`, `weaponMounts`, `passengerPositions` and `boundingBoxes` are **all required**; use `[]` when empty.
   - A missing one throws an uncaught NPE that breaks the whole datapack reload.
   - A missing file silently gives a vehicle with no seats.
2. `weaponMounts[n]` binds to the n-th `weapon` slot. List exactly one entry per weapon slot, **each with ROTATING, FRONT and DROP** (§0.2).
3. Slot order:
   - Put weapon, upgrade, booster and dye slots first.
   - End the non-inventory slots with a `boiler` (fuel vehicles) or a throwaway `dye` (no fuel). That last slot is never synced.
   - Put `inventory` blocks last.
   - Indices follow JSON order, column-major inside a block. Reordering later scrambles saved inventories.
4. `passengerPositions[k-1]` is the seat list when k riders are aboard. `[0][0]` is the pilot. Weapon slot j is fired by `passengers[size-1-j]`.
5. Stats are cached per entity at construction, so `/reload` does not change vehicles that are already loaded.

```json
{
  "properties": {
    "engineSpeed": 0.03, "friction": 0.005, "horizontalDecay": 0.995, "verticalDecay": 0.995,
    "lift": 0.25, "glideFactor": 0.02, "yawSpeed": 2.5, "pitchSpeed": 4.0, "rollFactor": 60.0,
    "pushSpeed": 0.03, "groundPitch": 2.0, "durability": 2.0, "fuel": 2.0, "wind": 0.005, "mass": 3.0,
    "hud": 0.0
  },
  "inventorySlots": [
    {"type": "weapon", "x": 50, "y": 24}, {"type": "weapon", "x": 50, "y": 44}, {"type": "weapon", "x": 72, "y": 44},
    {"type": "upgrade", "x": 72, "y": 24}, {"type": "booster", "x": 17, "y": 52},
    {"type": "boiler", "x": 17, "y": 32},
    {"type": "inventory", "x": 98, "y": 18, "cols": 3, "rows": 2}
  ],
  "weaponMounts": [
    {"FRONT": [{"x": 0.5, "y": 0.6, "z": 2.0}], "ROTATING": [{"x": 0, "y": 1.2, "z": 0, "blocking": true}], "DROP": [{"x": 0, "y": 0.1, "z": 0}]},
    {"FRONT": [{"x": -1.5, "y": 0.4, "z": 0.5}, {"x": 1.5, "y": 0.4, "z": 0.5}], "ROTATING": [{"x": 0, "y": 1.2, "z": 0}], "DROP": [{"x": -1.5, "y": 0.2, "z": 0.5}, {"x": 1.5, "y": 0.2, "z": 0.5}]},
    {"FRONT": [{"x": 0, "y": 0.2, "z": -2.0, "yaw": 180}], "ROTATING": [{"x": 0, "y": 1.2, "z": 0}], "DROP": [{"x": 0, "y": 0.1, "z": -1.0}]}
  ],
  "passengerPositions": [[{"x": 0.0, "y": 0.7, "z": 1.2}]],
  "boundingBoxes": [{"width": 1.5, "height": 1.2, "x": 0, "y": 0.3, "z": 2.5}, {"width": 1.5, "height": 1.2, "x": 0, "y": 0.3, "z": -2.5}],
  "trails": [{"x": 0, "y": 0.6, "z": -3.5, "size": 0.3, "rotate": 0.0, "gray": 0.8, "length": 40}]
}
```
- Tank: properties such as `{"engineSpeed": 0.05, "yawSpeed": 3.0, "groundFriction": 0.9, "horizontalDecay": 0.97, "durability": 6.0, "fuel": 2.0}`.
  - `passengerPositions`: `[[{pilot}], [{pilot}, {gunner}]]`.
  - A coaxial machine-gun `weapon` slot is optional; its mounts still need all three types.
- Car: no boiler, so it needs no fuel. End its non-inventory slots with a `dye` slot.
- `boundingBoxes` only affect projectile hits. Terrain collision uses `EntityType.sized(...)`.
- Unknown property keys are silently ignored. Custom stats must be registered with `VehicleStat.register` before the datapack loads.

## 9. (h) Keybinds and control-mode hook points

### 9.1 What IA already does
- On Forge, IA's movement keys are `FallbackKeyMapping`s. They are unbound and mirror the vanilla keys: A/D give `x` = ±1 (left = +1), Space/Shift give `y`, and W/S give `z`.
- IA's own default keys are **R** (dismount) and **B** (boost). Our default keys must avoid R, B and the vanilla bindings.
- Only discrete actions reach the server: engine target, fire, commands and collision. Flight is simulated on the pilot's client, and vanilla `ServerboundMoveVehiclePacket` syncs the pose.

### 9.2 Arcade mouse-aim (no mixin)
The private `tickPilot` calls the public `setInputs(x, y, z)` on every tick, just before `updateVelocity` and `updateController`.
- For the local pilot it passes key values.
- In every other case, including on the server, it passes `(0, 0, 0)`.

Override it in the jet:
```java
@Override public void setInputs(float x, float y, float z) {
    if (level().isClientSide && ControlMode.mouseAim && getControllingPassenger() instanceof Player p && p.isLocalPlayer()) {
        Vector3f local = new Matrix3f(getVehicleNormalTransform()).transpose().transform(p.getViewVector(1.0f).toVector3f());
        x = Mth.clamp(local.x() * 4f, -1f, 1f);    // local +X = pilot's left = left input (+1)
        z = Mth.clamp(-local.y() * 4f, -1f, 1f);   // aim above nose -> nose up -> negative Z (W = nose down)
    }                                               // y (throttle on Space/Shift) untouched
    super.setInputs(x, y, z);
}
@Override public void tick() {
    if (level().isClientSide) adaptPlayerRotation = !ControlMode.mouseAim;   // free camera, no camera roll in arcade
    super.tick();
}
@Override public void copyEntityData(Entity e) {                            // drop the ±105° view clamp in arcade
    if (level().isClientSide && ControlMode.mouseAim) e.setYBodyRot(getYRot()); else super.copyEntityData(e);
}
```
- `ControlMode` is a common class holding plain static fields, so the entity never references client classes. Only the client key handler writes to it.
- The mode needs no server sync, because physics runs on the pilot's client.
- Gains and signs are derived from `AircraftEntity.updateController` (`yRot -= YAW·x`, `xRot += PITCH·z`). Tune them in game.

### 9.3 Our keys
- Register `KeyMapping`s in `RegisterKeyMappingsEvent` (MOD bus, client) under `key.categories.skyforce`. Suggested defaults: V (control mode), G (flares), Z (weapon group), H (lock), N (orbital).
- Poll them in `TickEvent.ClientTickEvent` (FORGE bus):
  - Toggling a mode writes `ControlMode`.
  - Flares: iterate `vehicle.getWeapons()` and send `new FireMessage(slot, index, dir)` for each `FlareLauncher`.
  - Weapon groups: each weapon's `clientFire` returns early unless its group is selected, so IA's single `use` key fires only the selected group.
- Messages the server needs (lock target, afterburner): `extends Message` and register in common setup.
  - Server `receive(Player)` gets the sender. Validate `player.getRootVehicle() instanceof <ours>`.
  - Client-side `receive` gets `null`; route it through a client-only class.

### 9.4 Remote-player visuals
Other clients get position and yaw/pitch, but not inputs or roll.
- Derive visual roll for remote jets from the yaw rate (`yRot - yRotO`) in `tick()` when `!isControlledByLocalInstance()`.
- Drive control surfaces from Java renderer hooks that read synced data. `pressing_interpolated_*` stay at neutral for everyone except the pilot.

### 9.5 Engine sound
IA plays `getEngineSound()` as one-shot sounds, about one every 4 ticks. For a jet whine, return `SoundEvents.EMPTY` (skipped silently) and run your own `AbstractTickableSoundInstance` with pitch from `getEnginePower()`. Set `attenuation_distance` to about 128 in `assets/skyforce/sounds.json`.

### 9.6 HUD
- IA's overlay `immersive_aircraft:ia_overlay` cannot be extended. Register our own with `RegisterGuiOverlaysEvent#registerAboveAll`.
- To hide IA's overlay on our vehicles, cancel it in `RenderGuiOverlayEvent.Pre`. That also hides its health hearts.
- `"hud": 0.0` in a vehicle's `properties` forces IA's HUD on.

## 10. (g) Recipes

These are plain vanilla JSON in `data/skyforce/recipes/`. IA has no custom recipe types and its item tags are not read by its code.
```json
{ "type": "minecraft:crafting_shaped",
  "pattern": ["HEH", "GHG", " B "],
  "key": { "H": {"item": "immersive_aircraft:hull"}, "E": {"item": "immersive_aircraft:engine"},
           "G": {"item": "immersive_aircraft:industrial_gears"}, "B": {"item": "immersive_aircraft:boiler"} },
  "result": {"item": "skyforce:f16"} }
```
- IA parts available as ingredients: `hull, engine, sail, propeller, boiler, enhanced_propeller, eco_engine, nether_engine, steel_boiler, industrial_gears, sturdy_pipes, gyroscope, hull_reinforcement, improved_landing_gear`, plus the weapons `rotary_cannon, heavy_crossbow, bomb_bay, telescope`.
- Recipe unlock (optional): copy `data/immersive_aircraft/advancements/misc/aircraftery.json`.
- Use `tags/items/` (plural) on 1.20.1.

---

## 11. Risks

1. **Nothing was built or run.** That includes the Gradle snippets, the mixin refmap properties, the mXparser-in-dev behaviour and every code skeleton. First milestone: `runClient` with IA plus an empty skyforce, then spawn a biplane.
2. **Parallel CONSTRUCT.** Touching IA statics in our constructor can race IA's own initialisation. The rule is: own `DeferredRegister`s in the constructor, IA registries in `enqueueWork`.
3. **The server trusts the client completely:**
   - fire rate, slot, index and direction;
   - position, because physics runs on the client;
   - collision damage.

   Validate in `fire()` and in our messages. Speed hacks cannot be prevented.
4. **Crash traps in the JSON:**
   - a weapon slot missing a mount type, or a weapon slot without a `weaponMounts` entry: `IndexOutOfBoundsException` in the entity tick;
   - more `weaponMounts` entries than weapon slots;
   - a missing required array.
5. **Sync traps:**
   - slots at or above `lastSyncIndex` never reach clients;
   - weapon ammo is server-only and not saved;
   - stats are cached per entity;
   - roll and inputs are not synced.
6. **Speed ceiling.** About 10 b/t on dedicated servers ("moved too quickly"). Fast vehicles may also take collision damage when stepping up blocks (derived from the formula, untested).
7. **Combat quirks:**
   - a projectile owned by a creative player deletes any IA vehicle in one hit;
   - a projectile owned by the vehicle gives no kill credit to the player;
   - `FireResponse` goes to every player in the level.
8. **Closed mount enum.** There are only ROTATING, FRONT and DROP, and no missile rail type without a mixin.
9. **Renderer traps:**
   - group `visibility` must be true;
   - unregistered `BBAnimationVariables` names throw an NPE in `set`, and bad expressions turn into NaN, which hides the part;
   - a weapon renderer with a missing model crashes the client.
10. **No slope tilt for ground vehicles.** The turret and wheel sign conventions above are derived from the Warship code and still need an in-game check.
11. **Constructor-time calls.** `getVehicleData()`, `getInputInterpolationSteps()` and `getInventoryDescription()` are called from super constructors, so overrides must not read subclass fields.
