# Immersive Aircraft 1.5.0 (Forge 1.20.1): registration, Forge glue, items, controls, config, HUD

Scope: how the `skyforce` addon (package `com.craftostudio.skyforce`) should declare its dependency on IA, register its content, and plug into IA's items, controls, config, sounds and HUD.

Sibling reports in this folder: `addons.md` (MoMP / Immersive Machinery patterns), `entities-physics.md`, `weapons.md`, `rendering-models.md`.

---

## 0. Provenance

How each source was checked:

* **Source tree.** `ref/ia-src` is checked out on branch `1.20.1`. HEAD is `df3d78a7627e9f8409702a7b41723ca921854f08`, and `git rev-list -n1 "1.5.0+1.20.1"` returns the same commit. `git log 1.5.0+1.20.1..HEAD` is empty. **The source is exactly 1.5.0+1.20.1.**
* **Jar.** `ref/ia.jar` has SHA-1 `dceb59fc5dbfa30625bfa56256480708e0c58419`. Modrinth's Forge file for 1.5.0+1.20.1 and `maven.conczin.net`'s `…+forge.jar.sha1` give the same hash. Its `META-INF/mods.toml` says `version = "1.5.0+1.20.1"`.
* **Bytecode.** I ran `javap` on these classes and they match the source: `Registration`, `NetworkHandler`, `RegistrationImpl`, `CommonForge`, `CompatUtil`, `VehicleItem`, `AircraftItem`, `WeaponItem`, `WeaponRegistry`, `WeaponRendererRegistry`, `ItemGroups`, `ItemColors`, `KeyBindings`, `FallbackKeyMapping`.
* **Mappings.** Minecraft members in the jar use **SRG names** (for example `VehicleItem.m_7203_` = `use`). The jar is the production jar, so it **needs `fg.deobf`**.
* **Forge and vanilla APIs** cited below were checked with `javap` against the cached `forge-1.20.1-47.3.0_mapped_official_1.20.1.jar` and `fmlcore-1.20.1-47.3.0.jar`.

Paths below are relative to `ref/ia-src/`. `common/…` means `common/src/main/java/immersive_aircraft/…`.

---

## 1. TL;DR decisions

| Topic | Decision |
|---|---|
| Gradle coordinate | `implementation fg.deobf("maven.modrinth:immersive-aircraft:aDUlOdzA")`. **Do not use `…:1.5.0+1.20.1`**: on Modrinth Maven that resolves to a **Fabric** jar (§2.1). |
| Mixins | IA has 3 common and 11 client mixins with an **SRG refmap**. Add `mixin.env.remapRefMap` and `mixin.env.refMapRemappingFile` to every run config (§2.3). |
| mods.toml | `modId="immersive_aircraft"`, `mandatory=true`, `versionRange="[1.5.0,)"`, `ordering="AFTER"`, `side="BOTH"`. The range was tested against `1.5.0+1.20.1` with maven-artifact (§2.2). |
| Registering our content | Use **our own Forge `DeferredRegister`s** for entity types, items, sound events and the creative tab. IA does not care how a vehicle was registered. It recognises vehicles with `instanceof VehicleEntity` and finds their data by entity-type id (§5). |
| IA's `Registration` and `NetworkHandler` | Officially allowed for addons (README), but risky on Forge. FML runs mod constructors **in parallel** (`CONSTRUCT` is a `ParallelTransition`). `Registration`'s Forge impl uses an unsynchronised `HashMap`, and it binds to whichever mod's `FMLJavaModLoadingContext` is active on the calling thread (§4). |
| IA hook calls | `WeaponRegistry.register`, `VehicleStat.register`, `VehicleInventoryDescription.registerSlotType`, `SlotRenderer.register`, `VehicleScreenRegistry.register`. Call them **after construction**, inside `FMLCommonSetupEvent#enqueueWork` (client ones in `FMLClientSetupEvent#enqueueWork`). |
| Engine sound | IA plays `getEngineSound()` as **repeated one-shot sounds**, not a loop (§9). For jets, either supply short overlapping "chunk" sounds, or return `SoundEvents.EMPTY` and run our own looping `TickableSoundInstance`. |
| HUD | IA's overlay `immersive_aircraft:ia_overlay` cannot be extended (its indicator array is package-private). Register our own overlay. Optional extras: reuse `OverlayRenderer.renderLine`, and set `EngineVehicle.mslWarning` for IA's built-in missile warning (§13). |
| Keys | On Forge, IA's movement keys are always `FallbackKeyMapping`s. They are unbound by default and fall back to the vanilla WASD/Space/Shift/RMB bindings. IA's own default keys are only `R` (dismount) and `B` (boost). Our keys must avoid those (§11). |

---

## 2. Declaring the dependency

### 2.1 Which artifact

Modrinth project: `immersive-aircraft`, id `x3HZvrj6` (from the API).

`GET /v2/project/immersive-aircraft/version?game_versions=["1.20.1"]` returns three versions with `version_number` **`1.5.0+1.20.1`**:

| Modrinth version id | loader | file | sha1 |
|---|---|---|---|
| **`aDUlOdzA`** | **forge** | `immersive_aircraft-1.5.0+1.20.1-forge.jar` | `dceb59fc5dbfa30625bfa56256480708e0c58419` (= our `ia.jar`) |
| `dNHanmFP` | fabric | `immersive_aircraft-1.5.0+1.20.1-fabric.jar` | `fdef0956…` |
| `hF1PLt7h` | fabric | `immersive_aircraft-1.5.0+1.20.1-fabric.jar` | `7e571f51…` |

The version number is ambiguous, so Modrinth Maven does not pick the Forge file. I checked with HEAD requests:
* `…/maven/modrinth/immersive-aircraft/1.5.0%2B1.20.1/immersive-aircraft-1.5.0%2B1.20.1.jar` → 307 to **`…/versions/hF1PLt7h/immersive_aircraft-1.5.0%2B1.20.1-fabric.jar`** (wrong).
* `…/maven/modrinth/immersive-aircraft/aDUlOdzA/immersive-aircraft-aDUlOdzA.jar` → 307 to `…/versions/aDUlOdzA/immersive_aircraft-1.5.0%2B1.20.1-forge.jar` (correct). Its POM has **no dependencies**.

The Forge version's only Modrinth dependency is Ad Astra (`Duramjh8`), and it is optional.

Alternative: the author's own Maven. It is the same jar (sha1 matches) and also has a **`-sources.jar`** in Mojang names (1,839,721 B), which is nice for the IDE:
`maven { url "https://maven.conczin.net/Artifacts" }` + `net.conczin:immersive_aircraft:1.5.0+1.20.1+forge`.
Its POM pulls `mezz.jei:jei-1.20.1-forge-api:15.2.0.27` (compile) and `me.shedaniel:RoughlyEnoughItems-forge:12.0.684` (runtime). REI at runtime would need Architectury and Cloth, so you **must** set `transitive = false`.

### 2.2 build.gradle (ForgeGradle 6 MDK, forge 47.3.0, official mappings)

