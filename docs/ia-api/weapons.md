# Immersive Aircraft 1.5.0 (Forge 1.20.1): weapons and combat API

This is a reference for the **skyforce** addon (`com.craftostudio.skyforce`). It covers every IA class an addon touches to add a weapon, an ammo type, a projectile, a weapon model or a fire packet.

## 0. Sources and version check

| What | Path |
|---|---|
| IA jar (runtime target) | `C:\Users\Sayan\AppData\Local\Temp\claude\89d6f6adfb8dfaf7\91ce9c38-0051-4ae7-b2fa-a419cb071c1d\scratchpad\ref\ia.jar` |
| IA source, common code (`SRC` below) | `C:\Users\Sayan\AppData\Local\Temp\claude\89d6f6adfb8dfaf7\91ce9c38-0051-4ae7-b2fa-a419cb071c1d\scratchpad\ref\ia-src\common\src\main\java\immersive_aircraft\` |
| IA resources (`RES` below) | `...\ia-src\common\src\main\resources\` |
| IA Forge glue (`FORGE` below) | `...\ia-src\forge\src\main\java\immersive_aircraft\forge\` |

- `META-INF/mods.toml` in the jar says `version = "1.5.0+1.20.1"`. Running `git describe --tags` on the source checkout gives `1.5.0+1.20.1`, so **the source is exactly the jar's version**.
- Every signature below was checked with `javap -p` against the jar. Vanilla overrides in the jar use SRG names (`m_8119_` = `tick`, `m_5857_` = `mayPlace`, and so on), so the addon must depend on IA through `fg.deobf(...)`.
- IA bundles mXparser as jar-in-jar: `META-INF/jars/MathParser.org-mXparser-5.2.1.jar`, coordinates `org.mariuszgromada.math:MathParser.org-mXparser:5.2.1`. If the addon touches `BBAnimationVariables` (its public `REGISTRY` holds `org.mariuszgromada.math.mxparser.Argument`), add that library to the dev classpath as well.
- The IA `mods.toml` declares no API or extension mechanism. Everything below is plain public Java: static registries and subclassing.
- `combat/**` is **not combat logic**. It holds the JEI/REI GUI exclusion-zone compat ("combat" is a pun on "compat"). See §12.

---

## 1. The whole pipeline at a glance

```
[data] aircraft/<vehicle>.json  "inventorySlots":[{type:"weapon",...}]  +  "weaponMounts":[{FRONT:[..],ROTATING:[..],DROP:[..]}, ...]
          |  VehicleData parses it: per weapon slot index -> Map<WeaponMount.Type, List<WeaponMount>>
          v
[item]  WeaponItem(props, WeaponMount.Type)  is placed in a "weapon" slot (TypedSlot accepts only WeaponItem subclasses)
          |
          v  every tick, BOTH sides: InventoryVehicleEntity.tick()
        WeaponRegistry.get(stack)  (looked up by the ITEM registry id)  ->  WeaponConstructor.create(vehicle, stack, mount, slotIndex)
        one Weapon instance per WeaponMount of the item's mount type, stored in Map<Integer, List<Weapon>> weapons
        weapon.setGunnerOffset(..) ; weapon.tick()
          |
[client] ClientMain.tick(): KeyBindings.use held (default: vanilla right click) and main hand empty
          -> vehicle.clientFireWeapons(player) -> weapon.clientFire(index)   (the weapon itself gates cooldown or rate)
          -> NetworkHandler.sendToServer(new FireMessage(slot, index, direction))
          |
[server] FireMessage.receive(player) -> ((InventoryVehicleEntity) player.getVehicle()).fireWeapon(slot, index, dir)
          -> weapons.get(slot).get(index).fire(dir)
          -> BulletWeapon.fire: spentAmmo(...) -> getBullet(...) -> level.addFreshEntity(...)
             -> FireResponse (s2c, sent to every player in the level) -> ClientNetworkManager.handleFire (flame and smoke particles)
          |
[client render] InventoryVehicleRenderer.renderLocal -> WeaponRendererRegistry.get(weapon) (by ITEM id)
          -> WeaponRenderer.render: mulPoseMatrix(mount.transform()), weapon.setAnimationVariables(..), BBModelRenderer.renderModel(BBModelLoader.MODELS.get(id))
```

---

## 2. `immersive_aircraft.entity.weapon.Weapon` (abstract base)

File: `SRC\entity\weapon\Weapon.java`. The jar's javap matches it 1:1.

```java
public abstract class immersive_aircraft.entity.weapon.Weapon {
  private final VehicleEntity entity;
  private final ItemStack stack;
  private final WeaponMount mount;
  private final int slot;
  private int gunnerOffset;
  public Weapon(immersive_aircraft.entity.VehicleEntity entity, net.minecraft.world.item.ItemStack stack, immersive_aircraft.entity.misc.WeaponMount mount, int slot);
  public immersive_aircraft.entity.VehicleEntity getEntity();
  public net.minecraft.world.item.ItemStack getStack();
  public immersive_aircraft.entity.misc.WeaponMount getMount();
  public int getSlot();
  public int getGunnerOffset();
  public void setGunnerOffset(int);
  public abstract void tick();                       // called every tick on BOTH client and server
  public abstract void fire(org.joml.Vector3f direction);   // SERVER: actually shoot (called from FireMessage)
  public abstract void clientFire(int index);        // CLIENT: called every tick while the fire key is held; decide whether to send FireMessage
  public <T extends immersive_aircraft.entity.VehicleEntity> void setAnimationVariables(T entity, float time); // CLIENT render: default no-op
}
```

Semantics:

- **No `getAmmo` on `Weapon`.** Ammo lives in `BulletWeapon` (§3). There is no `mount()` method either. Mounting is done by the vehicle (§5).
- `getSlot()` is the vehicle inventory slot index. The Warship's built-in turret uses `-1`; see §5.4.
- `getGunnerOffset()` feeds `VehicleEntity.getGunner(int offset)`: `passengers.get(Math.max(0, passengers.size() - 1 - offset))`.
- `tick()` runs on both logical sides because `InventoryVehicleEntity.tick()` runs on both, so **each side has its own Weapon instance**. Client-side fields (such as cooldown) are never synced to the server.
- `time` in `setAnimationVariables` is `tickDelta`. `RotaryCannon` computes `time % 1.0f`.

## 3. `immersive_aircraft.entity.weapon.BulletWeapon` (projectile and ammo base)

File: `SRC\entity\weapon\BulletWeapon.java`.

```java
public abstract class BulletWeapon extends Weapon {
  private final java.util.Random random;
  private ItemStack ammoStack;
  private int ammo;
  public BulletWeapon(VehicleEntity, ItemStack, WeaponMount, int);
  protected float getBarrelLength();                 // default 1.0f
  protected org.joml.Vector4f getBarrelOffset();     // default (0,0,0,1), in MOUNT space
  protected int getBulletCount();                    // default 1
  public void fire(org.joml.Vector3f direction);     // spawn bullets, FireResponse particles, sound
  protected abstract net.minecraft.world.entity.Entity getBullet(net.minecraft.world.entity.Entity shooter, org.joml.Vector4f position, org.joml.Vector3f direction);
  public net.minecraft.sounds.SoundEvent getSound(); // default SoundEvents.CROSSBOW_SHOOT
  protected boolean spentAmmo(java.util.Map<String,Integer> ammunition, int amount);
  public net.minecraft.world.item.ItemStack getAmmoStack();   // copy of the last item consumed as ammo (may be null)
  public int getAmmo();
}
```

What `fire(Vector3f direction)` does (verbatim logic):

1. `position = getBarrelOffset()`, then `position.mul(getMount().transform())`, then `position.mul(entity.getVehicleTransform())`. The result is a world position.
2. `position += direction * getBarrelLength()`. The direction is assumed to be unit length and in world space.
3. Repeat `getBulletCount()` times: `bullet = getBullet(entity, position, direction)`; `bullet.setDeltaMovement(bullet.getDeltaMovement().add(entity.getSpeedVector()))` (the vehicle velocity is inherited); `entity.level().addFreshEntity(bullet)`.
4. `direction.mul(0.25f).add(speed)`, then `new FireResponse(position, direction)` is sent to **every player in the ServerLevel** (`((ServerLevel) level).players()`, not only tracking players).
5. `getEntity().playSound(getSound(), 1.0f, 0.9..1.1)`.

How ammo works (`spentAmmo(Map<String,Integer> ammunition, int amount)`):

- The map is **item registry id string → ammo points per item**, for example `"minecraft:gunpowder" -> 100`.
- If the internal `ammo < amount` and the vehicle is an `InventoryVehicleEntity`, the method scans **every** slot of `vehicle.getInventory()` (weapon and upgrade slots included) for the first item whose id is in the map. It sets `ammoStack = stack.copy()`. If the pilot is not in creative, it does `ammo += map.get(id)` and `stack.shrink(1)`. It consumes one item per refill.
- Pilot in creative: the method returns `true` and consumes nothing. `ammoStack` is still set when matching ammo exists.
- `ammo <= 0`: the controlling `Player` gets the action-bar message `"immersive_aircraft.out_of_ammo"` and the method returns `false`.
- Otherwise `ammo -= amount` and it returns `true`.
- `ammo` is a plain field of the **server-side** Weapon instance. It is **not saved to NBT** and **not synced to the client**. It is lost when the weapon instance is recreated (§5.3) or the world is reloaded. A client-side ammo HUD needs your own sync packet.
- Shots per item: rotary cannon 100/10 = 10 shots per gunpowder; crossbow 100/50 = 2 shots per arrow; bomb bay 100/20 = 5 bombs per TNT.

## 4. Built-in weapons

| Item id | Item mount type (`Items.java`) | Weapon class (file) | Base | Fire gating (client) | Ammo (Config map, cost per shot) | Projectile |
|---|---|---|---|---|---|---|
| `immersive_aircraft:rotary_cannon` | `ROTATING` | `immersive_aircraft.entity.weapon.RotaryCannon` (`SRC\entity\weapon\RotaryCannon.java`) | BulletWeapon | `rotationalManager.roll += 0.25f`. Sends when `floor(roll)` changes, about every 4 ticks. | `gunpowderAmmunition`, 10 | `BulletEntity` (`Entities.BULLET`), damage `Config.rotaryCannonDamage` (5.0), velocity 4.0, inaccuracy 1.0, owner = **vehicle** |
| `immersive_aircraft:heavy_crossbow` | `FRONT` | `immersive_aircraft.entity.weapon.HeavyCrossbow` (`SRC\entity\weapon\HeavyCrossbow.java`) | BulletWeapon | `cooldown` float, `MAX_COOLDOWN = 1.0f` s, decremented by 1/20 per tick | `arrowAmmunition`, 50 | vanilla `Arrow`, `pickup = DISALLOWED`, `setEffectsFromItem(ammoStack)` (tipped arrows work), owner = **controlling passenger**, velocity `Config.heavyCrossBowVelocity` (3.0), dir.y + 0.1 |
| `immersive_aircraft:bomb_bay` | `DROP` | `immersive_aircraft.entity.weapon.BombBay` (`SRC\entity\weapon\BombBay.java`) | BulletWeapon | same 1 s cooldown | `bombBayAmmunition`, 20 | `EntityType.loadEntityRecursive` of the id in `Config.bombBayEntity.getOrDefault(ammoItemId, "immersive_aircraft:tiny_tnt")` with NBT `Fuse = 80`, velocity 0 |
| `immersive_aircraft:telescope` | `ROTATING` | `immersive_aircraft.entity.weapon.Telescope` (`SRC\entity\weapon\Telescope.java`) | Weapon | `clientFire` sets `lastFireTick = 2`; `fire()` is empty and nothing is sent | none | none. `isScoping()` makes `InventoryVehicleEntity.isScoping()` true, which forces first person and spyglass zoom (via mixins) |

Extra signatures from the jar:

```java
// RotaryCannon
public RotaryCannon(VehicleEntity, ItemStack, WeaponMount, int);
protected Vector4f getBarrelOffset();          // (0, 0.825, -0.375, 1)
public float getVelocity();                    // 4.0f
public float getInaccuracy();                  // 1.0f
public SoundEvent getSound();                  // Sounds.CANNON.get()
// HeavyCrossbow
public HeavyCrossbow(VehicleEntity, ItemStack, WeaponMount, int);                       // uses Config velocity, 0 inaccuracy
public HeavyCrossbow(VehicleEntity, ItemStack, WeaponMount, int, float velocity, float inaccuracy);
protected float getBarrelLength();             // 1.25f
protected Vector4f getBarrelOffset();          // (0, 0.3, 0, 1)
public float getCooldown();                    // 0..1, for animations (Warship "turret_cooldown")
// BombBay: getBarrelLength 0.25f, getBarrelOffset (0,-0.8,0,1), getVelocity 0.0f
// Telescope
public Boolean isScoping();
```

How each weapon aims (the direction it sends in `FireMessage`):

- **FRONT** (HeavyCrossbow, private `getDirection()`): `new Vector3f(0,0,1)`, then `.mul(new Matrix3f(getMount().transform()))`, then `.mul(getEntity().getVehicleNormalTransform())`. This is "mount forward" in world space.
- **DROP** (BombBay): the same with `new Vector3f(0, 1.0f, 0)`.
- **ROTATING** (RotaryCannon, Telescope): `rotationalManager.screenToGlobal(getEntity())`. This is the **gunner's look direction**, so it is mouse-aimed.

### `immersive_aircraft.entity.weapon.RotationalManager` (turret aiming helper, public and reusable)

File: `SRC\entity\weapon\RotationalManager.java`.

```java
public RotationalManager(Weapon weapon);
public float getPitch(float tickDelta);  public float getYaw(float tickDelta);  public float getRoll(float tickDelta);  // radians, interpolated
public void tick();                                              // last* = current
public org.joml.Matrix3f getCamera(VehicleEntity vehicle, Entity pilot);
public void pointTo(VehicleEntity vehicle);                      // sets yaw/pitch so the weapon faces the gunner's look direction (in mount space)
public void pointTo(VehicleEntity vehicle, Vector3f normal);
public Vector3f screenToGlobal(VehicleEntity vehicle);           // gunner look direction, world space; uses vehicle.getGunner(weapon.getGunnerOffset())
public Vector3f screenToGlobal(VehicleEntity vehicle, Vector3f normal);
```

The fields `yaw`, `pitch` and `roll` are **package-private**. `RotaryCannon` writes `roll` directly, but an addon in another package can only read them through the getters. `getCamera` honours `vehicle.adaptPlayerRotation` and `Main.firstPersonGetter`. Use it for "arcade mouse-aim" weapons.

---

## 5. Mounting: from item to vehicle slot to Weapon instances

### 5.1 The item: `immersive_aircraft.item.WeaponItem`

File: `SRC\item\WeaponItem.java`.

```java
public class WeaponItem extends immersive_aircraft.item.DescriptionItem {
  public WeaponItem(net.minecraft.world.item.Item.Properties settings, immersive_aircraft.entity.misc.WeaponMount.Type mountType);
  public void appendHoverText(ItemStack, Level, List<Component>, TooltipFlag);  // adds "item.immersive_aircraft.item.weapon" ("Aircraft Weapon"), then the description
  public immersive_aircraft.entity.misc.WeaponMount.Type getMountType();
}
```

- `DescriptionItem` (`SRC\item\DescriptionItem.java`) adds the lang key `getDescriptionId() + ".description"`, wrapped at 180 px. For an addon item `skyforce:missile_launcher`, provide `item.skyforce.missile_launcher` and `item.skyforce.missile_launcher.description`.
- IA registers its items in `SRC\Items.java`: `register("rotary_cannon", () -> new WeaponItem(baseProps().stacksTo(1), WeaponMount.Type.ROTATING))`. **Use stacksTo(1)**, because the weapon slot has max stack size 1.
- The tag `data/immersive_aircraft/tags/items/weapons.json` lists the four weapons, but **no Java code reads it**. Adding the addon's items to it is optional and has no effect inside IA.

### 5.2 The slot: weapon slots only accept `WeaponItem` subclasses

- `SRC\entity\inventory\VehicleInventoryDescription.java`:
  ```java
  public static final String WEAPON = registerSlotType("weapon",
      (type, index, x, y, json) -> new TypedSlotDescription(type, index, x, y, json, WeaponItem.class, 1),
      (type, buffer) -> new TypedSlotDescription(type, buffer, WeaponItem.class));
  ```
- `SRC\screen\slot\TypedSlot.java`: `mayPlace(stack)` returns `clazz.isAssignableFrom(stack.getItem().getClass())`; `getMaxStackSize()` returns 1. **Any `WeaponItem` subclass fits** and nothing else does.
- There is a public custom slot-type API: `public static String registerSlotType(String name, SlotDescription.SlotDescriptionFactory, SlotDescription.SlotDescriptionDecoder)`. The maps `SLOT_TYPES` and `SLOT_DECODER` are public `ConcurrentHashMap`s. Only slots of type `"weapon"` produce `Weapon` instances, though (§5.3).

### 5.3 The vehicle builds Weapon instances (`InventoryVehicleEntity.tick()`)

File: `SRC\entity\InventoryVehicleEntity.java`. Signatures verified in the jar:

```java
protected final java.util.Map<Integer, java.util.List<Weapon>> weapons;       // key = slot index
public java.util.List<WeaponMount> getWeaponMounts(int slot);
public java.util.Map<Integer, java.util.List<Weapon>> getWeapons();
public void clientFireWeapons(net.minecraft.world.entity.Entity entity);
public void fireWeapon(int slot, int index, org.joml.Vector3f direction);
public boolean isScoping();
public java.util.List<ItemStack> getSlots(String slotType);
public float getTotalUpgrade(VehicleStat stat);
public SparseSimpleInventory getInventory();
```

On every tick, on both sides, for each `SlotDescription` of type `WEAPON`:

- Slot empty and an entry exists: `weapons.remove(slot.index())`.
- Slot non-empty and (no entry, or `weapon.get(0).getStack() != weaponItemStack`, an **identity** compare): `constructor = WeaponRegistry.get(stack)`. If it is non-null, create **one Weapon per `WeaponMount`** in `getWeaponMounts(slot)` and store the list.
  - `getWeaponMounts(slot)` returns `getVehicleData().getWeaponMounts().getOrDefault(slot, EMPTY_WEAPONS_MAP).getOrDefault(weaponItem.getMountType(), EMPTY_WEAPONS)`, where `EMPTY_WEAPONS = List.of(WeaponMount.EMPTY)`.
- Gunner offsets: an `int gunnerOffset` counts across `getWeapons().values()` in map iteration order. Each **slot** gets the next offset (all weapons in one slot share it). Offset 0 maps to the last passenger. With fewer passengers than slots, `Math.max(0, ...)` gives the extra slots to passenger 0, the pilot.
- Then every Weapon gets `w.tick()`.

The client gets the item in non-"inventory" slots through `SparseSimpleInventory.tick` → `InventoryUpdateMessage`. Only an item change (`ItemStack.isSameItem`) triggers a sync. A new `ItemStack` object on either side recreates the Weapon on that side, which resets ammo and cooldown.

### 5.4 Mount positions: `WeaponMount` and the vehicle JSON

File: `SRC\entity\misc\WeaponMount.java`.

```java
public record WeaponMount(org.joml.Matrix4f transform, boolean blocking) {
  public static final WeaponMount EMPTY;           // new Matrix4f() (identity), false
  public void encode(FriendlyByteBuf);  public static WeaponMount decode(FriendlyByteBuf);
  public enum Type { ROTATING, FRONT, DROP }
}
```

- `transform` is vehicle-local (translation plus rotation). The `Matrix4f` is **mutable**: the Warship rewrites `turret.getMount().transform().identity().translate(..).rotate(..)` every tick.
- `blocking = true`: the weapon is **not rendered** in first person for riders of that vehicle (`InventoryVehicleRenderer`).
- `Type` is a closed Java enum. **An addon cannot add mount types** (such as a missile rail) without a mixin or enum hack. Reuse `FRONT`, `ROTATING` or `DROP`.

The vehicle JSON (`RES\data\immersive_aircraft\aircraft\<entity>.json`, loaded by `VehicleDataLoader("aircraft")` and keyed by the entity id), parsed in `SRC\entity\misc\VehicleData.java`:

```json
"inventorySlots": [ { "type": "weapon", "x": 50, "y": 24 } ],
"weaponMounts": [
  { "ROTATING": [ { "x": 0, "y": 0.9, "z": -1.1875 } ],
    "FRONT":    [ { "x": -1.0, "y": 0.3375, "z": 1.125 }, { "x": 1.0, "y": 0.3375, "z": 1.125 } ],
    "DROP":     [ { "x": -1.25, "y": 0.3, "z": 1.125 }, { "x": 1.25, "y": 0.3, "z": 1.125 } ] }
]
```

That is `biplane.json`: one weapon slot; two FRONT mounts, so a heavy crossbow in that slot becomes two crossbows.

- The *n*th object in `weaponMounts` belongs to the *n*th `"weapon"` slot (`weaponSlots.remove(0)`).
- Each mount uses the `PositionDescriptor` keys `x, y, z, yaw, pitch, roll` (degrees in JSON, converted to radians) plus optional `"blocking": true`.
- The matrix is `translate(x,y,z).rotate(Utils.fromXYZ(pitch, yaw, roll))`.
- `warship.json` has two weapon slots, with four mounts per type on slot 1 and two on slot 2.

### 5.5 A weapon with no inventory slot (the Warship turret pattern, useful for tanks and AA)

File: `SRC\entity\WarshipEntity.java`. The vehicle owns a weapon directly:

```java
turret = new HeavyCrossbow(this, new ItemStack(Items.HEAVY_CROSSBOW.get()), new WeaponMount(new Matrix4f(), false), -1, 5.0f, 0.0f);
// tick():            turret.tick(); ... turret.getMount().transform().identity().translate(gunnerPosition).rotate(turretRot);
// clientFireWeapons: if (isTurretGunner(entity)) turret.clientFire(-1); else super.clientFireWeapons(entity);
// fireWeapon:        if (slot == -1) turret.fire(direction); else super.fireWeapon(slot, index, direction);
```

`HeavyCrossbow.clientFire` sends `new FireMessage(getSlot() /* -1 */, index, dir)`, so the slot `-1` travels to the server and the override catches it. A built-in weapon is **not** rendered by `WeaponRendererRegistry` because it is not in `getWeapons()`. The Warship's bbmodel animates the turret itself through `turret_yaw` and `turret_pitch`.

---

## 6. Weapon registry: `immersive_aircraft.WeaponRegistry`

File: `SRC\WeaponRegistry.java`.

```java
public class immersive_aircraft.WeaponRegistry {
  public static final java.util.Map<net.minecraft.resources.ResourceLocation, WeaponRegistry.WeaponConstructor> REGISTRY;   // plain HashMap
  public static void register(net.minecraft.resources.ResourceLocation id, WeaponRegistry.WeaponConstructor constructor);
  public static void bootstrap();                                      // nop, forces class init
  public static WeaponRegistry.WeaponConstructor get(net.minecraft.world.item.ItemStack weapon);   // REGISTRY.get(BuiltInRegistries.ITEM.getKey(weapon.getItem()))
  public interface WeaponConstructor {
    Weapon create(immersive_aircraft.entity.VehicleEntity entity, net.minecraft.world.item.ItemStack itemStack, immersive_aircraft.entity.misc.WeaponMount mount, int slot);
  }
}
// static { register(Main.locate("rotary_cannon"), RotaryCannon::new); ... "heavy_crossbow", "telescope", "bomb_bay" }
```

- **The key is the ITEM's registry id**, not a weapon id. `WeaponRegistry.register(new ResourceLocation("skyforce","missile_launcher"), MissileLauncher::new)` works only if an item `skyforce:missile_launcher` exists and is a `WeaponItem`.
- IA calls `WeaponRegistry.bootstrap()` in the `CommonForge` constructor (`FORGE\CommonForge.java`).
- Register on **both** sides, because Weapons are built client-side too.

## 7. Weapon rendering: `immersive_aircraft.WeaponRendererRegistry`

File: `SRC\WeaponRendererRegistry.java`. Client-only in practice, because it references renderer classes.

```java
public class immersive_aircraft.WeaponRendererRegistry {
  public static final java.util.Map<ResourceLocation, WeaponRenderer<? extends Weapon>> REGISTRY;   // plain HashMap
  public static void register(ResourceLocation id, WeaponRenderer<? extends Weapon> renderer);
  public static void bootstrap();
  public static <W extends Weapon> WeaponRenderer<W> get(W weapon);   // REGISTRY.get(ITEM id of weapon.getStack())
}
// static { register(Main.locate("rotary_cannon"), new SimpleWeaponRenderer("rotary_cannon")); ... }
```

IA calls `WeaponRendererRegistry.bootstrap()` in `ClientForge.setup(FMLClientSetupEvent)` (`FORGE\ClientForge.java`).

### Renderer classes

- `SRC\client\render\entity\weaponRenderer\WeaponRenderer.java`:
  ```java
  public abstract class WeaponRenderer<W extends Weapon> {
    public <T extends VehicleEntity> void render(T entity, W weapon, PoseStack matrixStack, MultiBufferSource vertexConsumerProvider, int light, float time);
    protected abstract ResourceLocation getModelId();
  }
  ```
  `render` does: `pushPose()`, `mulPoseMatrix(weapon.getMount().transform())`, `BBModel model = BBModelLoader.MODELS.get(getModelId())`, `weapon.setAnimationVariables(entity, time)`, `BBModelRenderer.renderModel(model, matrixStack, vertexConsumerProvider, light, time, entity, null, 1,1,1,1)`, `popPose()`. Override `render` for a custom look, such as beams or remaining-missile count.
- `SRC\client\render\entity\weaponRenderer\SimpleWeaponRenderer.java`:
  ```java
  public class SimpleWeaponRenderer extends WeaponRenderer<Weapon> {
    public SimpleWeaponRenderer(String id);                 // Main.locate(id) -> immersive_aircraft namespace!
    public SimpleWeaponRenderer(ResourceLocation id);       // use this one for addon models
    protected ResourceLocation getModelId();
  }
  ```
- Caller: `SRC\client\render\entity\renderer\InventoryVehicleRenderer.java`, inside `renderLocal(T entity, float yaw, float tickDelta, PoseStack, PoseStack.Pose, MultiBufferSource, int light)`. This iterates `entity.getWeapons()` and skips mounts that are `blocking` in first person for riders. **Only vehicles whose renderer extends `InventoryVehicleRenderer` draw slot weapons.** Addon ground vehicles must extend it (or copy that loop).

### Model files

- `SRC\resources\BBModelLoader.java`: `resourceManager.listResources("objects", n -> n.getPath().endsWith(".bbmodel"))`. The id is `<namespace>:<path without "objects/" and ".bbmodel">`.
- So `assets/skyforce/objects/missile_launcher.bbmodel` becomes `new ResourceLocation("skyforce","missile_launcher")`, and it is picked up automatically: IA registers the loader as a client reload listener in `ClientForge.data(FMLConstructModEvent)`.
- IA's weapon models are in `RES\assets\immersive_aircraft\objects\{rotary_cannon,heavy_crossbow,bomb_bay,telescope}.bbmodel`. They are Blockbench models. Each weapon's bbmodel origin is the mount point.

### Animation variables

`SRC\resources\bbmodel\BBAnimationVariables.java`:

```java
public static final Map<String, org.mariuszgromada.math.mxparser.Argument> REGISTRY;
public static void register(String name);
public static void set(String name, float value);     // REGISTRY.get(name).setArgumentValue(value) -> NullPointerException if not registered
```

- Pre-registered names: `time, engine_rotation, pressing_interpolated_x/y/z, yaw, pitch, roll, velocity_x/y/z, turret_yaw, turret_pitch, turret_cooldown, balloon_pitch, balloon_roll, chest`.
- In Blockbench keyframes, write `variable.pitch` and similar. `BBKeyframe` rewrites `variable.` to `variable_` and compiles the expression **at model parse time** with `getArgumentArray()`. A variable registered **after** the models are parsed makes those expressions fail their syntax check, and they evaluate to `NaN`.
- Either reuse the existing names, or `register` yours before the first resource reload (in the mod constructor) and press F3+T to be sure.
- RotaryCannon and Telescope set `pitch`, `yaw` and `roll` in degrees from their `RotationalManager`.

---

## 8. Firing: client input → server → clients

1. **Input**: `SRC\ClientMain.java`, `tick()`, driven by `ForgeBusEvents.onClientStart(TickEvent.ClientTickEvent)` and de-duplicated per game tick:
   ```java
   if (client.player.getVehicle() instanceof InventoryVehicleEntity vehicle) {
       activeTicks++;
       if (activeTicks > 20 && KeyBindings.use.isDown() && client.player.getItemInHand(InteractionHand.MAIN_HAND).isEmpty())
           vehicle.clientFireWeapons(client.player);
   } else activeTicks = 0;
   ```
   `SRC\client\KeyBindings.java`: on Forge, `use = newFallbackKey("fallback_use", () -> client.options.keyUse)`, which is the vanilla "Use Item" key (right mouse by default). There is **one fire key for all weapons**.
2. `InventoryVehicleEntity.clientFireWeapons(Entity entity)`: for each slot, `index = 0`; for each weapon whose `getGunner(weapon.getGunnerOffset()) == entity`, call `weapon.clientFire(index++)`. All weapons in one slot share a gunner, so `index` equals the list index.
3. `Weapon.clientFire(int index)`: the weapon decides rate and cooldown **on the client only**, then sends `NetworkHandler.sendToServer(new FireMessage(getSlot(), index, direction))`.
4. **C2S** `immersive_aircraft.network.c2s.FireMessage` (`SRC\network\c2s\FireMessage.java`):
   ```java
   public FireMessage(int slot, int index, org.joml.Vector3f direction);
   public FireMessage(FriendlyByteBuf b);          // readInt slot, readInt index, 3x readFloat
   public int getSlot();  public int getIndex();  public final Vector3f direction;
   public void encode(FriendlyByteBuf b);
   public void receive(Player e) { if (e.getVehicle() instanceof InventoryVehicleEntity vehicle) vehicle.fireWeapon(slot, index, direction); }
   ```
5. **Server**: `InventoryVehicleEntity.fireWeapon(int slot, int index, Vector3f direction)` → `getWeapons().get(slot).get(index).fire(direction)`. There is **no** bounds or null check, **no** check that the sender is that weapon's gunner, **no** server-side cooldown and **no** direction normalisation. The server trusts the client's fire rate and direction.
6. **S2C** `immersive_aircraft.network.s2c.FireResponse` (`SRC\network\s2c\FireResponse.java`):
   ```java
   public FireResponse(org.joml.Vector4f position, org.joml.Vector3f direction);
   public FireResponse(FriendlyByteBuf b);
   public final double x, y, z, vx, vy, vz;
   public void receive(Player e) { Main.networkManager.handleFire(this); }
   ```
   `SRC\network\ClientNetworkManager.java` `handleFire(FireResponse)` spawns 5 `SMALL_FLAME` and 5 `SMOKE` particles. It is the muzzle flash.
7. Other c2s keys (`CommandMessage.Key`: `DISMOUNT, INVENTORY, BOOST, DAMAGE`) are unrelated to weapons.

## 9. Networking API an addon can reuse

- `SRC\cobalt\network\Message.java`:
  ```java
  public abstract class Message { protected Message(); public abstract void encode(FriendlyByteBuf b); public abstract void receive(Player e); }
  ```
- `SRC\cobalt\network\NetworkHandler.java` (jar-verified):
  ```java
  public static <T extends Message> void registerMessage(Class<T> msg, Function<FriendlyByteBuf, T> constructor);                   // IA namespace: do NOT use
  public static <T extends Message> void registerMessage(String namespace, Class<T> msg, Function<FriendlyByteBuf, T> constructor);
  public static void sendToServer(Message m);
  public static void sendToPlayer(Message m, ServerPlayer e);
  public static void sendToTrackingPlayers(Message m, Entity origin);
  ```
- The Forge implementation is `FORGE\cobalt\network\NetworkHandlerImpl.java`. It creates one `SimpleChannel` per namespace with name `new ResourceLocation(namespace, "main")` and `PROTOCOL_VERSION = "1"` (exact match required on both ends). Message ids are assigned in registration order, so **register in the same order on both sides**.
  - The handler runs `ctx.get().enqueueWork(() -> m.receive(ctx.get().getSender()))`. **On the client, `getSender()` is null**, so an S2C `receive(Player e)` gets `null`. Do client work through a client-only class (IA uses `Main.networkManager`).
- `NetworkHandler`'s static `INSTANCE` is set by `new NetworkHandlerImpl()` in `CommonForge`'s static initialiser. Mod constructors may run in parallel, so call `NetworkHandler.registerMessage("skyforce", ...)` in `FMLCommonSetupEvent` (`enqueueWork`), not in the addon constructor. Alternatively, use your own Forge `SimpleChannel`.

---

## 10. Projectiles

### `immersive_aircraft.entity.bullet.BulletEntity`

File: `SRC\entity\bullet\BulletEntity.java`.

```java
public class BulletEntity extends net.minecraft.world.entity.projectile.AbstractHurtingProjectile {
  private float damage = 1.0f;
  public BulletEntity(EntityType<? extends BulletEntity> entityType, Level level);
  public float getScale();                 // 0.25f (render scale and render distance)
  public float getDamage();  public void setDamage(float);
  protected void onHitEntity(EntityHitResult r);   // if canHitEntity: r.getEntity().hurt(level().damageSources().thrown(this, getOwner()), damage)
  protected void onHit(HitResult r);               // super.onHit; server: discard()
  public boolean isPickable();             // false
  public boolean hurt(DamageSource, float);        // false (cannot be shot down)
  public boolean shouldRenderAtSqrDistance(double);
  protected boolean canHitEntity(Entity t);        // not spectator, alive, pickable, and the owner is NOT isPassengerOfSameVehicle(t)
  public void tick();                      // super.tick(); if (getDeltaMovement().lengthSqr() < 0.1) discard();
}
```

- It is not subclass-hostile, so **extending it is the cheapest way to make a missile**. It inherits damage, the friendly-fire guard and discard-on-hit, and IA's `BulletEntityRenderer` works for any subclass.
- The vanilla parent `AbstractHurtingProjectile` (1.20.1, verified on the mapped Forge jar) has `public double xPower, yPower, zPower` and `protected float getInertia()` (default 0.95: the bullet slows down each tick). It also has `protected boolean shouldBurn()`, `protected ParticleOptions getTrailParticle()` and `protected boolean canHitEntity(Entity)`.
- Because of the `< 0.1` lengthSqr discard, **anything slower than about 0.32 blocks per tick disappears**. Do not base slow flares on it.
- **Owner semantics.** `RotaryCannon` sets `bullet.setOwner(shooter)` where shooter is the **vehicle**. That protects the vehicle and its passengers from friendly fire, but kill credit and `DamageSource.getEntity()` are the vehicle, not the player.
- **Creative owner.** `HeavyCrossbow` arrows are owned by the controlling passenger. `VehicleEntity.hurt` discards the target vehicle instantly (`dropInventory(); discard();`) when `source.getEntity() instanceof Player player && player.getAbilities().instabuild`. **A missile owned by a creative player one-shots any IA vehicle.**

### `immersive_aircraft.entity.bullet.TinyTNT`

File: `SRC\entity\bullet\TinyTNT.java`.

```java
public class TinyTNT extends net.minecraft.world.entity.item.PrimedTnt {
  public TinyTNT(EntityType<? extends PrimedTnt> entityType, Level level);
  public void tick();       // gravity -0.04, drag 0.98, bounce, fuse -1 per tick (-5 on ground), smoke particles
  private void boom();      // level().explode(this, x, y(0.0625), z, 4.0f, Config.weaponsAreDestructive ? ExplosionInteraction.TNT : ExplosionInteraction.NONE)
}
```

### Entity registration and renderers

- `SRC\Entities.java`. Signatures from the jar:
  ```java
  Supplier<EntityType<BulletEntity>> BULLET   // "bullet", sized 0.25x0.25, clientTrackingRange(10), updateInterval(10), fireImmune
  Supplier<EntityType<TinyTNT>> TINY_TNT      // "tiny_tnt", sized 0.375, clientTrackingRange(10), updateInterval(10), fireImmune
  static <T extends Entity> Supplier<EntityType<T>> register(String name, EntityType.Builder<T> builder);   // always the IA namespace, do NOT use
  ```
  `updateInterval(10)` is fine for straight bullets. **A steered missile needs `updateInterval(1)` or `(2)`**, or clients see it jump.
- `SRC\Renderer.java` (client): `Registration.register(Entities.BULLET.get(), BulletEntityRenderer::new)` and `Registration.register(Entities.TINY_TNT.get(), TinyTNTRenderer::new)`. On Forge these go to `EntityRenderers.register`.
- `SRC\client\render\entity\renderer\bullet\BulletEntityRenderer.java`:
  ```java
  public class BulletEntityRenderer<T extends BulletEntity> extends EntityRenderer<T> {
    public BulletEntityRenderer(EntityRendererProvider.Context context);
    public void render(T entity, float entityYaw, float partialTicks, PoseStack, MultiBufferSource, int packedLight);  // camera-facing quad, scale = entity.getScale()
    public ResourceLocation getTextureLocation(T entity);   // fixed: immersive_aircraft:textures/entity/bullet.png
  }
  ```
- `SRC\client\render\entity\renderer\bullet\TinyTNTRenderer.java`: `TinyTNTRenderer(EntityRendererProvider.Context)` draws a TNT block at 0.375 scale with fuse flashing.

### Damage, destruction and config (`SRC\config\Config.java`, jar-verified fields)

```java
public boolean weaponsAreDestructive;                 // false: explosions use ExplosionInteraction.NONE
public java.util.Map<String,String>  bombBayEntity;   // {"minecraft:egg" -> "minecraft:chicken"} (ammo item -> entity id)
public float rotaryCannonDamage;                      // 5.0
public float heavyCrossBowVelocity;                   // 3.0
public java.util.Map<String,Integer> gunpowderAmmunition;  // {"minecraft:gunpowder":100}
public java.util.Map<String,Integer> arrowAmmunition;      // {arrow, tipped_arrow, spectral_arrow : 100}
public java.util.Map<String,Integer> bombBayAmmunition;    // {"minecraft:tnt":100}
```

Use `Config.getInstance()`. Vehicle damage goes through `VehicleEntity.hurt`, which applies `amount / getDurability() / Config.getInstance().damagePerHealthPoint` and fire resistance for `IS_FIRE` sources.

---

## 11. Upgrades (`item/upgrade/**`, `data/*/aircraft_upgrades`)

These are not weapons, but they share the slot system.

- `SRC\item\upgrade\VehicleStat.java`: `public record VehicleStat(String name, boolean positive, float defaultValue)`, with `public static final Map<String, VehicleStat> STATS`, `public static VehicleStat register(String name, boolean positive)` and `register(String, boolean, float)`. Built-in stat names: `engineSpeed, verticalSpeed, yawSpeed, pitchSpeed, pushSpeed, brakeFactor, acceleration, durability, fireResistance, fuel, friction, glideFactor, lift, rollFactor, groundPitch, stabilizer, wind, mass, hud, dials, groundFriction, waterFriction, lavaFriction, rotationDecay, horizontalDecay, verticalDecay`. An addon can register its own stats (for example a missile reload stat) **before the data reload**. Unknown JSON keys are silently ignored.
- `SRC\item\upgrade\VehicleUpgrade.java`: `set(VehicleStat, float)`, `get(VehicleStat)` (default 0), `getAll()`.
- `SRC\item\upgrade\VehicleUpgradeRegistry.java`: `public static final VehicleUpgradeRegistry INSTANCE`; `getUpgrade(Item)`, `setUpgrade(Item, VehicleUpgrade)`, `replace(Map)`, `reset()`, `getAll()`, `hasUpgrade(Item)`. It is **reset and refilled on every datapack reload** by `SRC\data\UpgradeDataLoader.java`, so code-side `setUpgrade` calls get wiped. Use JSON.
- The data file path is `data/<item namespace>/aircraft_upgrades/<item path>.json`. The file id must be an existing item id, otherwise the log shows "There is no item … to make it an upgrade!". The content is flat `{statName: float}`, for example `eco_engine.json` = `{"engineSpeed":-0.2,"fuel":-0.75}`. It syncs to clients via `VehicleUpgradesMessage` on `OnDatapackSyncEvent` (`FORGE\ForgeBusEvents.java`).
- Effect: `InventoryVehicleEntity.getTotalUpgrade(VehicleStat)` returns 1.0, multiplied by `(u+1)` for negative values, then increased by positive `u`, clamped to at least 0. `UpgradeSlot.mayPlace` requires `hasUpgrade(item)` and no duplicate of the same item.
- The tag `data/immersive_aircraft/tags/items/upgrades.json` is, like `weapons.json`, not read by Java.

## 12. Other slot classes (`entity/inventory/slots/**`) and `combat/**`

- `SlotDescription(String type, int index, int x, int y, JsonObject json)` / `(String type, FriendlyByteBuf)`. Methods: `getSlot(InventoryVehicleEntity, Container)`, `encode`, `getToolTip()`, `type()`, `index()`, `x()`, `y()`. Inner interfaces: `SlotDescriptionFactory.construct(String,int,int,int,JsonObject)` and `SlotDescriptionDecoder.decode(String, FriendlyByteBuf)`.
- `TooltippedSlotDescription` adds the tooltip `immersive_aircraft.slot.<type>`. `TypedSlotDescription(type, index, x, y, json, Class<? extends Item> clazz, int maxStackSize)` gives a `TypedSlot`. `UpgradeSlotDescription` gives an `UpgradeSlot(vehicle, 1, ...)`. `FuelSlotDescription` is for `"boiler"`. `IngredientSlotDescription` is for `"ingredient"`.
- `SRC\combat\CombatUtils.java` has `public static Stream<Rect2i> getAreas(VehicleScreen)` (inventory rectangles). `JEICCombat` (`@JeiPlugin`) and `REICombat` / `FORGE\compat\REICombatForge.java` (`@REIPluginClient`) use it to keep JEI and REI overlays off the vehicle GUI. **There is no damage or combat logic here.**

---

## 13. Gotchas found by reading the code (not run)

1. **Vehicle JSON must define all three mount types for every weapon slot.** `VehicleData.populateWeaponMounts()` pre-fills every weapon slot with **empty** lists for FRONT, ROTATING and DROP, so `getWeaponMounts` returns an empty list (never the `EMPTY_WEAPONS` fallback) for a missing type. `InventoryVehicleEntity.tick()` then stores an empty `ArrayList`. On the next tick, `weapon.get(0)` throws `IndexOutOfBoundsException` inside the entity tick. If an addon vehicle omits `"DROP"`, inserting a bomb bay crashes the tick. Always give every weapon slot at least one mount of each type.
2. `"weaponMounts"` is required in vehicle JSON (`json.getAsJsonArray("weaponMounts").forEach` throws an NPE if it is absent). More `weaponMounts` entries than weapon slots throws on `weaponSlots.remove(0)`. Neither is caught by the `IllegalArgumentException | JsonParseException` handler in `VehicleDataLoader`.
3. **The server trusts the client.** Fire rate (cooldowns live only in the client-side Weapon), the slot and index (no bounds check) and the direction (not normalised) all come from the client. **Put a server-side cooldown and ammo check in `fire()`** and normalise `direction`.
4. One fire key for everything. Firing works only with an empty main hand and after 20 ticks in the vehicle, and every weapon of that gunner gets `clientFire` every tick. For separate gun, missile and flare triggers, make `clientFire` a no-op (or check your own key), register your own `KeyMapping`s, and send `new FireMessage(weapon.getSlot(), index, dir)` yourself from a client tick handler.
5. Weapon state is per side, not persisted, and recreated whenever the slot's `ItemStack` instance changes. Keep ammo you need to survive in the vehicle's NBT or the item's NBT.
6. `FireResponse` goes to **all players in the level**, not just nearby ones. That is cheap enough for IA's rates, but avoid calling `BulletWeapon.fire` very rapidly.
7. The registries are plain `HashMap`s. Register in `enqueueWork` of the setup events, not concurrently in constructors.
8. `BBAnimationVariables.set` throws an NPE on unregistered names, and keyframe expressions are compiled at model load time (§7).
9. A `SimpleWeaponRenderer(String)` id resolves to `immersive_aircraft:`. Always pass a `ResourceLocation` for addon models.
10. Weapons in slots render only on `InventoryVehicleRenderer` subclasses.

---

## 14. Step by step: adding a new weapon from the addon

The pattern is the same for every weapon. Steps 1 to 4 are mandatory; 5 to 7 depend on the weapon.

1. **Item.** Register a `WeaponItem` (or subclass) under `skyforce` with your own `DeferredRegister<Item>`, using `stacksTo(1)` and a mount type. Add `assets/skyforce/models/item/<id>.json` (IA uses `"parent": "item/generated"`), a texture, lang `item.skyforce.<id>` and `item.skyforce.<id>.description`, and a recipe.
2. **Weapon class.** Extend `BulletWeapon` if the weapon spawns entities or needs `spentAmmo`. Extend `Weapon` for anything else, such as the orbital laser. Implement `tick`, `clientFire` (client gating, then send `FireMessage`) and `fire` (server: **re-check the cooldown**, then ammo, then spawn).
3. **Logic registry.** Call `WeaponRegistry.register(new ResourceLocation("skyforce", "<item id>"), YourWeapon::new)` in `FMLCommonSetupEvent` → `enqueueWork`. The id must equal the item id.
4. **Renderer.** Call `WeaponRendererRegistry.register(new ResourceLocation("skyforce", "<item id>"), new SimpleWeaponRenderer(new ResourceLocation("skyforce", "<model>")))` in `FMLClientSetupEvent` → `enqueueWork`, and ship `assets/skyforce/objects/<model>.bbmodel`. Its origin is the mount point; IA's weapons point along +Z (FRONT forward = `(0,0,1)`).
5. **Projectile.** Register your own `EntityType` (for example a subclass of `BulletEntity`) with `updateInterval(1)` for guided projectiles. Register a renderer in `EntityRenderersEvent.RegisterRenderers`; `BulletEntityRenderer::new` works for any `BulletEntity` subclass.
6. **Ammo.** Pass your own `Map<String,Integer>` (from your config) to `spentAmmo`. Ammo items must be somewhere in the vehicle inventory.
7. **Network.** Normal firing needs **nothing new**: reuse `immersive_aircraft.network.c2s.FireMessage`. You only need a custom `Message` for extra data, such as a client-chosen lock target, a weapon-select key, or a beam visual. Register it with `NetworkHandler.registerMessage("skyforce", ...)` in common setup, in the same order on both sides.
8. **Vehicles.** Existing IA aircraft accept the weapon automatically through its mount type. Addon vehicles: add `"weapon"` slots plus a `weaponMounts` entry with all three types (§13.1).

### 14.1 Registration skeleton (Forge 1.20.1)

```java
package com.craftostudio.skyforce;

@Mod(Skyforce.MODID)
public final class Skyforce {
    public static final String MODID = "skyforce";
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, MODID);
    public static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, MODID);

    public static final RegistryObject<Item> MISSILE_LAUNCHER = ITEMS.register("missile_launcher",
            () -> new WeaponItem(new Item.Properties().stacksTo(1), WeaponMount.Type.FRONT));
    public static final RegistryObject<Item> FLARE_LAUNCHER = ITEMS.register("flare_launcher",
            () -> new WeaponItem(new Item.Properties().stacksTo(1), WeaponMount.Type.DROP));
    public static final RegistryObject<Item> ORBITAL_LASER = ITEMS.register("orbital_laser",
            () -> new WeaponItem(new Item.Properties().stacksTo(1), WeaponMount.Type.ROTATING));

    public static final RegistryObject<EntityType<MissileEntity>> MISSILE = ENTITIES.register("missile",
            () -> EntityType.Builder.<MissileEntity>of(MissileEntity::new, MobCategory.MISC)
                    .sized(0.4f, 0.4f).clientTrackingRange(10).updateInterval(1).fireImmune()
                    .build(MODID + ":missile"));

    public Skyforce() {
        IEventBus bus = FMLJavaModLoadingContext.get().getModEventBus();
        ITEMS.register(bus);
        ENTITIES.register(bus);
        bus.addListener(this::commonSetup);
    }

    private void commonSetup(FMLCommonSetupEvent e) {
        e.enqueueWork(() -> {
            WeaponRegistry.register(new ResourceLocation(MODID, "missile_launcher"), MissileLauncher::new);
            WeaponRegistry.register(new ResourceLocation(MODID, "flare_launcher"), FlareLauncher::new);
            WeaponRegistry.register(new ResourceLocation(MODID, "orbital_laser"), OrbitalLaser::new);
            // only if you need extra data: NetworkHandler.registerMessage(MODID, LockTargetMessage.class, LockTargetMessage::new);
        });
    }
}

@Mod.EventBusSubscriber(modid = Skyforce.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
final class SkyforceClient {
    @SubscribeEvent
    static void clientSetup(FMLClientSetupEvent e) {
        e.enqueueWork(() -> {
            WeaponRendererRegistry.register(new ResourceLocation(Skyforce.MODID, "missile_launcher"),
                    new SimpleWeaponRenderer(new ResourceLocation(Skyforce.MODID, "missile_launcher")));   // assets/skyforce/objects/missile_launcher.bbmodel
            // same for flare_launcher, orbital_laser
        });
    }

    @SubscribeEvent
    static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        e.registerEntityRenderer(Skyforce.MISSILE.get(), BulletEntityRenderer::new);   // MissileEntity extends BulletEntity
    }
}
```

`mods.toml`: add a mandatory dependency on `immersive_aircraft`, `versionRange = "[1.5.0,)"`, `ordering = "AFTER"`, `side = "BOTH"`.

### 14.2 Guided missile (lock on the server, no custom packet)

```java
public class MissileLauncher extends BulletWeapon {
    private static final Map<String, Integer> AMMO = Map.of("skyforce:missile", 100);   // 1 item = 1 shot (cost 100); move to your config
    private static final int COOLDOWN = 40;
    private int clientCooldown;
    private long lastServerFire = Long.MIN_VALUE;

    public MissileLauncher(VehicleEntity entity, ItemStack stack, WeaponMount mount, int slot) { super(entity, stack, mount, slot); }

    @Override public void tick() { clientCooldown--; }

    @Override public void clientFire(int index) {
        if (clientCooldown <= 0) {
            clientCooldown = COOLDOWN;
            NetworkHandler.sendToServer(new FireMessage(getSlot(), index, forward()));
        }
    }

    @Override public void fire(Vector3f direction) {                       // SERVER
        long now = getEntity().level().getGameTime();
        if (now - lastServerFire < COOLDOWN) return;                       // never trust the client rate (§13.3)
        direction.normalize();
        if (spentAmmo(AMMO, 100)) { lastServerFire = now; super.fire(direction); }
    }

    @Override protected Entity getBullet(Entity shooter, Vector4f position, Vector3f direction) {
        MissileEntity m = Skyforce.MISSILE.get().create(shooter.level());
        m.setPos(position.x(), position.y(), position.z());
        m.setOwner(shooter);                                               // vehicle owner = no self-hit, and no creative one-shot (§10)
        m.setDamage(12.0f);
        m.shoot(direction.x(), direction.y(), direction.z(), 2.0f, 0.0f);
        m.setTargetId(pickTargetInCone(shooter, direction));               // your code: nearest VehicleEntity/LivingEntity within ~15 deg, range R
        return m;
    }

    private Vector3f forward() {                                           // same math as HeavyCrossbow.getDirection()
        Vector3f d = new Vector3f(0, 0, 1.0f);
        d.mul(new Matrix3f(getMount().transform()));
        d.mul(getEntity().getVehicleNormalTransform());
        return d;
    }
}
```

`MissileEntity extends BulletEntity`:

- Sync the target with `SynchedEntityData` (an int entity id; define it in `defineSynchedData()` after calling `super.defineSynchedData()`).
- On the server, before `super.tick()`, blend `getDeltaMovement()` toward `(target.center - position).normalize() * speed`.
- Override `getInertia()` to return `1.0f` so the missile does not slow down, and keep its speed above 0.32 blocks per tick (§10).
- In `onHit`, call `level().explode(this, x, y, z, power, Config.getInstance().weaponsAreDestructive ? Level.ExplosionInteraction.TNT : Level.ExplosionInteraction.NONE)` on the server, then `super.onHit(r)`.
- Flares: each steering tick, look for `FlareEntity` within N blocks and retarget with some probability.
- For a client-side lock HUD, run the same cone search on the client every tick. Only add a `LockTargetMessage` if the player should choose between several targets.

### 14.3 Flare launcher

- Extend `BulletWeapon`, with mount `DROP` or `FRONT` (a mount rotated to point backwards in the vehicle JSON).
- `getBulletCount()` returns 2 or 4. `getBarrelLength()` returns a small value.
- `getBullet` returns a `FlareEntity`. Do **not** extend `BulletEntity` for it, because it discards itself when slow; extend vanilla `Projectile` or `ThrowableProjectile`, add gravity, and give it a ~5 s life and light or particles.
- Ammo map, for example `{"minecraft:firework_star": 100}` with cost 25.
- To keep flares off the normal fire key (§13.4), give `clientFire` a no-op and send `FireMessage` from your own "countermeasure" key handler, iterating `vehicle.getWeapons()` to find slots with `weapon instanceof FlareLauncher`.

### 14.4 Orbital laser (no projectile; extends `Weapon`)

```java
public class OrbitalLaser extends Weapon {
    private static final int COOLDOWN = 200;
    private final RotationalManager aim = new RotationalManager(this);   // mouse-aimed like RotaryCannon (mount type ROTATING)
    private int clientCooldown;
    private long lastServerFire = Long.MIN_VALUE;

    public OrbitalLaser(VehicleEntity entity, ItemStack stack, WeaponMount mount, int slot) { super(entity, stack, mount, slot); }

    @Override public void tick() { aim.tick(); aim.pointTo(getEntity()); clientCooldown--; }

    @Override public void clientFire(int index) {
        if (clientCooldown <= 0) {
            clientCooldown = COOLDOWN;
            NetworkHandler.sendToServer(new FireMessage(getSlot(), index, aim.screenToGlobal(getEntity())));
        }
    }

    @Override public void fire(Vector3f direction) {                       // SERVER
        VehicleEntity v = getEntity();
        Level level = v.level();
        if (level.getGameTime() - lastServerFire < COOLDOWN) return;
        Vec3 start = v.position();
        Vec3 end = start.add(new Vec3(direction.x(), direction.y(), direction.z()).normalize().scale(256));
        BlockHitResult hit = level.clip(new ClipContext(start, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, v));
        if (hit.getType() == HitResult.Type.MISS) return;
        lastServerFire = level.getGameTime();
        Vec3 p = hit.getLocation();
        level.explode(v, p.x, p.y, p.z, 8.0f,
                Config.getInstance().weaponsAreDestructive ? Level.ExplosionInteraction.TNT : Level.ExplosionInteraction.NONE);
        // beam visual: a custom s2c Message via NetworkHandler.sendToTrackingPlayers(msg, v); its receive(Player) gets null on the client (§9)
    }

    @Override public <T extends VehicleEntity> void setAnimationVariables(T entity, float time) {
        float d = time % 1.0f;
        BBAnimationVariables.set("pitch", (float) (aim.getPitch(d) / Math.PI * 180.0f));
        BBAnimationVariables.set("yaw", (float) (aim.getYaw(d) / Math.PI * 180.0f));
    }
}
```

- Need ammo or charge items for the laser? Extend `BulletWeapon` instead, override `fire()` entirely, call `spentAmmo(map, cost)`, and implement `getBullet` as an unused `return null;`.
- The vanilla APIs used above were checked with javap on `forge-1.20.1-47.3.0_mapped_official_1.20.1.jar`: `Level.explode(Entity, double, double, double, float, Level.ExplosionInteraction)` and `ClipContext(Vec3, Vec3, ClipContext.Block, ClipContext.Fluid, Entity)`.

### 14.5 Built-in vehicle weapons (tank cannon, AA gun, car MG)

Follow §5.5. In your vehicle class (extends `InventoryVehicleEntity` or a subclass):

- Hold a `Weapon` field constructed with `slot = -1` (or other negative ids, one per built-in gun).
- Call its `tick()` from the vehicle's `tick()`, and update `getMount().transform()` in place for turret rotation.
- Override `clientFireWeapons(Entity)` and `fireWeapon(int slot, int index, Vector3f direction)` to route the negative slots.
- Render the gun from the vehicle's own bbmodel through animation variables, because it is not drawn by `WeaponRendererRegistry`.

---

## 15. File index (all under `...\scratchpad\ref\ia-src\`)

| Topic | File |
|---|---|
| Weapon base | `common\src\main\java\immersive_aircraft\entity\weapon\Weapon.java` |
| Projectile and ammo base | `...\entity\weapon\BulletWeapon.java` |
| Built-in weapons | `...\entity\weapon\RotaryCannon.java`, `HeavyCrossbow.java`, `BombBay.java`, `Telescope.java` |
| Turret aim helper | `...\entity\weapon\RotationalManager.java` |
| Logic registry | `...\WeaponRegistry.java` |
| Render registry | `...\WeaponRendererRegistry.java` |
| Weapon renderers | `...\client\render\entity\weaponRenderer\WeaponRenderer.java`, `SimpleWeaponRenderer.java` |
| Where weapons render | `...\client\render\entity\renderer\InventoryVehicleRenderer.java` |
| Mount record and type enum | `...\entity\misc\WeaponMount.java` |
| JSON mount parsing | `...\entity\misc\VehicleData.java`, `...\entity\misc\PositionDescriptor.java` |
| Slot creation, firing, gunner assignment | `...\entity\InventoryVehicleEntity.java` (`tick`, `getWeaponMounts`, `clientFireWeapons`, `fireWeapon`) |
| `getGunner`, transforms | `...\entity\VehicleEntity.java` (`getGunner`, `getVehicleTransform`, `getVehicleNormalTransform`, `getSpeedVector`, `isPilotCreative`, `hurt`) |
| Built-in turret example | `...\entity\WarshipEntity.java` |
| Item | `...\item\WeaponItem.java`, `...\item\DescriptionItem.java`, `...\Items.java` |
| Slot types | `...\entity\inventory\VehicleInventoryDescription.java`, `...\entity\inventory\slots\*.java`, `...\screen\slot\TypedSlot.java`, `UpgradeSlot.java` |
| Inventory sync | `...\entity\inventory\SparseSimpleInventory.java` |
| Bullets | `...\entity\bullet\BulletEntity.java`, `TinyTNT.java`; `...\Entities.java`; `...\Renderer.java` |
| Bullet renderers | `...\client\render\entity\renderer\bullet\BulletEntityRenderer.java`, `TinyTNTRenderer.java` |
| Fire input | `...\ClientMain.java`, `...\client\KeyBindings.java` |
| Fire packets | `...\network\c2s\FireMessage.java`, `...\network\s2c\FireResponse.java`, `...\network\ClientNetworkManager.java`, `...\Messages.java` |
| Network framework | `...\cobalt\network\NetworkHandler.java`, `Message.java`; `forge\src\main\java\immersive_aircraft\forge\cobalt\network\NetworkHandlerImpl.java` |
| bbmodel loading and animation | `...\resources\BBModelLoader.java`, `...\resources\bbmodel\BBAnimationVariables.java`, `BBKeyframe.java` |
| Config | `...\config\Config.java` |
| Upgrades | `...\item\upgrade\VehicleStat.java`, `VehicleUpgrade.java`, `VehicleUpgradeRegistry.java`; `...\data\UpgradeDataLoader.java`, `DataLoader.java`; `common\src\main\resources\data\immersive_aircraft\aircraft_upgrades\*.json` |
| JEI/REI compat ("combat") | `...\combat\CombatUtils.java`, `JEICCombat.java`, `REICombat.java`; `forge\...\compat\REICombatForge.java` |
| Forge bootstrap | `forge\src\main\java\immersive_aircraft\forge\CommonForge.java`, `ClientForge.java`, `ForgeBusEvents.java` |
| Assets | `common\src\main\resources\assets\immersive_aircraft\objects\*.bbmodel`, `...\models\item\*.json`, `...\textures\entity\bullet.png`, `...\lang\en_us.json` |
