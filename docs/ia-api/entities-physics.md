# Immersive Aircraft 1.5.0 (Forge 1.20.1): entities, physics and pilot input

Scope: the entity class tree, the per-tick physics pipeline, the hooks a subclass overrides, how vehicle stats load from JSON, inventory layout, how pilot input reaches the entity, engine and fuel, seats and dismount, collision and crash damage, and how to build a ground vehicle (tank) that never flies.

Sources:
- IA source, branch 1.20.1 (HEAD `df3d78a7`): `scratchpad/ref/ia-src/common/src/main/java/immersive_aircraft/...`. All paths below are relative to `common/src/main/java/` unless noted.
- IA jar `scratchpad/ref/ia.jar` (`META-INF/mods.toml`: `version = "1.5.0+1.20.1"`).
- Immersive Machinery (official IA add-on by the same author, branch 1.20.1), used as the precedent for ground vehicles: `scratchpad/ref/addons/immersive-machinery`.
- Vanilla behaviour was checked against `forge-1.20.1-47.3.0_mapped_official_1.20.1.jar` from the Gradle cache.

## 0. Does the source match the 1.5.0 jar?

Yes, for everything in this report.
- I ran `javap -p` on every class under `entity/**`, `data/**`, `network/**`, `item/upgrade/**`, `client/KeyBindings`, `Entities`, `config/Config` and `util/InterpolatedFloat`, then diffed the member names against the source.
  - Every IA-named method and field in the source exists in the jar.
  - The only names missing from the jar are vanilla overrides. The jar ships them under SRG names, for example `tick` becomes `m_8119_` and `move` becomes `m_6478_`.
  - The jar has no IA member that is missing from the source, apart from the `equals`, `hashCode` and `toString` that Java generates for records.
- I compared the bytecode of `VehicleEntity.tick` and `AirplaneEntity.updateController` with the source. The call order and the constants (0.1f, 2.0d, 5.0f) are identical.
- `VehicleStat` names and default values in the jar (read from the `ldc` constants) match the source exactly.
- `data/immersive_aircraft/aircraft/*.json` in the jar differ from the source copies only in whitespace and line endings (`diff -w` is empty).
- Build note: the jar uses SRG names. The add-on must depend on it through `fg.deobf(...)` (ForgeGradle), or the vanilla overrides (`tick`, `hurt`, `move`, ...) will not line up with official mappings.

---

## 1. Class tree and what each level adds

```
net.minecraft.world.entity.Entity
└─ immersive_aircraft.entity.VehicleEntity                (abstract)
   └─ immersive_aircraft.entity.DyeableVehicleEntity      (abstract)
      └─ immersive_aircraft.entity.InventoryVehicleEntity (abstract) implements ContainerListener, MenuProvider, Container
         └─ immersive_aircraft.entity.EngineVehicle       (abstract)
            └─ immersive_aircraft.entity.AircraftEntity   (abstract)
               ├─ immersive_aircraft.entity.AirplaneEntity (abstract)
               │   ├─ BiplaneEntity
               │   └─ BambooHopperEntity        (seaplane, floats)
               └─ immersive_aircraft.entity.Rotorcraft     (abstract)
                   ├─ QuadrocopterEntity
                   ├─ GyrodyneEntity            (muscle-powered, food as fuel)
                   └─ AirshipEntity
                       ├─ CargoAirshipEntity
                       └─ WarshipEntity         (built-in HeavyCrossbow turret)
```

Every constructor has the same shape: `(EntityType<? extends X> entityType, Level world, boolean canExplodeOnCrash)`. Concrete classes take `(EntityType<? extends AircraftEntity>, Level)` and pass a fixed boolean.

### `VehicleEntity` (`entity/VehicleEntity.java`): input, sync, passengers, damage

- Synced data: `DATA_HEALTH` (float 0..1, private), `DAMAGE_WOBBLE_TICKS`, `DAMAGE_WOBBLE_SIDE`, `DAMAGE_WOBBLE_STRENGTH`, `BOOST` (int ticks).
- Fields:
  - `public final ResourceLocation identifier`: the entity-type registry key. It selects the JSON.
  - `protected float movementX, movementY, movementZ`: raw key input, -1/0/+1.
  - `public final InterpolatedFloat pressingInterpolatedX/Y/Z`: smoothed input. The default is 10 steps, from `getInputInterpolationSteps()`.
  - `public float roll, prevRoll`: roll is not vanilla state.
  - `public double lastX/Y/Z, secondLastX/Y/Z`: sampled every 10 ticks for `getSpeedVector()`.
  - `public boolean adaptPlayerRotation = true`
  - `protected final boolean canExplodeOnCrash`
- Constructor:
  - `blocksBuilding = true`
  - `setMaxUpStep(0.55f)`
  - `identifier = BuiltInRegistries.ENTITY_TYPE.getKey(getType())`
- `isNoGravity()` returns `true`. Vanilla gravity is off, and IA applies its own gravity (see section 3).
- Owns: `tick()`, `tickPilot()` (private), client interpolation `handleClientSync()` (private), `positionRider`, dismount, `hurt` / `applyDamage` / repair / drop, collision-damage detection in `move`, transform helpers, extra hitboxes (`getAdditionalShapes`), and boost plumbing.
- Abstract: `protected abstract void updateVelocity();` and `protected abstract void updateController();`

### `DyeableVehicleEntity`
- Adds the synced `DYE_COLOR` (int, -1 means none).
- NBT `Color` on the entity, `display.color` on the item.
- `getBodyColor()`, `getHighlightColor()`, `getDefaultDyeColor()` (default `0xFFFFFF`).

### `InventoryVehicleEntity`: data-driven stats, inventory, weapons, friction
- `private final VehicleProperties properties`. It is built in the constructor from `getVehicleData().getProperties()` (see section 5.4: the map stays stale after `/reload`).
- `SparseSimpleInventory`, sized from `VehicleInventoryDescription`, plus the `Container` proxy methods.
- `protected final Map<Integer, List<Weapon>> weapons`. Entries are rebuilt every tick from the weapon slots through `WeaponRegistry`.
- Upgrades: `getTotalUpgrade(VehicleStat)` walks the `upgrade` slots.
- Boost through firework `booster` slots: it overrides `boost()`, `applyBoost()` and `canBoost()`.
- `applyFriction()`: decay, gravity, and fluid and ground friction (section 4).
- Interaction: shift + right-click from outside kicks the first passenger out, or opens the inventory if the vehicle is empty.
- Weapon helpers: `clientFireWeapons(Entity)` and `fireWeapon(int slot, int index, Vector3f direction)`.

### `EngineVehicle`: engine and fuel simulation
- Synced data: `ENGINE` (target throttle, `protected`), `UTILIZATION`, `LOW_ON_FUEL`.
- `public final InterpolatedFloat enginePower = new InterpolatedFloat(20.0f)` and `engineRotation`.
- `public float engineSpinUpStrength, engineSound`.
- HUD state: `public int mainWarning, mslWarning` and `public final EnumMap<Cautions,Integer> cautions` (`PULL_UP`, `VOID`, `DAMAGED`).
- `private final int[] fuel`, one entry per `boiler` slot, sized in the constructor. Constants: `TARGET_FUEL = 1000`, `LOW_FUEL = 900`.
- Tick: engine spin-up, propeller, sounds, server-side fuel burn and refuel, fuel chat messages, auto-shutdown when empty, warnings.
- `getGuiStyle()` returns `GUI_STYLE.ENGINE`, which draws the hotbar engine gauge.