```groovy
repositories {
    exclusiveContent {
        forRepository { maven { name = "Modrinth"; url = "https://api.modrinth.com/maven" } }
        filter { includeGroup "maven.modrinth" }
    }
    // optional, for sources: maven { url = "https://maven.conczin.net/Artifacts" }
}

dependencies {
    minecraft "net.minecraftforge:forge:1.20.1-47.3.0"
    // Immersive Aircraft 1.5.0+1.20.1 FORGE file. Use the version ID, not the version number (that resolves to Fabric).
    implementation fg.deobf("maven.modrinth:immersive-aircraft:aDUlOdzA")
    // or: implementation(fg.deobf("net.conczin:immersive_aircraft:1.5.0+1.20.1+forge")) { transitive = false }
}

minecraft {
    runs {
        configureEach {
            // IA ships a Mixin refmap with SRG names; remap it to the dev (official) names
            property 'mixin.env.remapRefMap', 'true'
            property 'mixin.env.refMapRemappingFile', "${projectDir}/build/createSrgToMcp/output.srg"
        }
    }
}
```

Our `src/main/resources/META-INF/mods.toml`:

```toml
[[dependencies.skyforce]]
    modId="immersive_aircraft"
    mandatory=true
    versionRange="[1.5.0,)"
    ordering="AFTER"
    side="BOTH"
```

* IA's `modId` is exactly `immersive_aircraft`. Its mod version is `1.5.0+1.20.1`. Its `loaderVersion` is `[47,)`, and it requires `minecraft [1.20.1,)` and `forge [47,)`.
* **Range test.** I ran `org.apache.maven.artifact.versioning.VersionRange` (maven-artifact 3.8.5, the library FML uses):
  * `[1.5.0,)`, `[1.5.0,1.6)`, `[1.5,)` and `[1.5.0+1.20.1,)` all **contain** `1.5.0+1.20.1`.
  * `1.4.1+1.20.1` is correctly rejected by `[1.5.0,)`.
* **What `ordering="AFTER"` does.** It puts IA before us in **sequential** event dispatch, such as each `RegisterEvent`. It does **not** serialise the mod constructors (§4.3).

### 2.3 Dev-environment concerns

1. **Mixins (yes, IA uses them).**
   * The jar manifest has `MixinConfigs: immersive_aircraft.mixins.json`, with `"required": true` and `"injectors": {"defaultRequire": 1}`.
   * Common mixins: `PlayerEntityMixin`, `ProjectileUtilMixin`, `ServerPlayerEntityMixin`.
   * Client mixins: `AbstractClientPlayerMixin`, `CameraMixin`, `ClientPlayerEntityMixin`, `ClientPlayerInteractionManagerMixin`, `ClientPlayNetworkHandlerMixin`, `EntityRenderDispatcherMixin`, `GameRendererMixin`, `KeyMappingAccessorMixin`, `KeyMappingMixin`, `LivingEntityRendererMixin`, `PlayerEntityRendererMixin`.
   * Refmap `immersive_aircraft-common-refmap.json` uses SRG names, for example `"getDestroySpeed": "Lnet/minecraft/world/entity/player/Player;m_36281_(…)F"`.
   * `fg.deobf` remaps class bytecode but **not** the refmap. Without the two `mixin.env.*` properties, the dev run hits injection failures. `defaultRequire 1` makes those fatal.
   * The 47.3.0 MDK `build.gradle` does **not** contain these properties. I grepped it: no "mixin" anywhere. You have to add them yourself.
   * IA uses only plain Mixin (`@Inject`, `@Shadow`, `@Accessor`). No MixinExtras.
2. **Parchment is not needed.** `fg.deobf` remaps IA from SRG to whatever mapping channel we use. IA was built with Mojang + Parchment 2023.09.03, which only affects its own parameter names.
3. **Our own mixins (only if we write any).** These need the `org.spongepowered.mixin` Gradle plugin and the annotation processor `org.spongepowered:mixin:0.8.5:processor`. A mixin that targets **IA** classes needs `remap = false`, because IA classes and members are not obfuscated.
4. **Jar-in-Jar mXparser.** IA nests `META-INF/jars/MathParser.org-mXparser-5.2.1.jar` (`META-INF/jarjar/metadata.json`, range `[5.2.1,)`). `Main`'s static init calls `License.iConfirmNonCommercialUse("Conczin")`, so mXparser is needed at runtime on **both** sides.
   * FML 47 has `JarInJarDependencyLocator` and `ClasspathLocator`. JiJ from the `fg.deobf` classpath mod *should* therefore load in dev. **Not run-tested.**
   * `addons.md` recommends `minecraftLibrary "org.mariuszgromada.math:MathParser.org-mXparser:5.2.1"`, because Immersive Machinery (a Loom build) needed a runtime library entry.
   * Suggested rule: add it **only** if `runClient` throws `NoClassDefFoundError: org/mariuszgromada/...`. Remove it again if Forge then reports a duplicate-package / `ResolutionException`.
5. **Access transformer.** IA's `META-INF/accesstransformer.cfg` contains:
   ```
   public net.minecraft.server.level.ServerPlayer f_8940_
   public net.minecraft.server.level.ServerPlayer m_9217_()V
   ```
   Those are `containerCounter` and `nextContainerCounter()`. FML applies them at runtime. They do not affect our compile classpath. We only need our own AT if *our* code touches those members.
6. **`@ExpectPlatform`.** `CompatUtil.isModLoaded` is already rewritten in the jar to `invokestatic immersive_aircraft/forge/CompatUtilImpl.isModLoaded`. There is no Architectury runtime dependency.
7. **Optional mods.** Ad Astra (`VehicleEntity.getGravity` behind `CompatUtil.isModLoaded("ad_astra")`), JEI and REI are only referenced lazily. None of them is needed to compile or run.

---

## 3. IA's Forge glue (what runs when)

All files are under `forge/src/main/java/immersive_aircraft/forge/`.