### `AircraftEntity`: generic flight physics
- Implements `updateVelocity()` (glide, power conversion, friction, ground pitch, wind) and `updateController()` (yaw, pitch, stabiliser).
- Roll comes from the X input. Trails (`getTrails`), wind (`getWindStrength`, `getWindEffect`), and `inWaterLevel`.
- It declares its own `protected double lastY`, which hides `VehicleEntity.lastY`. That `lastY` is the glide reference, and `chill()` resets it.

### `AirplaneEntity`: fixed wing
- `useAirplaneControls()` returns `true`, so W/S are read from the push/pull keys.
- Lift by airspeed through `getGravity()`.
- Throttle on up/down keys, brake (`getBrakeFactor()`), thrust along the nose, and a ground push (taxi) mode.

### `Rotorcraft`
- `getForwardDirection()` and `getRightDirection()` are flat and depend on yaw only.
- `convertPower` aligns horizontal velocity only.

### Concrete specialisations (all read from source)

| Class | Notable overrides |
|---|---|
| `BiplaneEntity` | `getBaseTrailWidth`, smoke in `tick`, `getZoom()`=3 |
| `BambooHopperEntity` | `getGravity()` = `0.04f * fluidHeight` when in fluid (buoyancy), else `(1-enginePower)*super`; `worksUnderWater()`=true; ground-pitch on water in `updateVelocity`; `getDismountRotation()`=0; `getZoom()`=6 |
| `QuadrocopterEntity` | `adaptPlayerRotation=false`; `getInputInterpolationSteps()`=5; `getGravity()` = 0.04 in water else `(1-enginePower)*super`; engine auto-on; **yaw follows `pilot.getYHeadRot()`** (mouse steering precedent); strafing; `convertPower` no-op |
| `AirshipEntity` | `getEngineReactionSpeed()`=50; gravity as quadrocopter; auto engine on; vertical speed on Y input; thrust `enginePower^5*engineSpeed*pressZ` |
| `GyrodyneEntity` | `canExplodeOnCrash=false`; `GUI_STYLE.NONE`; engine spun up by W; fuel = player food (`getFuelUtilization` from food level, `causeFoodExhaustion`) |
| `WarshipEntity` | second passenger = turret gunner; overrides `positionRider`, `copyEntityData` (±45° yaw / ±30° pitch clamp), `clientFireWeapons`, `fireWeapon(slot==-1 → turret)`; `getEngineReactionSpeed()`=100 |

---

## 2. Per-tick pipeline, in call order

Concrete `tick()` overrides call `super.tick()` first, then add effects. The chain for a `BiplaneEntity` is shown below; other classes follow the same order.

```
BiplaneEntity.tick()
└ AircraftEntity.tick()
   1. prevRoll = roll
      onGround ? setZRot(roll*0.9f) : setZRot(-pressingInterpolatedX.getSmooth() * ROLL_FACTOR * (1 - inWaterLevel))
   2. NaN guard on deltaMovement
   3. record trails (VehicleData.trails)
   4. inWaterLevel ±0.05 toward wasTouchingWater
   5. EngineVehicle.tick()
      └ InventoryVehicleEntity.tick()
         a. getInventory().tick(this)                    // client requests, server pushes changed slots
         b. rebuild weapons map from "weapon" slots; assign gunner offsets; weapon.tick()
         c. VehicleEntity.tick()
            i.   every 10 ticks: secondLastXYZ = lastXYZ; lastXYZ = pos   → getSpeedVector() = Δ/10 (blocks/tick)
            ii.  if passengers: tickPilot()   // client only: keys → setInputs(x,y,z); dismount/boost keys
            iii. wobble decay, fire cooldown
            iv.  Entity.tick()  (vanilla baseTick: fluids, fire, portals ...)
            v.   handleClientSync()   // non-controlling side lerps to server pos (10 steps)
            vi.  BOOST countdown
            vii. if isControlledByLocalInstance():
                    updateVelocity();          // abstract
                    if (boost > 0) applyBoost();
                    updateController();        // abstract
                    move(MoverType.SELF, getDeltaMovement());   // also does collision-damage detection (client)
            viii. checkInsideBlocks()
            ix.  auto-enter: pushable LivingEntities touching the box board it (rules below)
            x.   if isControlledByLocalInstance(): pressingInterpolatedX/Y/Z.update(movementX/Y/Z)
            xi.  tickDamageParticles(); server: Config.regenerateHealthEveryNTicks repair
      ← back in EngineVehicle.tick():
         enginePower.setSteps(getEngineReactionSpeed() / ACCELERATION)
         enginePower.update(getEngineTarget() * (isInWater() && !worksUnderWater() ? 0.1f : 1.0f))
         engineSpinUpStrength, propeller rotation (client), auto shutdown when no passengers (server),
         engine sound (client), consumeFuel(getFuelConsumption()) (server), refuel() + fuel messages (server),
         warnings (handleWarnings)
└ Biplane: emitSmokeParticle(...)
```

Who runs the physics: `isControlledByLocalInstance()` (vanilla, verified) returns `getControllingPassenger() instanceof Player p ? p.isLocalPlayer() : isEffectiveAi()`.
- With a player pilot, physics runs only on that pilot's client.
- With no player pilot, it runs on the server.
- Everyone else interpolates (`lerpTo` stores the target, and `handleClientSync` moves 1/10 of the way per tick).

`InterpolatedFloat` (`util/InterpolatedFloat.java`):
- `update(n)` sets `value = n` and moves `valueSmooth` toward `n` by `1/steps`.
- `getSmooth()` returns the smoothed value. `getValue()` returns the raw value.
- `decay(towards, f)` sets `valueSmooth = valueSmooth*(1-f) + towards*f`.

Note: the `pressingInterpolated*` values are updated after `updateController` and `move`, so a key press shows up in the physics one tick later.

---

## 3. Physics formulas (controlling side, per tick)

`getProperties().get(STAT)` returns the base value from the JSON multiplied by `getTotalUpgrade(STAT)`. `getAdditive(STAT)` returns the base plus the upgrade minus 1 (used for `STABILIZER` and `FIRE_RESISTANCE`).

Gravity:
- `VehicleEntity.getGravity()` returns `-0.04f`, multiplied by the Ad Astra gravity when that mod is loaded.
- `AirplaneEntity.getGravity()` returns `max(0, 1 - speed*1.5f) * super.getGravity()`, where `speed = |v| * (1 - |forward.y|)`. Gravity reaches zero at about 0.667 blocks/tick of level flight.
- `Rotorcraft` does not override `getGravity()`. Its subclasses do: `QuadrocopterEntity`, `AirshipEntity` and `GyrodyneEntity` return `(1 - getEnginePower()) * super`, so they hover at full power. The quadrocopter and airship return +0.04 in water (they float). `BambooHopperEntity` (an `AirplaneEntity`) uses a buoyancy term.