| Class | Bus / trigger | What it does |
|---|---|---|
| `CommonForge` (`@Mod("immersive_aircraft")`) | static init | `Main.MOD_LOADER = "forge"; new RegistrationImpl(); new NetworkHandlerImpl(); new CobaltFuelRegistryImpl();` |
| `CommonForge()` constructor | CONSTRUCT (parallel) | `DataLoaders.bootstrap(); Items.bootstrap(); Sounds.bootstrap(); Entities.bootstrap(); WeaponRegistry.bootstrap(); Messages.loadMessages(); DEF_REG.register(FMLJavaModLoadingContext.get().getModEventBus());` |
| `CommonForge.DEF_REG` / `TAB` | `DeferredRegister.create(CREATIVE_MODE_TAB, "immersive_aircraft")`, entry `"immersive_aircraft"` | Creative tab **`immersive_aircraft:immersive_aircraft`**. Title `itemGroup.immersive_aircraft.immersive_aircraft_tab`, icon = biplane, `displayItems` = `Items.getSortedItems()` (insertion order of `Items.items`). |
| `ClientForge` (MOD bus, CLIENT) | `FMLConstructModEvent` | Registers `ForgeBusEvents.RESOURCE_REGISTRY` loaders (the `BBModelLoader`) on `Minecraft.getInstance().getResourceManager()`. |
| | `FMLClientSetupEvent` | `Renderer.bootstrap(); WeaponRendererRegistry.bootstrap();`. Entity renderers go in via `EntityRenderers.register`. |
| | `RegisterKeyMappingsEvent` | `KeyBindings.list.forEach(event::register)` |
| | `RegisterColorHandlersEvent.Item` | Registers `ItemColors.ITEM_COLORS` (Item→ItemColor) and `ItemColors.ITEM_COLOR_PROVIDERS` (Supplier<Item>→ItemColor). |
| `ForgeOverlayRenderer` (MOD bus, CLIENT) | `RegisterGuiOverlaysEvent` | `event.registerAbove(VanillaGuiOverlay.FOOD_LEVEL.id(), "ia_overlay", (forgeGui, g, f, i, j) -> forgeGui.rightHeight += OverlayRenderer.renderOverlay(g, f, forgeGui.rightHeight));` → id **`immersive_aircraft:ia_overlay`** |
| `ForgeBusEvents` (FORGE bus) | `TickEvent.ClientTickEvent` | On the first tick, `ClientMain.postLoad()` (sets `Main.networkManager = new ClientNetworkManager()` and the camera getters). Then `ClientMain.tick()` every tick. |
| | `AddReloadListenerEvent` | Adds the data loaders: `UpgradeDataLoader` ("aircraft_upgrades") and `VehicleDataLoader` ("aircraft"). |
| | `OnDatapackSyncEvent` | Sends `VehicleUpgradesMessage` and `AircraftDataMessage` to the joining player, or to all players on reload. |
| | `ItemTooltipEvent` | Adds upgrade stat lines for any item with a `VehicleUpgrade` (§7.5). |
| | `PlayerEvent.BreakSpeed` | ×5 break speed while riding a `VehicleEntity`. |

* **No custom events.** IA posts no events and uses no IMC. A grep for `EVENT_BUS`, `.post(` and `InterModComms` found nothing.
* **Addon API.** The extension points are the public static registries in §6. The README lists them as the addon API: `InventoryVehicleEntity`, `VehicleStat`, `VehicleInventoryDescription`, `SlotRenderer`, `JsonConfig`, `NetworkHandler` and `Registration`.

---

## 4. cobalt `Registration` / `NetworkHandler` on Forge, and why we use our own

### 4.1 API (common, jar-verified)

`immersive_aircraft.cobalt.registration.Registration` (`common/cobalt/registration/Registration.java`):
```java
public static <T extends Entity> void register(EntityType<T> type, EntityRendererProvider<T> constructor)
public static <T> Supplier<T> register(Registry<? super T> registry, ResourceLocation id, Supplier<T> obj)
public static void registerDataLoader(String id, PreparableReloadListener loader)      // id wrapped with Main.locate -> IA namespace (ignored on Forge)
public static void registerResourceLoader(String id, PreparableReloadListener loader)
public abstract static class Impl { protected Impl() { INSTANCE = this; } ... }
```

`immersive_aircraft.cobalt.registration.CobaltFuelRegistry`: `public static CobaltFuelRegistry INSTANCE`, `public abstract int get(ItemStack stack)`, `public abstract ItemStack getCraftingRemainingItem(ItemStack stack)`. The Forge impl calls `ForgeHooks.getBurnTime(stack, null)`.

### 4.2 Forge impl (`forge/.../cobalt/registration/RegistrationImpl.java`)

* `register(registry, id, obj)` → `getRepo(id.getNamespace()).get(registry).register(id.getPath(), obj)`.
* `RegistryRepo.get` works like this:
  1. It looks up `RegistryManager.ACTIVE.getRegistry(registry.key().location())`.
  2. If that is a **Forge-wrapped** registry, it calls `DeferredRegister.create(reg, namespace)` and then `def.register(FMLJavaModLoadingContext.get().getModEventBus())`.
  3. Otherwise it adds the registry to `skipped` and returns `null`, which then NPEs in `register`.
* `ForgeRegistries` in 47.3.0 has **no creative-mode-tab registry**. That is why IA itself uses a hand-made `DeferredRegister` for its tab. Cobalt **cannot register creative tabs**.
* `registerEntityRenderer` → vanilla `EntityRenderers.register(type, constructor)`.
* `repos` is an unsynchronised `HashMap`.

### 4.3 Why not use it for skyforce

1. **Constructors run in parallel.**
   * `net.minecraftforge.fml.core.ModStateProvider` builds `CONSTRUCT` (and `COMMON_SETUP`, `SIDED_SETUP`, IMC, `COMPLETE`) as a `ParallelTransition`.
   * Our constructor can therefore run concurrently with IA's. If IA's `CommonForge` static init has not run yet, `Registration.INSTANCE` is `null`.
   * IA's own commit `fd80689` ("maybe fixed addon loading") made `NetworkHandlerImpl.registerMessage` `synchronized` for exactly this reason. `RegistrationImpl` was not fixed the same way.
2. **Implicit binding.** The `DeferredRegister` is bound to the mod bus of whichever mod's loading context is active on the calling thread. That is ours only if we call it from our own constructor or our own mod-bus event.
3. **No benefit.** IA recognises vehicles by class and by entity-type id (§5), not by registration route. A plain Forge `DeferredRegister` also gives us `RegistryObject` and creative-tab support.
4. **Don't touch IA's registry interfaces in our constructor.** That means `immersive_aircraft.Items`, `Entities` and `Sounds` (including `Items.baseProps()` and `Items.items`). Accessing them triggers interface initialisation, which calls `Registration.register` from *our* thread.

How the reference addons handle it (details in `addons.md`):
* **Immersive Machinery** calls cobalt from its constructor with `ordering="AFTER"`. That is racy, but it works in practice.
* **Man of Many Planes** defers to the first `RegisterEvent`.
* Both add their items to IA's `Items.items`, so they show up in IA's tab.

### 4.4 `NetworkHandler` (`common/cobalt/network/NetworkHandler.java`, `Message.java`)

```java
public abstract class Message { protected Message() {} public abstract void encode(FriendlyByteBuf b); public abstract void receive(Player e); }
public static <T extends Message> void registerMessage(Class<T> msg, Function<FriendlyByteBuf, T> constructor)                 // namespace Main.SHORT_MOD_ID = "ic_air"
public static <T extends Message> void registerMessage(String namespace, Class<T> msg, Function<FriendlyByteBuf, T> constructor)
public static void sendToServer(Message m)
public static void sendToPlayer(Message m, ServerPlayer e)
public static void sendToTrackingPlayers(Message m, Entity origin)
```

Forge impl (`forge/.../cobalt/network/NetworkHandlerImpl.java`):
* It creates one `SimpleChannel` per namespace: `NetworkRegistry.newSimpleChannel(new ResourceLocation(namespace, "main"), () -> "1", "1"::equals, "1"::equals)`. IA's channel is **`ic_air:main`**.
* Message ids are sequential per channel.
* Handler: `ctx.get().enqueueWork(() -> m.receive(ctx.get().getSender()))`. On the **client**, `getSender()` is `null`, so s2c `receive(Player)` gets `null`. IA's s2c messages route through `Main.networkManager` (a `ClientNetworkManager`) instead.
* `sendTo*` looks up the channel by `m.getClass()`. An unregistered class NPEs.