`InventoryVehicleEntity.applyFriction()` sets the decay and gravity by medium:

| Condition (checked in this order) | `decay` | gravity factor |
|---|---|---|
| In lava | `getLavaDecay()` = `LAVA_FRICTION` (0.7) | ×0.125 |
| `wasTouchingWater` | `getWaterDecay()` = `WATER_FRICTION` (0.9) | ×0.25 |
| `onGround()` with passengers | `getGroundDecay()` = `GROUND_FRICTION` (0.95) | ×1 |
| `onGround()` without passengers | 0.75 | ×1 |
| Otherwise (air) | `1 - FRICTION` (0.985) | ×1 |

```
v = (v.x*decay*HORIZONTAL_DECAY, v.y*decay*VERTICAL_DECAY + gravity, v.z*decay*HORIZONTAL_DECAY)
rf = decay * ROTATION_DECAY
pressingInterpolatedX.decay(0, 1-rf); pressingInterpolatedZ.decay(0, 1-rf)
```
- `AircraftEntity.getGroundDecay()` blends the ground decay with gravity and acceleration: `g = clamp(getGravity()/-0.04)`, `up = min(1, ACCELERATION*0.5)`, result `(base*g + (1-g))*(1-up) + up`.

`AircraftEntity.updateVelocity()`:
1. Glide: `diff = lastY - getY()`. If `GLIDE_FACTOR > 0`: `v += forward * diff * GLIDE_FACTOR * (1 - |forward.y|)`. Diving gains speed and climbing loses it.
2. `convertPower(forward)`: `v = v̂.lerp(forward, LIFT).scale(|v| * (|forward·v̂| * FRICTION + (1 - FRICTION)))`. `LIFT` is how fast velocity aligns with the nose. Flying sideways costs `FRICTION`. `Rotorcraft` applies this to XZ only. The quadrocopter skips it.
3. `applyFriction()`.
4. On the ground: `xRot = (xRot + GROUND_PITCH)*0.9f - GROUND_PITCH`, which settles the nose up by `GROUND_PITCH` degrees. In the air and out of water: wind noise is added to xRot and yRot, and `v += (effect.x, 0, effect.z) * 0.005`.

`AircraftEntity.updateController()`:
- `yRot -= YAW_SPEED * pressingInterpolatedX.getSmooth()`
- If not on the ground: `xRot += PITCH_SPEED * pressingInterpolatedZ.getSmooth()`. Positive xRot is nose down, so W means nose down.
- `xRot *= 1 - getAdditive(STABILIZER)`

`AirplaneEntity.updateController()` returns early if `!isVehicle()`. Otherwise it runs the super method, then:
- Throttle: if `movementY != 0`, `setEngineTarget(clamp(target + 0.1f*movementY, 0, 1))`. If `movementY < 0`, also brake: `v *= BRAKE_FACTOR` (0.95).
- `thrust = enginePower^2 * ENGINE_SPEED`.
- Taxi: if `onGround() && getEngineTarget() < 1`, then `thrust = PUSH_SPEED / (1 + |v|*5) * pressingInterpolatedZ * (1 - enginePower)`.
- `v += forward * thrust`.

Other quantities:
- `getEnginePower()` = `enginePower.getSmooth() * sqrt(getFuelUtilization())`.
- `getSpeedVector()` is the average blocks/tick over the last 10 ticks. HUD, particles and animation use it.
- Forward and right vectors (`VehicleEntity`): `getVehicleNormalTransform()` rotates by `YP(-yRot)`, then `XP(xRot)`, then `ZP(roll)`. `getForwardDirection()` is that rotation applied to (0,0,1). `getRightDirection()` is (1,0,0) and `getTopDirection()` is (0,1,0).
  - Despite its name, `getRightDirection()` points to the pilot's **left**. At yRot = 0 the vehicle faces +Z (south) and +X is east, which is on the left.
  - The X input follows the same convention: the left key gives +1, and the Quadrocopter strafes along `getRightDirection() * pressX`.

---

## 4. Override hooks, with exact signatures copied from source

### `VehicleEntity`
| Signature | Default | Use |
|---|---|---|
| `protected abstract void updateVelocity()` | – | forces / friction / gravity |
| `protected abstract void updateController()` | – | input → rotation / thrust / engine |
| `protected float getGravity()` | `-0.04f` (× Ad Astra) | lift / buoyancy |
| `protected boolean useAirplaneControls()` | `false` | Z axis from `push/pull` instead of `forward/backward` keys |
| `protected float getInputInterpolationSteps()` | `10` | input smoothing (called in ctor!) |
| `public void setInputs(float x, float y, float z)` | stores movementX/Y/Z | **only hook into the private `tickPilot()`**; override to inject mouse-derived input |
| `public boolean canBoost()` / `protected void applyBoost()` / `public void boost()` / `public void boost(int ticks)` | | boost |
| `public float getDurability()` | `1.0f` (Inventory: `DURABILITY` stat) | damage divisor |
| `public float getFireResistance()` | `0` (Inventory: additive `FIRE_RESISTANCE`) | |
| `public Item asItem()` | `Items.STICK` | **must override** (pick result, drop) |
| `protected void drop()` / `protected void dropInventory()` | | destruction drops |
| `protected float getDismountRotation()` | `90.0f` | side to exit |
| `protected Vec3 getDismountOffset(double vehicleWidth, double passengerWidth)` | | |
| `public Vec3 getDismountLocationForPassenger(LivingEntity passenger)` | vanilla override | |
| `public void positionRider(@NotNull Entity passenger, @NotNull MoveFunction positionUpdater)` | seat from JSON | |
| `public void copyEntityData(Entity entity)` | clamps rider yaw ±105° to hull | turrets |
| `public int getPassengerSpace()` | `passengerPositions.size()` | |
| `protected boolean canAddPassenger(@NotNull Entity passenger)` | `size < space && !isEyeInFluid(WATER)` | |
| `@Nullable public Entity getGunner(int offset)` | `passengers[max(0,size-1-offset)]` | |
| `public boolean canTurnOnEngine(Entity pilot)` | `pilot instanceof Player` | |
| `public double getZoom()` | `0.0` | extra 3rd-person camera distance (CameraMixin) |
| `public void chill()` | no-op (Aircraft: `lastY = 0`) | called on dismount |
| `public boolean isValidDimension()` | config `validDimensions` | |
| `public VehicleData getVehicleData()` | `VehicleDataLoader.get(identifier)` | redirect stats id (called from super ctor!) |
| `public void setAnimationVariables(float tickDelta)` | pressing_*, velocity_* | bbmodel anim vars |
| `public List<AABB> getAdditionalShapes()` | from JSON `boundingBoxes` | projectile hits |
| `public Vector3f getForwardDirection()` / `getRightDirection()` / `getTopDirection()` | full transform | |
| `public Matrix4f getVehicleTransform()` / `public Matrix3f getVehicleNormalTransform()` | | |
| `public void setZRot(float rot)`, `public float getRoll()`, `public float getRoll(float tickDelta)` | | roll |
| `public void move(@NotNull MoverType movementType, @NotNull Vec3 movement)` | adds collision damage | |
| `public boolean hurt(@NotNull DamageSource source, float amount)` | | |
| `public InteractionResult interact(@NotNull Player player, @NotNull InteractionHand hand)` | repair / ride | |
| `protected void addItemTag(@NotNull CompoundTag tag)` / `protected void readItemTag(@NotNull CompoundTag tag)` / `public void fromItemStack(ItemStack stack)` | | item ↔ entity NBT |