**Recommendation.** Use our own `SimpleChannel` `skyforce:main`, registered in our constructor or common setup. You get explicit client handling (`DistExecutor`/proxy) and no dependence on IA init order.

If you use IA's helper anyway, call `NetworkHandler.registerMessage("skyforce", …)` from `FMLCommonSetupEvent` (`enqueueWork`). That is after IA has constructed, and `registerMessage` is `synchronized`.

IA's own messages (`common/Messages.java`), for reference:

| Message | Dir | Payload / effect |
|---|---|---|
| `c2s.EnginePowerMessage(float engineTarget)` | C→S | `EngineVehicle#setEngineTarget` if the sender rides it |
| `c2s.CommandMessage(Key key, Vec3 velocity)`, `Key {DISMOUNT, INVENTORY, BOOST, DAMAGE}` | C→S | dismount (sets velocity) / open vehicle inventory / boost |
| `c2s.FireMessage(int slot, int index, Vector3f direction)` | C→S | `InventoryVehicleEntity#fireWeapon(slot, index, direction)` |
| `c2s.CollisionMessage`, `c2s.RequestInventory` | C→S | collision damage reported by the controlling client; inventory resync |
| `s2c.OpenGuiRequest`, `s2c.InventoryUpdateMessage`, `s2c.FireResponse`, `s2c.VehicleUpgradesMessage`, `s2c.AircraftDataMessage` | S→C | GUI open, slot sync, muzzle particles, upgrade/vehicle-data sync |

---

## 5. What makes IA treat an entity as one of its vehicles

There is no IA registry for "vehicle types". These are all the requirements:

1. **Subclass the IA hierarchy.** The hierarchy is `VehicleEntity` → `InventoryVehicleEntity` → `EngineVehicle` → `AircraftEntity` → `AirplaneEntity`/`Rotorcraft`/…; see `entities-physics.md`.
   * Every IA mixin and Forge hook checks `instanceof VehicleEntity`, `InventoryVehicleEntity` or `EngineVehicle`:
     * no crouch-dismount (`ClientPlayerEntityMixin.isCrouching`, `PlayerEntityMixin.wantsToStopRiding`)
     * E opens the vehicle inventory (`sendOpenInventory`)
     * camera roll and offset (`GameRendererMixin`, `CameraMixin` uses `vehicle.getZoom()`)
     * passenger pose
     * hitbox render
     * projectile hit-testing (`ProjectileUtilMixin`)
     * break speed ×5
     * HUD and health overlay
   * Constructor signatures:
     * `public VehicleEntity(EntityType<? extends VehicleEntity> entityType, Level world, boolean canExplodeOnCrash)`
     * `public AirplaneEntity(EntityType<? extends AircraftEntity> entityType, Level world, boolean canExplodeOnCrash)`
     * `public EngineVehicle(EntityType<? extends EngineVehicle> entityType, Level world, boolean canExplodeOnCrash)`
2. **Data file keyed by entity-type id.**
   * `VehicleEntity` constructor: `identifier = BuiltInRegistries.ENTITY_TYPE.getKey(getType());`
   * `getVehicleData()` returns `VehicleDataLoader.get(identifier)`.
   * Entity `skyforce:f16` therefore needs **`data/skyforce/aircraft/f16.json`**. Seats, slots, weapon mounts, stats, hitboxes and trails all come from there; see `entities-physics.md`.
   * Without the file the vehicle falls back to an empty `VehicleData`: 0 passenger positions, so nobody can board.
   * The data is synced to clients by `AircraftDataMessage`.
3. **Override `public Item asItem()`.** The default in `VehicleEntity` returns `net.minecraft.world.item.Items.STICK`. `drop()` writes `addItemTag(tag)` into `new ItemStack(asItem())`, and `getPickResult()` also uses `asItem()`.

---

## 6. Hooks an addon can call (exact signatures, call timing)

| Hook | Signature (source file) | When / notes |
|---|---|---|
| Weapon logic | `public static void register(ResourceLocation id, WeaponConstructor constructor)` with `Weapon create(VehicleEntity entity, ItemStack itemStack, WeaponMount mount, int slot)` (`common/WeaponRegistry.java`) | `id` = the **item** registry id. Lookup is `REGISTRY.get(BuiltInRegistries.ITEM.getKey(weapon.getItem()))`. Plain `HashMap`: register in `FMLCommonSetupEvent#enqueueWork`. See `weapons.md`. |
| Weapon renderer | `public static void register(ResourceLocation id, WeaponRenderer<? extends Weapon> renderer)` (`common/WeaponRendererRegistry.java`) | client, `FMLClientSetupEvent#enqueueWork` |
| Custom stat | `public static VehicleStat register(String name, boolean positive, float defaultValue)` / `register(String name, boolean positive)` (`common/item/upgrade/VehicleStat.java`) | Must happen before the first datapack load (common setup is fine). `VehicleData` and `DataLoader.getAircraftUpgrade` look stats up by JSON key in `VehicleStat.STATS`. |
| Upgrade values from code | `VehicleUpgradeRegistry.INSTANCE.setUpgrade(Item item, VehicleUpgrade upgrade)` | **Wiped on every datapack reload** (`UpgradeDataLoader.apply` calls `reset()`). Use `data/<ns>/aircraft_upgrades/<item>.json` instead (§14). |
| Slot types | `public static String registerSlotType(String name, SlotDescription.SlotDescriptionFactory slotFactory, SlotDescription.SlotDescriptionDecoder slotDecoder)` (`common/entity/inventory/VehicleInventoryDescription.java`)<br>Factory: `SlotDescription construct(String type, int index, int x, int y, JsonObject json)`<br>Decoder: `SlotDescription decode(String type, FriendlyByteBuf buffer)` | common setup. Built-ins: `inventory`, `boiler`, `weapon` (accepts **`WeaponItem.class`**), `upgrade`, `booster` (`FireworkRocketItem`), `banner`. |
| Slot renderer | `public static void register(String type, Renderer renderer)`, `void render(VehicleScreen screen, GuiGraphics context, SlotDescription slot, int mouseX, int mouseY, float delta)` (`common/client/gui/SlotRenderer.java`) | client |
| Inventory GUI | `public static void register(Class<?> clazz, OpenGuiRequestHandler handler)`, `void handle(InventoryVehicleEntity vehicle, LocalPlayer player, OpenGuiRequest message)` (`common/client/gui/VehicleScreenRegistry.java`) | Exact-class lookup with `getOrDefault(vehicle.getClass(), DEFAULT)` |
| Dye colours | `public static ItemColor getDyeColor(int defaultColor)`; maps `ITEM_COLORS`, `ITEM_COLOR_PROVIDERS` (`common/ItemColors.java`) | Simpler: register our own `RegisterColorHandlersEvent.Item` handler. Note `ItemColors` imports client classes: client-only. |
| bbmodel anim variables | `BBAnimationVariables.register(String name)` | see `rendering-models.md` |
| Config base class | `public static <T extends JsonConfig> T loadOrCreate(T defaultConfig, Class<T> jsonClass)` (`common/config/JsonConfig.java`) | §12 |

---

## 7. Items

All in `common/item/`; signatures verified in the jar.

### 7.1 `VehicleItem` and placement

```java
public class VehicleItem extends DescriptionItem {
    public interface VehicleConstructor { VehicleEntity create(Level world); }
    public VehicleItem(Properties settings, VehicleConstructor constructor)                 // onWater = true
    public VehicleItem(Properties settings, VehicleConstructor constructor, boolean onWater)
    public InteractionResultHolder<ItemStack> use(Level world, Player user, InteractionHand hand)   // SRG m_7203_
    public void appendHoverText(ItemStack stack, @Nullable Level world, List<Component> tooltip, TooltipFlag context)
}
```

What `use()` does, on both sides:
1. It ray-casts with `getPlayerPOVHitResult(world, user, onWater ? ClipContext.Fluid.ANY : ClipContext.Fluid.NONE)`.
   * MISS → action-bar message `immersive_aircraft.tooltip.no_target`, then `pass`.
2. On a BLOCK hit:
   * `entity = constructor.create(world)`
   * `entity.fromItemStack(itemStack)` (reads stack NBT through `readItemTag`: inventory, upgrades, colour, …)
   * `setPos(hit location)`
   * `setYRot(user.getYRot())`
3. If `!world.noCollision(entity, entity.getBoundingBox())` → `immersive_aircraft.tooltip.no_space`, then `fail`.
4. Server side: `addFreshEntity`, `gameEvent(ENTITY_PLACE)`, and shrink the stack unless `instabuild`.
5. It awards the `ITEM_USED` stat and returns `sidedSuccess`.
6. The tooltip adds `immersive_aircraft.tooltip.inventory` (item count) if the NBT has `Inventory`.

Use `onWater=false` for tanks and cars (no placing on a water surface).

### 7.2 `AircraftItem` / `DyeableAircraftItem`

```java
public class AircraftItem extends VehicleItem {
    public interface AircraftConstructor extends VehicleConstructor { AircraftEntity create(Level world); }
    public AircraftItem(Properties settings, AircraftConstructor constructor)
}
public class DyeableAircraftItem extends AircraftItem implements DyeableLeatherItem {
    public DyeableAircraftItem(Properties settings, AircraftConstructor constructor)   // also CauldronInteraction.WATER.put(this, DYED_ITEM)
}
```

For non-`AircraftEntity` vehicles (tanks, AA, artillery built on `EngineVehicle`/`InventoryVehicleEntity`), use `VehicleItem` directly.

### 7.3 `WeaponItem`

```java
public class WeaponItem extends DescriptionItem {
    public WeaponItem(Properties settings, WeaponMount.Type mountType)
    public WeaponMount.Type getMountType()
}
```