### `InventoryVehicleEntity`
- `public VehicleProperties getProperties()`
- `public VehicleInventoryDescription getInventoryDescription()`
- `public List<ItemStack> getSlots(String slotType)`
- `public float getTotalUpgrade(VehicleStat stat)`
- `protected float getGroundDecay()`, `protected float getWaterDecay()`, `protected float getLavaDecay()`
- `protected void applyFriction()`
- `public Map<Integer, List<Weapon>> getWeapons()`
- `public List<WeaponMount> getWeaponMounts(int slot)`
- `public void clientFireWeapons(Entity entity)`
- `public void fireWeapon(int slot, int index, Vector3f direction)`
- `public boolean isScoping()`
- `public void openInventory(ServerPlayer player)`

### `EngineVehicle`
- `protected SoundEvent getEngineStartSound()`, `protected SoundEvent getEngineSound()`
- `protected float getEngineVolume()` (0.25), `protected float getEnginePitch()` (1.0)
- `protected float getEngineReactionSpeed()` (20)
- `public boolean worksUnderWater()` (false)
- `public GUI_STYLE getGuiStyle()` (`ENGINE`; `NONE` hides the gauge)
- `public float getEnginePower()`, `public float getEngineTarget()`, `public void setEngineTarget(float engineTarget)`
- `public float getFuelUtilization()`, `public boolean isFuelLow()`, `public String getFuelType()` ("fuel"; used in lang key `immersive_aircraft.<type>.low|out|none`)
- `public float getFuelConsumption()`, `public float consumeFuel(float consumption)`
- `public float getPropellerSpeed()`
- `public void emitSmokeParticle(float x, float y, float z, float nx, float ny, float nz)`

### `AircraftEntity`, `AirplaneEntity`, `Rotorcraft`
- `protected void convertPower(Vec3 direction)`
- `protected float getBaseTrailWidth(Matrix4f transform, int index, TrailDescriptor trail)`
- `public List<Trail> getTrails()`
- `public float getWindStrength()`, `public Vector3f getWindEffect()`
- `protected float getBrakeFactor()` (Airplane)
- Rotorcraft overrides `getForwardDirection()`, `getRightDirection()` and `convertPower`.

Vanilla overrides widely used by subclasses: `public void tick()`, `isPushedByFluid()` (TunnelDigger returns false), and `setMaxUpStep(float)` (vanilla 1.20.1 `Entity`, verified).

---

## 5. Vehicle stats from JSON

### 5.1 Loader and id resolution
- `immersive_aircraft.data.VehicleDataLoader extends DataLoader extends SimpleJsonResourceReloadListener`, built with `super(new Gson(), "aircraft")`.
- It is registered in `DataLoaders` with `Registration.registerDataLoader("aircraft", new VehicleDataLoader())`. On Forge it is added in `ForgeBusEvents.addReloadListenerEvent`.
- Path: `data/<namespace>/aircraft/<path>.json`, from any mod or datapack. No registration is needed: the reload listener scans all namespaces.
- Key: `VehicleEntity.identifier = BuiltInRegistries.ENTITY_TYPE.getKey(getType())`. For entity `skyforce:f16` the file is `data/skyforce/aircraft/f16.json`.
- `apply(...)`:
  - Clears `REGISTRY` and runs `new VehicleData(json)` for each file.
  - Catches `IllegalArgumentException | JsonParseException`, logging `Parsing error on aircraft {}`.
  - Copies the result into `CLIENT_REGISTRY`.
- `public static VehicleData get(ResourceLocation identifier)` returns `CLIENT_REGISTRY.getOrDefault(identifier, EMPTY)` and fails silently.
  - `EMPTY` has no seats, so `getPassengerSpace()` is 0. Right-click then opens the inventory instead of mounting. That is the symptom of a missing JSON.
- Sync: `network/s2c/AircraftDataMessage` serialises `REGISTRY`. The client receive replaces `CLIENT_REGISTRY`. Forge sends it from `ForgeBusEvents.onDatapackSync` (`OnDatapackSyncEvent`, both on join and on reload) together with `VehicleUpgradesMessage`.
- Override `getVehicleData()` to share another vehicle's stats. It is called during the `InventoryVehicleEntity` and `EngineVehicle` super constructors, so it must not read subclass fields.

### 5.2 JSON schema (`entity/misc/VehicleData.java`, `VehicleData(JsonObject json)`)

| Key | Required? | Shape |
|---|---|---|
| `properties` | **yes** (null → NPE in `Utils.getFloatElement`) | object `{statName: number}`; only names registered in `VehicleStat.STATS` are read; unknown keys silently ignored (IA's own JSON contains dead keys `driftDrag`, `fraction`, `wasterFriction`) |
| `inventorySlots` | **yes** | array of slot objects (5.3) |
| `weaponMounts` | **yes** (may be `[]`) | array, **one entry per `weapon` slot in slot order** (`weaponSlots.remove(0)` → more entries than weapon slots = IndexOutOfBounds). Entry = `{ "ROTATING"|"FRONT"|"DROP": [ {x,y,z,yaw,pitch,roll,"blocking":bool}, ... ] }` (`WeaponMount.Type.valueOf(key)`; angles in degrees) |
| `passengerPositions` | **yes** (may be `[]`) | array of arrays. Outer index = (passenger count − 1); inner list = seat for each passenger at that count. `[0][0]` = pilot. `{x,y,z}` used (`yaw/pitch/roll` parsed but ignored for riders). Outer size = `getPassengerSpace()` |
| `boundingBoxes` | **yes** (may be `[]`) | `[{width,height,x,y,z}]`, vehicle-local, rotated with quantised yaw/pitch/roll. **Only for projectile hits** (`ProjectileUtilMixin`), hitbox rendering, culling, damage particles. Terrain collision uses only the `EntityType` size |
| `trails` | optional | `[{x,y,z,size,rotate,gray,length(int)}]` (AircraftEntity only) |

Missing required arrays cause an NPE, which the loader does not catch. That breaks the whole datapack reload. Always include empty `[]`s.

### 5.3 Stats (`item/upgrade/VehicleStat.java`)
`public record VehicleStat(String name, boolean positive, float defaultValue)`. Register a custom stat with `public static VehicleStat register(String name, boolean positive, float defaultValue)`. Immersive Machinery does this with `register("drillingSpeed", true, 1.0f)` in `Common`, a static field loaded at mod init.

| Constant | JSON key | Default | Used by |
|---|---|---|---|
| ENGINE_SPEED | engineSpeed | 0 | thrust (Airplane `p²`, Airship/Quad `p⁵`, Gyro `p²·sin(pitch)`) |
| VERTICAL_SPEED | verticalSpeed | 0 | Y input (Rotorcraft) |
| YAW_SPEED | yawSpeed | 0 | deg/tick × pressX (Quad: fraction of head-yaw diff) |
| PITCH_SPEED | pitchSpeed | 0 | deg/tick × pressZ (airborne) |
| PUSH_SPEED | pushSpeed | 0 | taxi thrust (Airplane/Gyro on ground, target<1) |
| BRAKE_FACTOR | brakeFactor | 0.95 | Airplane brake multiplier |
| ACCELERATION | acceleration | 1.0 | engine reaction (`steps = reactionSpeed/acc`), ground decay blend |
| DURABILITY | durability | 1.0 | damage divisor |
| FIRE_RESISTANCE | fireResistance | 0 | additive, 1 = immune |
| FUEL | fuel | 1.0 | consumption multiplier |
| FRICTION | friction | 0.015 | air decay `1-f`; drag in `convertPower` |
| GLIDE_FACTOR | glideFactor | 0 | altitude→speed |
| LIFT | lift | 0 | velocity→nose alignment |
| ROLL_FACTOR | rollFactor | 0 | visual roll degrees per X input |
| GROUND_PITCH | groundPitch | 0 | nose-up degrees on ground/water |
| STABILIZER | stabilizer | 0 | additive; pitch damping |
| WIND | wind | 0 | wind sensitivity |
| MASS | mass | 1.0 | wind noise period |
| HUD | hud | -1 | HUD drawn when value == 0 (upgrade `gyroscope_hud` sets -1 → ×0) |
| DIALS | dials | -1 | dials drawn when == 0 |
| GROUND_FRICTION | groundFriction | 0.95 | ground decay (with passengers) |
| WATER_FRICTION | waterFriction | 0.9 | |
| LAVA_FRICTION | lavaFriction | 0.7 | |
| ROTATION_DECAY | rotationDecay | 0.97 | decay of pressingInterpolatedX/Z |
| HORIZONTAL_DECAY | horizontalDecay | 0.97 | |
| VERTICAL_DECAY | verticalDecay | 0.97 | |

How upgrades combine (`getTotalUpgrade`): start at `value = 1`. First multiply by `(1+u)` for each negative `u`, then add each positive `u`. The result is clamped to ≥ 0. A stat whose base value is 0 can never be raised by an upgrade.
- Upgrade files: `data/<ns>/aircraft_upgrades/<item_path>.json`, as `{statName: delta}`. The file id must be a registered item id (`UpgradeDataLoader`).

Stock values (from the jar):
```
biplane      fuel 1.25 yaw 5 pitch 4 engineSpeed .03 push .025 glide .05 lift .15 roll 45 groundPitch 4 wind .025 mass 1
bamboo_hopper fuel 1.5 yaw 3.5 pitch 3.5 engineSpeed .03 push .02 glide .075 lift .15 roll 30 groundPitch 1 wind .04 mass 2 groundFriction .925
quadrocopter fuel .5 stab .1 yaw .15 pitch 1.5 engineSpeed .0325 vertical .0325 lift .1 roll 15 wind .0125 groundFriction .25 hDecay .9 vDecay .8
gyrodyne     stab .3 yaw 5 pitch 5 engineSpeed .3 push .3 vertical .04 lift .1 roll 30 wind .05 mass 4 groundFriction .8 hDecay .925 vDecay .9
airship      stab .1 yaw 5 engineSpeed .02 vertical .025 lift .1 roll 5 wind .05 mass 3 groundFriction .5 vDecay .925
cargo_airship stab .1 fuel 1.25 yaw 5 engineSpeed .0175 vertical .02 lift .1 roll 5 wind .05 mass 8
warship      fuel .8 durability 3 stab .1 yaw 2.5 engineSpeed .035 vertical .025 lift .1 roll 3 wind .01 mass 10 groundFriction .5 vDecay .925
(IM tunnel_digger: durability 4 fuel 3 yaw 7 engineSpeed .1 roll 5 mass 5 groundFriction .8)
```

### 5.4 Caching caveats
- `VehicleProperties` stores the `Map<VehicleStat,Float>` instance it received in the constructor. After `/reload`, entities that already exist keep the old base stats until they are re-created.
- `EngineVehicle.fuel[]` is sized once in the constructor.
- `InventoryVehicleEntity.getInventory()` calls `initInventory()` whenever the slot count differs from the JSON. If a reload changes the slot count while entities are loaded, the in-memory inventory is wiped.

---

## 6. Inventory (`entity/inventory/VehicleInventoryDescription.java`)

Slot JSON keys: `type` (required), `x`, `y` (required, GUI pixels), `cols` (default 1), `rows` (default 1), `boxed` (default false; draws a framed side panel). The `ingredient` type also takes `ingredient` (Ingredient JSON) and `maxStackSize` (default 64).

Indices are assigned in JSON order. Inside a block the loop is `for sx in cols: for sy in rows`, so indices run down each column first. Saved NBT (`Inventory`) is keyed by index, so reordering the JSON scrambles items in existing vehicles.

| type | constant | Slot class / accepts |
|---|---|---|
| `inventory` | `INVENTORY` | any; only these may be extracted by hoppers (`canTakeItem`) |
| `boiler` | `BOILER` | `FuelSlotDescription` → fuel items |
| `weapon` | `WEAPON` | `TypedSlotDescription(WeaponItem.class, 1)` |
| `upgrade` | `UPGRADE` | `UpgradeSlotDescription` (upgrade items) |
| `booster` | `BOOSTER` | `FireworkRocketItem`, 64 |
| `banner` | `BANNER` | `BannerItem`, 1 |
| `dye` | `DYE` | `DyeItem`, 1 |
| `ingredient` | `INGREDIENT` | `IngredientSlotDescription` |

- Custom slot types: `public static String registerSlotType(String name, SlotDescription.SlotDescriptionFactory slotFactory, SlotDescription.SlotDescriptionDecoder slotDecoder)`.
  - Precedent: Immersive Machinery `Common.SLOT_SHARDS = registerSlotType("im_shards", (type, index, x, y, json) -> new IngredientSlotDescription(type, index, x, y, json, Ingredient.of(Items.AMETHYST_SHARD), 64), IngredientSlotDescription::new)`.
  - Register custom types before the datapack loads, or loading fails with `IllegalArgumentException("Unknown slot type")`.
  - Register them on the client too, because `SLOT_DECODER.get(type)` must not return null during sync.
- Client sync: `SparseSimpleInventory.tick` and `RequestInventory` only push slot indices from 0 up to, but not including, `lastSyncIndex` (the index of the last non-`inventory` slot). The slot at that exact index never reaches clients unless the GUI is open.
  - IA's biplane and warship put a `boiler` there, which is server-only. The gyrodyne, quadrocopter and bamboo hopper put an `upgrade` there.
  - Rule for the add-on: list weapon, upgrade, booster and dye slots first, end the non-inventory slots with a `boiler`, and put `inventory` blocks last. The client needs upgrades because pilot physics runs on the client.

Stock layouts (index ranges):

| vehicle | size | slots | lastSyncIndex | seat configs |
|---|---|---|---|---|
| airship | 23 | weapon[0], upgrade[1-3], banner[4], dye[5], boiler[6], inventory[7-22] | 6 | 2 |
| bamboo_hopper | 24 | boiler[0], booster[1], weapon[2], weapon[3], upgrade[4-7], inventory[8-23] | 7 | 3 |
| biplane | 24 | booster[0], weapon[1], banner[2], upgrade[3-6], boiler[7], inventory[8-23] | 7 | 1 |
| cargo_airship | 87 | upgrade[0-3], banner[4], dye[5], boiler[6], inventory[7-86] | 6 | 2 |
| gyrodyne | 22 | weapon[0], upgrade[1-3], inventory[4-21] | 3 | 2 |
| quadrocopter | 9 | boiler[0], weapon[1], upgrade[2], inventory[3-8] | 2 | 1 |
| warship | 79 | upgrade[0-2], weapon[3], dye[4], upgrade[5-7], weapon[8], booster[9], boiler[10-12], inventory[13-78] | 12 | 4 |

A vehicle with no `boiler` slots never needs fuel: `fuel.length == 0` makes `getFuelUtilization()` return 1.

---

## 7. How pilot input reaches the entity

Keybinds (`client/KeyBindings`, all `public static final KeyMapping`):
- Movement: `left, right, forward, backward, up, down, pull, push`
- Other: `dismount` (R), `boost` (B), `use`
- On Forge, `useCustomKeybindSystem` only applies to Fabric. Forge uses `FallbackKeyMapping`, which mirrors the vanilla key (WASD, Space, Shift, right mouse) until the player rebinds it.
- They are registered in `forge/.../ClientForge` with `KeyBindings.list.forEach(event::register)`.

Flow:
1. Client, `VehicleEntity.tickPilot()` (private; it runs only when there are passengers):
   - For any local player aboard: `dismount.consumeClick()` sends `CommandMessage(Key.DISMOUNT, getDeltaMovement())`, but only when `onGround()` or on a second press within 20 ticks. Otherwise it shows the `immersive_aircraft.tried_dismount` message. `boost.consumeClick() && canBoost()` sends `CommandMessage(Key.BOOST, ...)`.
   - Pilot (`getPassengers().get(0)`) is the local player: it calls `setInputs(x, y, z)` with these values.
     - x: `left` = +1, `right` = -1.
     - y: `up` = +1, `down` = -1.
     - z: forward or push = +1, backward or pull = -1. Push/pull is used when `useAirplaneControls()` is true.
   - Otherwise it calls `setInputs(0,0,0)`.
2. The keys themselves are never sent. On the pilot's client, physics uses them and the result goes to the server through the vanilla `ServerboundMoveVehiclePacket` (position plus yRot/xRot).
   - On the server and on other clients, `movementX/Y/Z` and `pressingInterpolated*` stay 0 or stale.
   - `roll` is not synced: other players see it computed from those stale inputs.
3. IA's own c2s packets (`network/c2s`, registered through `immersive_aircraft.cobalt.network.NetworkHandler`):

| Message | Sent from | Server action |
|---|---|---|
| `EnginePowerMessage(float engineTarget)` | `EngineVehicle.setEngineTarget` when `isControlledByLocalInstance()` and the value changed | `setEngineTarget` if the sender is a passenger |
| `CommandMessage(Key, Vec3 velocity)` with Key `DISMOUNT, INVENTORY, BOOST, DAMAGE` | tickPilot; `INVENTORY` from the `LocalPlayer.sendOpenInventory` mixin (E key) | DISMOUNT: `stopRiding`, `chill()`, `setDeltaMovement(client v)`. BOOST: `boost()`. INVENTORY: `openInventory`. DAMAGE is unused |
| `FireMessage(int slot, int index, Vector3f direction)` | the `clientFire` implementations in `RotaryCannon`, `HeavyCrossbow` and `BombBay`, reached through `InventoryVehicleEntity.clientFireWeapons` (called from `ClientMain.tick` while `use` is held, the main hand is empty, and the player has been in the vehicle for more than 20 ticks) | `vehicle.fireWeapon(slot,index,dir)` |
| `CollisionMessage(float damage)` | `VehicleEntity.move` on the client | section 9 |
| `RequestInventory(int id)` | first client tick | pushes `InventoryUpdateMessage`s |

4. Hooks for the two control modes:
   - **Classic keyboard:** reuse as-is. Use `AirplaneEntity` for jets, or the `useAirplaneControls()` / `getInputInterpolationSteps()` hooks.
   - **Mouse-aim arcade:**
     - Option A: override `setInputs(float,float,float)`. `tickPilot` calls it every tick on the pilot's client, just before `updateVelocity`/`updateController`. Replace x and z with values derived from the camera-to-nose angle.
     - Option B: override `updateController()` and steer from `getControllingPassenger().getYHeadRot()` / `getXRot()`. `QuadrocopterEntity.updateController` already does this for yaw.
     - Either way, keep client-only classes (`Minecraft`, `KeyMapping`) out of common code paths that also run on the server. `updateController` runs on the server when there is no player pilot.
   - **Server-side input:** anything the server needs (turret aim, missile lock, flare key) must go in your own `Message` subclass. Register it with `NetworkHandler.registerMessage(String modId, Class<T>, Function<FriendlyByteBuf,T>)` (present in the jar) and send it with `NetworkHandler.sendToServer(...)`. Immersive Machinery does this with `TunnelDiggerControlsUpdate`.
5. Camera, from the client mixins:
   - `CameraMixin` adds `getZoom()` to the third-person distance.
   - `GameRendererMixin` rolls and pitches the first-person camera with the vehicle when `adaptPlayerRotation` is true.
   - `LivingEntityRendererMixin` tilts rider models.
   - `ClientMain` switches perspective on entering (`separateCamera`, `useThirdPersonByDefault`).
   - `PlayerEntityMixin.wantsToStopRiding` returns false, so Shift never dismounts.
   - Breaking blocks while riding is 5× faster (mixin and `ForgeBusEvents.onPlayerBreakSpeed`).

---

## 8. Engine start and fuel (`EngineVehicle`)

- `setEngineTarget(float)` does nothing unless `getFuelUtilization() > 0` or the target is 0.
  - On the client it sends `EnginePowerMessage` and plays the start sound when going from 0 to above 0.
  - The value is stored in synced `ENGINE`.
- Who sets the target:
  - Airplane: Space/Shift move it ±0.1 per tick.
  - Airship and Quadrocopter: `setEngineTarget(1)` whenever `canTurnOnEngine(pilot)`.
  - Gyrodyne: W spins it up by `+0.05*pressZ - 0.035` per tick.
  - Immersive Machinery `MachineEntity`: `setEngineTarget(1)` every tick.
- The server sets the target to 0 when the vehicle has no passengers.
- Power: `enginePower` uses `steps = getEngineReactionSpeed()/ACCELERATION` and goes toward `target × (isInWater() && !worksUnderWater() ? 0.1 : 1)`. `getEnginePower()` multiplies that by `sqrt(utilization)`.
- Fuel (server):
  - Each tick: `consumeFuel(getEngineTarget() * FUEL * Config.fuelConsumption)`. Each whole unit takes 1 from every boiler, and a fraction is taken by chance.
  - Refuel runs only while ridden. While `fuel[i] <= 1000`, it eats items from boiler slot i. Burn time is `Utils.getFuelTime`: `Config.fuelList` (default `minecraft:blaze_powder`=1200) first, then vanilla burn time if `acceptVanillaFuel`. The crafting remainder is kept.
  - `getFuelUtilization()` = `runningBoilers/boilers × (isFuelLow() ? 0.75 : 1)`, where low means every boiler is ≤ 900. It is synced to the client through `UTILIZATION`.
  - It returns 1 when `Config.fuelConsumption==0`, when the pilot is creative and `!burnFuelInCreative`, or when there are no boilers.
- Chat messages: `immersive_aircraft.<getFuelType()>.low|out|none`.
- NBT: `Fuel0..FuelN`.

---

## 9. Seats, passengers, dismount, gunners

- Mount: `interact` → server `player.startRiding(this)`.
  - Blocked for a non-valid dimension (`invalid_dimension`), on secondary use, or by `canAddPassenger` (no free seat, or the vehicle's eye is in water).
  - A damaged vehicle (health < 1) is repaired by right-click instead of mounted, unless `requireShiftForRepair` is set. Each click adds `repairSpeed` 0.025 and costs `repairExhaustion` food.
  - `InventoryVehicleEntity.interact` (health ≥ 1): shift + right-click from outside kicks out passenger 0, or opens the GUI if the vehicle is empty. Vehicles with 0 seats always open the GUI.
- The pilot is `getControllingPassenger()`, which is the first passenger if it is a `LivingEntity`.
- Seat placement: `positionRider` uses `passengerPositions[size-1][index]`, transformed by `getVehicleTransform()`, plus `getMyRidingOffset()`. Animals get +0.2 z.
  - When `adaptPlayerRotation` is true, rider yaw follows hull yaw changes.
  - `copyEntityData` clamps rider yaw to ±105° of the hull. `WarshipEntity` overrides this for its turret gunner (±45° yaw, ±30° pitch).
- Weapon to gunner mapping: weapon slot k, counted in `weapons` map iteration order (ascending slot index), gets offset k. `getGunner(k)` returns `passengers[max(0, size-1-k)]`. The first weapon slot belongs to the last passenger, and extra weapons fall back to the pilot. Only that passenger's `use` fires it (`clientFireWeapons`).
- Auto-enter: on the server, when the pilot is not a player, a touching pushable `LivingEntity` with `!isPassenger()` that is narrower than the vehicle and allowed by `AutoEnterRules` boards, while `passengers < space-1`.
- Dismount:
  - R key with the rules from section 7, then server `CommandMessage DISMOUNT`. The server applies the pilot's client velocity to the vehicle.
  - Position: `getDismountLocationForPassenger` tries the side at `yRot + getDismountRotation()` (default 90°). It falls back to vanilla.
  - TunnelDigger shows a fuller pattern: try behind, then right, then left, then front.

---

## 10. Collision, damage, crash

- Terrain collision: vanilla `Entity.move` with the `EntityType` box. `setMaxUpStep(0.55f)` is the default step height. `canBeCollidedWith()` is true (boat-like), and entities collide through `canCollideWith`.
- Collision damage, in `VehicleEntity.move`, client side only (so only when a player pilots):
  ```
  prediction = pos + movement; super.move(...)
  if ((verticalCollision||horizontalCollision) && level.isClientSide && Config.collisionDamage):
     error = |prediction - pos|;  if (error <= movement.length()):
        collision = error - (verticalCollision ? |getGravity()| : 0) - 0.05
        if collision > 0: repeat = 1 - (wobbleTicks+1)/10;  damage = collision * collisionDamageMultiplier(40) * repeat²
                          → sendToServer(new CollisionMessage(damage))
  ```
  Server side, `CollisionMessage.receive`:
  - Calls `vehicle.hurt(fall(), damage)`.
  - If the vehicle was destroyed, it also hurts the player for `damage*crashDamage(2.0)`. With `preventKillThroughCrash`, that is capped at `health-1`.
- `hurt(DamageSource, float)`:
  - Fire damage is scaled by `1 - fireResistance`. `setRemainingFireTicks` is forced to 0. Lava does 4 damage every 10 ticks. In-fire damage has a 10-tick cooldown.
  - A creative attacker gets `dropInventory()` and `discard()` (no item drop).
  - A player punching an empty vehicle deals at least 5 per hit.
  - Wobble: `side = -side`, `ticks = 10`, `strength += sqrt(amount)*5/(1+strength*0.05)`.
  - Then `applyDamage(amount / getDurability() / Config.damagePerHealthPoint(30), force = !(directEntity instanceof Player))`.
- Health is a float from 0 to 1. A vehicle with durability 1 dies after 30 damage; the warship (durability 3) after 90.
- At 0 health:
  - If `force && canExplodeOnCrash && enableCrashExplosion`, the vehicle calls `level.explode(this, x,y,z, crashExplosionRadius 2.0, enableCrashFire false, enableCrashBlockDestruction ? MOB : NONE)`.
  - If `doEntityDrops && enableDropsForNonPlayer`, it runs `dropInventory()` (cargo if `dropInventory`, other slots if `dropUpgrades`) and `drop()` (the item with NBT, if `dropAircraft`).
  - Then `discard()`.
- `checkFallDamage` does nothing; landing damage comes only from the collision check above.
- Projectiles also hit the extra JSON `boundingBoxes` (`ProjectileUtilMixin`).
- The caution HUD (`handleWarnings`) shows `PULL_UP` when sinking toward sea level at engine power ≥ 0.5, `VOID` below `minY`, and `DAMAGED` below 20% health.

---

## 11. Ground vehicles

### 11.1 What IA itself does on the ground
- **No IA vehicle is a ground vehicle.** All seven are `AircraftEntity` subclasses.
- Ground behaviour IA does have:
  - Airplane taxi: `PUSH_SPEED` thrust while `getEngineTarget() < 1`. Yaw still works on the ground; pitch is frozen and pulled to `-GROUND_PITCH`.
  - Ground friction (`groundFriction`).
  - Roll decays ×0.9 on the ground.
  - The Gyrodyne has a ground push like the airplane.
- **Boat-like behaviour:** `BambooHopperEntity` floats through a positive `getGravity()` proportional to fluid depth, plus `worksUnderWater()`. The quadrocopter and airships return +0.04 gravity in water.
- **Official ground precedent:** Immersive Machinery's `immersive_machinery.entity.MachineEntity extends EngineVehicle`, which `TunnelDigger` extends. It skips `AircraftEntity` entirely:
  - `updateController()`: `setEngineTarget(1.0f)`; `setYRot(getYRot() - YAW_SPEED * pressingInterpolatedX.getSmooth())`; if `onGround()`, `v += forward * (enginePower² * ENGINE_SPEED * pressingInterpolatedZ.getSmooth())`.
  - `updateVelocity()`: its own copy of `applyFriction`. Decay is 0.9 in water and `GROUND_FRICTION` on the ground. Gravity is `getGravity()` (-0.04, ×0.25 in water). It applies `HORIZONTAL_DECAY`, `VERTICAL_DECAY` and `ROTATION_DECAY`.
  - `tick()`: roll ×0.9 on the ground; in the air, roll = `-pressX*ROLL_FACTOR*speed`.
  - TunnelDigger also calls `setMaxUpStep(1.1f)` to climb full blocks, overrides `isPushedByFluid()` to false, and has a custom dismount search.

### 11.2 Recipe for a tank that drives and never flies
Extend `EngineVehicle`, not `AircraftEntity`. `AircraftEntity` forces input-driven roll, wind, glide, `convertPower` lift and trails. Everything below uses only verified API:

```java
public class TankEntity extends EngineVehicle {
    public TankEntity(EntityType<? extends TankEntity> type, Level level) {
        super(type, level, true);
        setMaxUpStep(1.05f);           // climb 1 block (default 0.55f from VehicleEntity)
        adaptPlayerRotation = false;   // hull turning doesn't drag the view / no camera roll (Quadrocopter precedent)
    }
    @Override public Item asItem() { return SkyItems.TANK.get(); }   // SkyItems = placeholder for our registry; IA default is Items.STICK
    @Override public boolean isPushedByFluid() { return false; }

    @Override protected void updateController() {
        if (!isVehicle()) return;                                   // like AirplaneEntity
        if (canTurnOnEngine(getControllingPassenger())) setEngineTarget(1.0f);
        setYRot(getYRot() - getProperties().get(VehicleStat.YAW_SPEED) * pressingInterpolatedX.getSmooth());
        if (onGround()) {
            Vector3f fwd = getForwardDirection();                    // includes pitch/roll if you tilt the hull
            float thrust = (float) (Math.pow(getEnginePower(), 2.0) * getProperties().get(VehicleStat.ENGINE_SPEED))
                           * pressingInterpolatedZ.getSmooth();
            setDeltaMovement(getDeltaMovement().add(toVec3d(fwd.mul(thrust))));
        }
        // turret yaw/pitch → own Message to server (inputs aren't synced)
    }

    @Override protected void updateVelocity() {
        applyFriction();               // gravity -0.04 + ground/water/lava friction; isNoGravity()==true so this is the ONLY gravity
        // tracks: kill sideways slip (IA has no lateral grip besides convertPower/LIFT)
        Vec3 v = getDeltaMovement(); Vec3 right = toVec3d(getRightDirection());
        double side = v.dot(right);
        if (onGround()) setDeltaMovement(v.subtract(right.scale(side * 0.8)));
    }
}
```
Points to handle:
- **It never flies:** there is no lift term, and `getGravity()` stays at -0.04. Do not extend `AirplaneEntity`, whose gravity override removes gravity with speed.
- **Hull pitch and roll on slopes:** IA does nothing here. `xRot` and `roll` stay where you put them. Sample terrain under the hull to set them, or keep them flat. If you keep them flat, `getForwardDirection()` is flat. Alternatively, override `getForwardDirection()` like `Rotorcraft`.
- **Controls:** `useAirplaneControls()` stays false, so W/S/A/D map to forward/backward/left/right. Space/Shift give `movementY = ±1`, which is free for turret elevation or similar. Shift while stopped on the ground shows the "mount.onboard" hint.
- **Turret beyond ±105°:** override `public void copyEntityData(Entity entity)` (WarshipEntity pattern) and `positionRider` if the gunner seat moves.
- **Stats JSON:** `data/skyforce/aircraft/tank.json` with `properties` (`yawSpeed`, `engineSpeed`, `groundFriction`, `durability`, `fuel`, `horizontalDecay`, ...), `inventorySlots` (weapon/upgrade first, `boiler` as the last non-inventory slot), `weaponMounts` (one per weapon slot; use `ROTATING` for a turret), `passengerPositions`, `boundingBoxes` (hit boxes), all present.
- **Water:** engine power drops to 10% in water unless `worksUnderWater()` returns true. Riders cannot board while the vehicle's eye is under water.
- **Mobs:** they auto-board when there are at least 2 seats. Override `canAddPassenger` to restrict this.
- **Climbing risk (from the formula, not tested):** a step-up adds about `stepHeight` to the collision `error`. The guard `error <= movement.length()` only filters it out while the tank moves slower than the step height per tick. A tank faster than about 0.5 blocks/tick that steps 0.5 blocks may take collision damage. Use durability, keep the step at 1.05 or more, or override `move(...)` (you must call `super.move`).

### 11.3 Jets (fighter)
Extend `AirplaneEntity`. Tune `engineSpeed`, `lift`, `friction`, `pitchSpeed`, `yawSpeed`, `rollFactor` and `stabilizer` in the JSON. Override `getGravity()` for a different lift curve. Override `updateController()` (call super first) for afterburner or mouse aim.
- Roll is purely visual (`setZRot` in `AircraftEntity.tick`). Real bank-to-turn needs your own math in `updateController()`. Override `tick()` after super to keep your own roll.

---

## 12. Risks and pitfalls

1. **Speed cap on dedicated servers (vanilla, verified in the mapped jar):** `ServerGamePacketListenerImpl.handleMoveVehicle` rejects vehicle packets with "moved too quickly" when `distSq - serverDeltaMovement.lengthSqr() > 100.0` and the player is not the singleplayer owner. IA has no mixin against this. Client-piloted vehicles leave server `deltaMovement` mostly untouched, so roughly **10 blocks/tick (200 m/s)** is the hard limit for jets. It also prints "moved wrongly" when the server-side re-move differs by more than 0.0625.
2. Inputs and `pressingInterpolated*` exist only on the controlling side. Server logic must not read them.
3. A missing required JSON array causes an NPE that is not caught, which breaks the reload. A missing file gives `EMPTY` data silently: no seats and no slots.
4. The slot at `lastSyncIndex` is never synced to clients (section 6).
5. `getVehicleData()`, `getInputInterpolationSteps()` and `getInventoryDescription()` are called from super constructors. Overrides must not depend on subclass fields.
6. Stats are cached per entity, so `/reload` does not update vehicles that are already loaded.
7. `asItem()` defaults to `Items.STICK`. A missing override drops sticks and breaks the pick result.
8. The IA jar is SRG-named: use `fg.deobf`.

Not checked: weapon classes in depth (BulletWeapon, BombBay and the rest are only referenced here for the gunner mapping), renderers and bbmodel loading, and the Fabric glue.