* Our guns, bomb racks, missile pylons and flare dispensers **must extend `WeaponItem`**. That is the only way they fit in a `weapon` slot (`TypedSlotDescription(..., WeaponItem.class, 1)`).
* They also need a `WeaponRegistry` entry under the same item id.
* The tooltip prefix is `item.immersive_aircraft.item.weapon` ("Aircraft Weapon", from IA's lang).
* `WeaponMount.Type` values used by IA: `ROTATING`, `FRONT`, `DROP`. See `weapons.md`.

### 7.4 `DescriptionItem`

`public abstract class DescriptionItem extends Item`. It appends `Component.translatable(getDescriptionId() + ".description")` wrapped at 180 px, in grey italics.
→ **Every skyforce vehicle and weapon item needs a lang key `item.skyforce.<id>.description`**, otherwise the raw key shows in the tooltip.

### 7.5 Upgrade items

Any `Item` becomes an upgrade if `data/<item_ns>/aircraft_upgrades/<item_path>.json` exists. `UpgradeSlot` accepts `VehicleUpgradeRegistry.INSTANCE.hasUpgrade(item)`. Tooltip lines use the key `immersive_aircraft.upgrade.<stat name lowercased>`, formatted `+#;-#` of value×100. Custom stats need that key in our lang file. Lang keys are global, so `assets/skyforce/lang/en_us.json` works.

### 7.6 IA ids usable in recipes and tags

* **Items:** `hull`, `engine`, `sail`, `propeller`, `boiler`, `airship`, `cargo_airship`, `warship`, `biplane`, `gyrodyne`, `quadrocopter`, `bamboo_hopper`, `rotary_cannon`, `heavy_crossbow`, `telescope`, `bomb_bay`, `enhanced_propeller`, `eco_engine`, `nether_engine`, `steel_boiler`, `industrial_gears`, `sturdy_pipes`, `gyroscope`, `gyroscope_hud`, `gyroscope_dials`, `hull_reinforcement`, `improved_landing_gear`. All in namespace `immersive_aircraft`. Plain parts are `new Item(baseProps().stacksTo(8))`, and vehicles and weapons use `stacksTo(1)`.
* **Entities:** `gyrodyne`, `biplane`, `airship`, `cargo_airship`, `warship`, `quadrocopter`, `bamboo_hopper`, `bullet`, `tiny_tnt`.

---

## 8. Creative tab

IA's tab is `immersive_aircraft:immersive_aircraft` (§3). It shows `Items.items` in insertion order.

Options:
* **(Recommended) our own tab**, via `DeferredRegister.create(Registries.CREATIVE_MODE_TAB, "skyforce")`.
* **Also list in IA's tab** via `BuildCreativeModeTabContentsEvent` (mod bus). Check `event.getTabKey().equals(ResourceKey.create(Registries.CREATIVE_MODE_TAB, new ResourceLocation("immersive_aircraft", "immersive_aircraft")))`, then call `event.accept(...)`. `accept(Supplier<? extends ItemLike>)` exists in 47.3.0.
* MoMP style: `immersive_aircraft.Items.items.add(supplier)`. Do this only after construction (§4.3).

---

## 9. Sounds

### 9.1 IA's sound events

`common/Sounds.java`: `Registration.register(BuiltInRegistries.SOUND_EVENT, id, () -> SoundEvent.createVariableRangeEvent(id))`. The ids are:
* `engine_start`, `engine_start_bamboo_hopper`, `engine_start_warship`
* `warship`
* `propeller`, `propeller_bamboo_hopper`, `propeller_small`, `propeller_tiny`
* `woosh`, `repair`, `cannon`

### 9.2 `sounds.json` format

`assets/immersive_aircraft/sounds.json` from the jar: every event has a single sound with `"attenuation_distance": 24`. The exception is `repair`, which has 6 variants (`repair_0..5`). Example:

```json
"engine_start": { "sounds": [ { "name": "immersive_aircraft:engine_start", "attenuation_distance": 24 } ] }
```

Ours go in `assets/skyforce/sounds.json` + `assets/skyforce/sounds/*.ogg`. Register them with our own `DeferredRegister<SoundEvent>` using `SoundEvent.createVariableRangeEvent(new ResourceLocation("skyforce", name))`. Jets probably want a much larger `attenuation_distance` (e.g. 96–160).

### 9.3 How a vehicle picks its sounds

Overridable `protected` methods in `common/entity/EngineVehicle.java`:

```java
protected SoundEvent getEngineStartSound()   // default Sounds.ENGINE_START
protected SoundEvent getEngineSound()        // default Sounds.PROPELLER
protected float getEngineVolume()            // default 0.25f
protected float getEnginePitch()             // default 1.0f
protected float getEngineReactionSpeed()     // default 20.0f (engine spin-up steps / ACCELERATION stat)
```

| Vehicle | Start sound | Running sound |
|---|---|---|
| default / Biplane | `ENGINE_START` | `PROPELLER` |
| Airship (+ Cargo) | default | `PROPELLER_SMALL` |
| Quadrocopter | default | `PROPELLER_TINY` |
| Gyrodyne | `WOOSH` | `WOOSH` |
| BambooHopper | `ENGINE_START_BAMBOO_HOPPER` | `PROPELLER_BAMBOO_HOPPER` |
| Warship | `ENGINE_START_WARSHIP` | `WARSHIP` |

Weapons: `BulletWeapon#getSound()` defaults to `SoundEvents.CROSSBOW_SHOOT`, and `RotaryCannon` uses `Sounds.CANNON`. Repair plays `Sounds.REPAIR` server-side.

### 9.4 Playback mechanics

These are client-side, from `EngineVehicle.tick()`:

```java
engineSound += getEnginePower() * 0.25f;
if (engineSound > 1.0f) { engineSound--; if (isFuelLow()) engineSound -= random.nextInt(2);
    level().playLocalSound(getX(), getY() + getBbHeight() * 0.5, getZ(), getEngineSound(), getSoundSource(),
        Math.min(1.0f, getEngineVolume() + engineSpinUpStrength), (random.nextFloat() * 0.1f + 0.95f) * getEnginePitch(), false); }
```

* At full power that is one **non-looping** instance every 4 ticks.
* The start sound is played from `setEngineTarget` when the target goes from 0 to >0 (volume 1.5).

For a jet whine, choose one:
* **(a)** Make `getEngineSound()` a ~0.2–0.4 s overlapping chunk and scale `getEnginePitch()` with throttle.
* **(b)** Return `net.minecraft.sounds.SoundEvents.EMPTY` (`minecraft:intentionally_empty`) and play our own looping `AbstractTickableSoundInstance` from client code. I verified in the bytecode that `SoundEngine.play` checks `SoundManager.INTENTIONALLY_EMPTY_SOUND` and returns silently.

---

## 10. Networking

See §4.4. Weapon firing runs through `public void clientFireWeapons(Entity entity)` (in `InventoryVehicleEntity`, overridden in `WarshipEntity`), which sends a `FireMessage`.

---

## 11. Controls

### 11.1 Key mappings (`common/client/KeyBindings.java`)

On Forge, `Config.useCustomKeybindSystem && Main.MOD_LOADER.equals("fabric")` is false. The **`FallbackKeyMapping` branch is always used**: the key is bound to `InputConstants.UNKNOWN`, and `isDown()`/`consumeClick()` delegate to the vanilla key while the mapping is still at its default.

The category for all of them is `"itemGroup.immersive_aircraft.immersive_aircraft_tab"`.

| Field | Translation key | Default on Forge | Used for |
|---|---|---|---|
| `left` | `key.immersive_aircraft.fallback_control_left` | → `options.keyLeft` (A) | `movementX = +1` |
| `right` | `…fallback_control_right` | → `keyRight` (D) | `movementX = -1` |
| `forward` | `…fallback_control_forward` | → `keyUp` (W) | `movementZ` when `!useAirplaneControls()` |
| `backward` | `…fallback_control_backward` | → `keyDown` (S) | 〃 |
| `up` | `…fallback_control_up` | → `keyJump` (Space) | `movementY = +1` (airplanes: throttle +0.1/tick) |
| `down` | `…fallback_control_down` | → `keyShift` (L-Shift) | `movementY = -1` (airplanes: throttle down + brake); also shows `mount.onboard` when stopped on the ground |
| `pull` | `…fallback_control_pull` | → `keyDown` (S) | `movementZ` when `useAirplaneControls()` |
| `push` | `…fallback_control_push` | → `keyUp` (W) | 〃 |
| `use` | `…fallback_use` | → `keyUse` (RMB) | `ClientMain.tick`: `vehicle.clientFireWeapons(player)` when riding an `InventoryVehicleEntity` for >20 ticks with an empty main hand |
| `dismount` | `key.immersive_aircraft.dismount` | **R** (`GLFW_KEY_R`) | `CommandMessage(DISMOUNT)` if on ground, or on a 2nd press within 20 ticks |
| `boost` | `key.immersive_aircraft.boost` | **B** (`GLFW_KEY_B`) | `CommandMessage(BOOST)` if `canBoost()` |

Also: vanilla **E** while riding an `InventoryVehicleEntity` sends `CommandMessage(INVENTORY)` instead of opening the player inventory (`ClientPlayerEntityMixin`).

The `multi_*` keys (`MultiKeyMapping`) are Fabric-only.

### 11.2 Input flow

There is **no per-tick input packet**. In `VehicleEntity.tick()`:
1. `tickPilot()` (private) runs for the local player pilot.
2. It calls `setInputs(getMovementMultiplier(left,right), getMovementMultiplier(up,down), getMovementMultiplier(push|forward, pull|backward))`.
3. `if (isControlledByLocalInstance()) { updateVelocity(); …; updateController(); move(MoverType.SELF, getDeltaMovement()); }`

So the pilot's **client simulates** the flight, and vanilla vehicle-move packets sync the position. Only these discrete actions go to the server:
* engine target: `EngineVehicle#setEngineTarget` sends `EnginePowerMessage` when it changes
* fire: `FireMessage`
* commands: `CommandMessage`
* collision damage: `CollisionMessage`

Hooks for our two control modes (no mixin needed):
* `public void setInputs(float x, float y, float z)` is public and non-final. Override it in our vehicle class to substitute mouse-aim-derived values. It is only called with key values for the local pilot.
* `protected float movementX, movementY, movementZ;`
* `protected boolean useAirplaneControls()`
* Camera-related fields used by IA's mixins: `public boolean adaptPlayerRotation` on the vehicle (roll and pitch the camera) and `getZoom()` (third-person distance). Physics details are in `entities-physics.md`.

### 11.3 Our key mappings

Register them in our own `RegisterKeyMappingsEvent` handler (mod bus, client) under our own category, e.g. `key.categories.skyforce`.

Keys to avoid:
* IA: `R`, `B`
* vanilla: W A S D Space L-Shift L-Ctrl E Q F T Tab / P L C X 1-9 F1-F3 F5 F11, plus LMB/RMB/MMB

Free defaults suggested: `V` toggle control mode, `G` flares, `Z` cycle weapon, `H` lock target, `N` special/orbital. These are suggestions; check for conflicts in the Controls screen.

Read our keys in a `TickEvent.ClientTickEvent` (FORGE bus) handler. Send our own packets on `skyforce:main`. On the server, validate `player.getRootVehicle() instanceof <OurVehicle>`.

---

## 12. Config

* **File:** `./config/immersive_aircraft.json`, relative to the game directory (`run/` in dev). It is written by Gson, **not synced** between server and client, and loaded once in the static `Config.INSTANCE = loadOrCreate(new Config(Main.MOD_ID), Config.class)`.
* **Version reset:** `JsonConfig.version` must equal `getVersion()` (= 1, package-private), otherwise the file is reset to defaults.
* **Access:** `public static Config getInstance()`. The fields are public and mutable.

`common/config/Config.java` fields (defaults):

| Field | Default | Field | Default |
|---|---|---|---|
| `enableDropsForNonPlayer` | true | `burnFuelInCreative` | false |
| `enableCrashExplosion` | true | `acceptVanillaFuel` | true |
| `enableCrashBlockDestruction` | false | `useCustomKeybindSystem` | true (Fabric only) |
| `enableCrashFire` | false | `showHotbarEngineGauge` | true |
| `crashExplosionRadius` | 2.0 | `weaponsAreDestructive` | false |
| `crashDamage` | 2.0 | `dropAircraft` | true |
| `preventKillThroughCrash` | true | `dropInventory` | true |
| `healthBarRow` | 0 | `dropUpgrades` | false |
| `damagePerHealthPoint` | 30 | `regenerateHealthEveryNTicks` | 0 |
| `separateCamera` | true | `requireShiftForRepair` | false |
| `useThirdPersonByDefault` | true | `defaultCanEnter` | true |
| `enableTrails` | true | `rotaryCannonDamage` | 5.0 |
| `renderDistance` | 192.0 | `heavyCrossBowVelocity` | 3.0 |
| `fuelConsumption` | 1.0 | `canEnter` | `{"minecraft:player": false, "#immersive_aircraft:water_animals": false}` |
| `windClearWeather` | 1.0 | `bombBayEntity` | `{"minecraft:egg": "minecraft:chicken"}` |
| `windRainWeather` | 3.0 | `fuelList` | `{"minecraft:blaze_powder": 1200}` |
| `windThunderWeather` | 3.0 | `validDimensions` | overworld/nether/end = true |
| `repairSpeed` | 0.025 | `gunpowderAmmunition` | `{"minecraft:gunpowder": 100}` |
| `repairExhaustion` | 0.5 | `arrowAmmunition` | arrow / tipped_arrow / spectral_arrow = 100 |
| `collisionDamage` | true | `bombBayAmmunition` | `{"minecraft:tnt": 100}` |
| `collisionDamageMultiplier` | 40.0 | | |

* `Config` is `final`. For our own config, either:
  * extend `JsonConfig` (`public JsonConfig(String name)`, annotations `@BooleanConfigEntry/@FloatConfigEntry/@IntegerConfigEntry` with RUNTIME retention, `loadOrCreate(new SkyforceConfig("skyforce"), SkyforceConfig.class)`), or
  * **(preferred)** use Forge `ForgeConfigSpec`. A `SERVER` config is synced to clients, which matters for weapon balance and the orbital cooldown.
* IA's ammo maps (`gunpowderAmmunition` etc.) are what IA weapons consume. Our weapons can define their own ammo rules; see `weapons.md`.

---

## 13. HUD

### 13.1 IA's overlay

`common/client/OverlayRenderer.java`, called through `immersive_aircraft:ia_overlay` (above `FOOD_LEVEL`). `public static int renderOverlay(GuiGraphics context, float tickDelta, int barHeightOffset)` draws three things:
1. **Engine gauge.** Drawn if `Config.showHotbarEngineGauge` and the root vehicle is an `EngineVehicle` with `getGuiStyle() == EngineVehicle.GUI_STYLE.ENGINE`. Override `public GUI_STYLE getGuiStyle()` to return `NONE` to hide it.
2. **Electronic HUD / mechanical dials.** Drawn when `aircraft.getProperties().get(VehicleStat.HUD) == 0` or `… DIALS) == 0`.
   * The stat defaults are `-1`. `get()` = base × total upgrade, and the `gyroscope_hud` / `gyroscope_dials` upgrades contribute `-1` (×0).
   * → To **always** show IA's HUD on a jet, put `"hud": 0.0` (or `"dials": 0.0`) in the vehicle JSON `properties`.
   * Source comment: "hud currently supports biplane / warship".
3. **Vehicle health hearts** for any `VehicleEntity`, at row `Config.healthBarRow`. Returns 10, which adds to `forgeGui.rightHeight`.

Indicators (`common/client/hud/`):
* `SpeedIndicator`, `AltIndicator`, `AzimuthIndicator`, `AttitudeIndicator`, `VectorIndicator`, `WarningIndicator`. Each is a `public static final … INSTANCE`, and all implement `Indicator`:
  ```java
  void update(Minecraft client, EngineVehicle aircraft);
  void drawDashboard(GuiGraphics context, Minecraft client, int baseX, int baseY, EngineVehicle aircraft, int color);
  void drawHUD(GuiGraphics context, Minecraft client, int baseX, int baseY, int width, EngineVehicle aircraft, int color, int[] edge);
  void drawDials(GuiGraphics context, Minecraft client, int baseX, int baseY, int scale, EngineVehicle aircraft);
  ```
* The array `static final Indicator[] INDICATORS` is package-private, so new indicators **cannot be appended**.

Reusable helpers (public static on `OverlayRenderer`):
* `renderLine(GuiGraphics context, int x01, int y01, int x02, int y02, int color)` (+ overloads with `boolean dotLine` and `boolean dotLine, boolean dropShadow`)
* `drawScrew(GuiGraphics context, int x, int y, int scale, boolean r, int color)`
* `drawDialOutline(GuiGraphics context, int baseX, int baseY, int scale)`
* `OverlayRenderer.INSTANCE.tick` (0..59 counter)
* `immersive_aircraft.client.hud.Colors` (`colorFG`, `colorHD1`, …; public static ints)

Warning state on `EngineVehicle`:
* Fields: `public int mainWarning`, **`public int mslWarning`**, `public final EnumMap<Cautions,Integer> cautions` (`PULL_UP`, `VOID`, `DAMAGED`). All are decremented every tick in `EngineVehicle.tick()`.
* **IA never sets `mslWarning`.** It is a ready-made hook: set `vehicle.mslWarning = 10` client-side while a missile is locked or inbound. `WarningIndicator` then blinks "MSL" and plays a double `NOTE_BLOCK_PLING`.
* Caveat: this only happens when IA's HUD or dials are active, because `Indicator.update` runs only then.

### 13.2 Our HUD

* Register it on the mod bus (client) with `RegisterGuiOverlaysEvent#registerAboveAll(String id, IGuiOverlay overlay)` or `registerAbove(ResourceLocation other, String id, IGuiOverlay overlay)`. `IGuiOverlay.render(ForgeGui gui, GuiGraphics g, float partialTick, int screenWidth, int screenHeight)`.
* To suppress IA's overlay for our vehicles: in a FORGE-bus `RenderGuiOverlayEvent.Pre` handler (`@Cancelable`), cancel when `event.getOverlay().id().equals(new ResourceLocation("immersive_aircraft", "ia_overlay"))` and the player rides our vehicle. This also hides IA's health hearts.

---

## 14. Data formats (all vanilla, no custom serializers)

* **Recipes.**
  * All 27 IA recipes are `"type": "minecraft:crafting_shaped"`. Each key is an **array** of ingredients, for example:
    ```json
    "key": { "H": [ { "item": "immersive_aircraft:hull" } ] }, "result": { "item": "immersive_aircraft:biplane" }
    ```
  * IA registers no `RecipeSerializer` or `RecipeType`. Ours go in `data/skyforce/recipes/*.json` and can use IA parts as ingredients.
* **Recipe unlocks.** Advancement `data/immersive_aircraft/advancements/misc/aircraftery.json` unlocks the recipes on `minecraft:inventory_changed` with an iron ingot. A similar one for ours is optional.
* **Vehicle data.** `data/<entity_ns>/aircraft/<entity_path>.json`, loaded by `VehicleDataLoader` (`SimpleJsonResourceReloadListener` "aircraft", all namespaces). Keys: `properties` (stat names from `VehicleStat.STATS`; missing → `defaultValue`), `inventorySlots`, `weaponMounts`, `passengerPositions`, `boundingBoxes`, `trails`. See `entities-physics.md`.
* **Upgrades.** `data/<item_ns>/aircraft_upgrades/<item_path>.json` maps stat name → float. Negative values multiply the stat by (1+v), positive values add. Example `nether_engine.json`: `{"engineSpeed": 0.4, "fuel": 0.3}`.
* **Tags.** `immersive_aircraft:aircraft`, `immersive_aircraft:upgrades` and `immersive_aircraft:weapons` (items), and `immersive_aircraft:water_animals` (entity types; used by the `canEnter` config).
  * IA's **code does not read the item tags**. Adding our items to them (`"replace": false`) is only for cross-mod compatibility.
* **Models.** bbmodels live at `assets/<ns>/objects/<name>.bbmodel` and become id `<ns>:<name>` (`BBModelLoader`: prefix `objects/`, suffix `.bbmodel`, all namespaces). See `rendering-models.md`.
* **Unused files.** `assets/immersive_aircraft/default_item_colors.json` exists, but nothing in the code reads it.
* **Lang keys we must provide:**
  * `item.skyforce.<id>` and `item.skyforce.<id>.description`
  * `entity.skyforce.<id>`
  * our tab title
  * `key.skyforce.*` and `key.categories.skyforce`
  * `immersive_aircraft.upgrade.<customstat>` for any custom `VehicleStat`

---

## 15. Skeleton for skyforce

Forge 47, official mappings. Not compiled here.

```java
package com.craftostudio.skyforce;

@Mod(SkyForce.MOD_ID)
public final class SkyForce {
    public static final String MOD_ID = "skyforce";

    public static final DeferredRegister<EntityType<?>> ENTITY_TYPES = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, MOD_ID);
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, MOD_ID);
    public static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, MOD_ID);
    public static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MOD_ID);

    // F16Entity extends immersive_aircraft.entity.AirplaneEntity; ctor (EntityType<? extends AircraftEntity>, Level)
    public static final RegistryObject<EntityType<F16Entity>> F16 = ENTITY_TYPES.register("f16",
            () -> EntityType.Builder.<F16Entity>of(F16Entity::new, MobCategory.MISC)
                    .sized(3.0f, 1.5f).clientTrackingRange(16).fireImmune()
                    .build(MOD_ID + ":f16"));
    public static final RegistryObject<Item> F16_ITEM = ITEMS.register("f16",
            () -> new AircraftItem(new Item.Properties().stacksTo(1), level -> new F16Entity(F16.get(), level)));
    // ground vehicle: new VehicleItem(props, level -> new TankEntity(TANK.get(), level), false)

    public static final RegistryObject<SoundEvent> JET_ENGINE = SOUNDS.register("jet_engine",
            () -> SoundEvent.createVariableRangeEvent(new ResourceLocation(MOD_ID, "jet_engine")));

    public static final RegistryObject<CreativeModeTab> TAB = TABS.register(MOD_ID, () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.skyforce"))
            .icon(() -> F16_ITEM.get().getDefaultInstance())
            .displayItems((params, out) -> ITEMS.getEntries().forEach(o -> out.accept(o.get())))
            .build());

    public SkyForce() {
        IEventBus bus = FMLJavaModLoadingContext.get().getModEventBus();
        ENTITY_TYPES.register(bus); ITEMS.register(bus); SOUNDS.register(bus); TABS.register(bus);
        bus.addListener(this::commonSetup);
        // own SimpleChannel "skyforce:main" here (no IA statics touched in the constructor)
    }

    private void commonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {   // main thread, after every mod (incl. IA) is constructed
            WeaponRegistry.register(new ResourceLocation(MOD_ID, "gun_pod"), GunPodWeapon::new);   // item id == weapon id
            // VehicleStat.register("afterburner", true, 0.0f); VehicleInventoryDescription.registerSlotType(...)
        });
    }
}
```

In the entity: `@Override public Item asItem() { return SkyForce.F16_ITEM.get(); }`, and `@Override protected SoundEvent getEngineSound() { … }`.

Client (`@Mod.EventBusSubscriber(modid = "skyforce", bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)`, public static `@SubscribeEvent` methods):
* `EntityRenderersEvent.RegisterRenderers`: `event.registerEntityRenderer(SkyForce.F16.get(), F16Renderer::new)`
* `RegisterKeyMappingsEvent`: `event.register(new KeyMapping("key.skyforce.toggle_control_mode", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_V, "key.categories.skyforce"))`
* `RegisterGuiOverlaysEvent`: `event.registerAboveAll("hud", SkyForceHud::render)`
* `RegisterColorHandlersEvent.Item` (dyeable only): `event.register(immersive_aircraft.ItemColors.getDyeColor(0x8A9BA8), SkyForce.F16_ITEM.get())`
* `FMLClientSetupEvent#enqueueWork`: `WeaponRendererRegistry.register(...)`, `SlotRenderer.register(...)`

---

## 16. Unverified / risks

* **No ForgeGradle build or `runClient` was performed.**
  * The mixin refmap properties are the standard fix. They are not run-tested here.
  * The mXparser JiJ-in-dev behaviour is inferred from FML locator classes (§2.3.4).
* **Parallel construct.** This is verified from FML bytecode (`ParallelTransition` for `CONSTRUCT`). That our constructor can actually race IA's is inferred, though the IA commit `fd80689` supports it.
* **Upgrades set from code are wiped on reload.** `VehicleUpgradeRegistry` is cleared on every datapack reload, so code-set upgrades do not survive.
* **`VehicleStat` registration timing.** The `VehicleStat.STATS` lookup is a plain `HashMap`. Register on the main thread, before data loads.
* **`SoundEvents.EMPTY` as engine sound.** The silent skip is bytecode-verified. Volume, pitch and spin-up logic still run (harmless).
