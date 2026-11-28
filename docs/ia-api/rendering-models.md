# Immersive Aircraft 1.5.0 (Forge 1.20.1): rendering and model format

Scope: how IA loads `.bbmodel` files, how its renderers find and animate parts, how textures and dye colours work, and how to register renderers on Forge. Written for the `skyforce` addon (package `com.craftostudio.skyforce`).

Sources:
- IA source, branch 1.20.1: `ref/ia-src/common/src/main/java/immersive_aircraft/{resources/BBModelLoader.java, resources/bbmodel/*, client/render/entity/**}`, `forge/src/main/java/immersive_aircraft/forge/*`.
- The jar `ref/ia.jar` (1.5.0+1.20.1-forge). I checked the relevant parts with `javap -p` and `javap -c`. The signatures and the important constants match the source: the variable names, `"textures/entity/"`, `"lod0"`/`"lod1"`, `animations.get(0)`, the `visibility` gate and the health-tint constants. Minecraft method names in the jar are SRG names (`m_7392_` = `render`, and so on).
- I ran a load test through IA's real parser (details in section 11). The skeleton in section 10 loads and its animations evaluate. IA's own models load the same way.

`ref/` = `C:\Users\Sayan\AppData\Local\Temp\claude\89d6f6adfb8dfaf7\91ce9c38-0051-4ae7-b2fa-a419cb071c1d\scratchpad\ref`.

---

## 1. File location and IDs

`immersive_aircraft.resources.BBModelLoader extends SimplePreparableReloadListener<Map<ResourceLocation, JsonElement>>`

```java
public static final Map<ResourceLocation, BBModel> MODELS = new HashMap<>();
protected Map<ResourceLocation, JsonElement> prepare(ResourceManager resourceManager, ProfilerFiller profiler)
// resourceManager.listResources("objects", n -> n.getPath().endsWith(".bbmodel"))
// id = new ResourceLocation(location.getNamespace(), name.substring(8, name.length() - 8));  // strips "objects/" and ".bbmodel"
protected void apply(Map<ResourceLocation, JsonElement> jsonMap, ResourceManager rm, ProfilerFiller p)
// MODELS.clear(); MODELS.put(id, new BBModel(json, id))
```

- The loader scans every namespace, so an addon can ship models under its own namespace with no extra code.
  - `assets/skyforce/objects/f16.bbmodel` becomes `skyforce:f16`.
  - `assets/skyforce/objects/jets/f16.bbmodel` becomes `skyforce:jets/f16`.
- These are client resource-pack assets, not datapack data. F3+T reloads them.
- Registration: `DataLoaders` calls `Registration.registerResourceLoader("objects_bbmodel", new BBModelLoader())`. On Forge, `immersive_aircraft.forge.ClientForge#data(FMLConstructModEvent)` adds every resource loader to `Minecraft.getInstance().getResourceManager()` with `registerReloadListener`. You do not register anything yourself.
- Look a model up with `BBModelLoader.MODELS.get(new ResourceLocation("skyforce", "f16"))`. It returns `null` if the file is missing or failed to parse; the error goes to the log as `"Couldn't parse data file {} from {}"`.
  - `VehicleEntityRenderer` checks for null and then draws nothing.
  - `WeaponRenderer.render` does not check. A missing weapon model causes an NPE in `BBModelRenderer.renderModel` (`model.root`), which crashes the client.

## 2. What IA parses from a `.bbmodel` (Blockbench JSON)

The format is Blockbench project JSON. It is read with Gson in `immersive_aircraft.resources.bbmodel.BBModel(JsonObject model, ResourceLocation identifier)`. Fields not listed below are ignored: `name`, `model_identifier`, `visible_box`, `variable_placeholders`, `timeline_setups`, texture `path`/`relative_path`/`source`/`folder`/`namespace`, and so on. "Req" means a missing field throws an NPE or parse error, and the whole model is dropped.

### Top level

| Field | Req | Parsed as |
|---|---|---|
| `meta.format_version` | yes | string (not used otherwise) |
| `meta.model_format` | yes | string. `"free"` means UVs are divided by each texture's `uv_width`/`uv_height`. Any other value means UVs are divided by `resolution.width/height`. |
| `meta.box_uv` | yes | boolean (parsed, not used) |
| `resolution.width/height` | yes | float, used only when `model_format != "free"` |
| `textures[]` | yes (array, can be empty) | see Textures below |
| `elements[]` | yes | `type` must be `"cube"` or `"mesh"`. Any other type is skipped with a warning. |
| `outliner[]` | yes | Each entry is a string (UUID of a loose element, placed at root) or a group object (`BBBone`). |
| `animations[]` | no | Only `animations.get(0)` is ever used. |

### Common object fields (`BBObject(JsonObject)`, used by cubes, meshes and groups)

- `uuid` (req, string) and `name` (req, string).
- `origin` (optional `[x,y,z]` in Blockbench pixels; divided by 16; default 0).
- `rotation` (optional `[x,y,z]` in degrees; converted to radians; default 0). Applied as `Quaternionf.rotationZYX(z, y, x)` (`Utils.fromXYZ`), the same Euler order Blockbench uses.
- `color` (int, unused for rendering) and `export` (bool, unused).
- `visibility` (bool). It defaults to false when missing (`Utils.getBooleanElement`). For groups it controls rendering, see below.

### Groups (`BBBone extends BBObject`)

- `children` (req array) holds element UUID strings and/or nested group objects.
- `rotation_global` is parsed into `globalRotation` and never used.
- A group renders its children only if `"visibility": true`. If the field is missing, the group and everything under it is invisible. The converter must always write `"visibility": true` on groups. On cubes and meshes the flag is ignored: elements always render.
- Name lookups behave differently by depth (verified in the load test):
  - `model.objects` / `model.objectsByName` hold all elements plus top-level groups only. Nested groups are not registered.
  - `ModelPartRenderHandler` hooks (section 4) match by name at any depth during the tree walk.

### Cubes (`BBCube`)

- `from`, `to` (req, pixels, absolute model coordinates).
- `inflate` is read with `getIntElement`, so a fractional inflate such as 0.5 is truncated to 0.
- `faces` must contain all six keys `north`, `east`, `south`, `west`, `up`, `down`. A missing key causes an NPE.
- Per face:
  - `"texture": null` drops the face.
  - A missing `texture` key means texture index 0.
  - Otherwise `texture` is the integer index into `textures[]`, and `uv: [u1,v1,u2,v2]` (pixels) is required.
- Face `rotation` is effectively ignored: the `roll()` code rotates arrays that are never used. Do not use UV rotation on cube faces; bake it into the UV rectangle.
- Faces with zero area are removed. A flat cube (volume < 0.01) with more than one face renders with back-face culling (`entityCutout`). All other cubes are not culled.
- Vertices are stored relative to `origin`. The renderer translates by `origin` and then rotates, so `origin` is the pivot.

### Meshes (`BBMesh`) — use this for the Blender export

- `vertices`: `{ "<anyKey>": [x,y,z], ... }` in pixels, relative to the mesh's own `origin`. The renderer applies translate(origin), then rotation, then the vertices.
- `faces`: `{ "<anyKey>": { "vertices": [k0,k1,k2,k3], "uv": { "<vertexKey>": [u,v], ... }, "texture": <int index> | null } }`.
  - Quads only. A face whose `vertices` list does not have exactly 4 entries is dropped with the warning `"Non-quad face found in model: {}!"`.
  - The list may repeat a key. To emit a triangle, write `[a,b,c,c]` (first three distinct). I tested this and it parses.
  - Vertices are used in the order given; they are not re-sorted. Emit them in perimeter order (Blender loop order). Otherwise the quad renders as a bow-tie.
  - Normal = normalize((p1-p0) × (p2-p0)) from the first three vertices. It is one flat normal per face, so there is no smooth shading. Counter-clockwise order seen from outside gives an outward normal.
  - Meshes render with no culling (`entityCutoutNoCull`), so winding affects lighting only.
  - UVs are per vertex, keyed by vertex key, in pixels. They are divided as described for `meta.model_format`.

### Textures (`BBTexture(JsonObject, ResourceLocation modelId)`)

- `uuid`, `id`, `name` are required strings. `width`, `height`, `uv_width`, `uv_height` are optional ints (default 16).
- Location:
  ```java
  if (name.contains(":")) location = new ResourceLocation(name);                                   // full path, e.g. "immersive_aircraft:textures/entity/biplane.png"
  else location = new ResourceLocation(modelId.getNamespace(), "textures/entity/" + name);         // e.g. skyforce:textures/entity/f16.png
  ```
- The embedded base64 `source` is ignored. Ship a real PNG at `assets/skyforce/textures/entity/<name>`. `name` includes `.png` and may contain subfolders, e.g. `jets/f16.png`.
- A face `texture` index past the end of the list resolves to `BBTexture.MISSING` (`minecraft:missing`).
- Each distinct texture is a separate render batch.

### Animations (`BBAnimation`, `BBAnimator`, `BBKeyframe`)

- Animation fields:
  - `uuid`, `name`, `loop` (string, not used for behaviour), `length` (float s), `snapping` (int fps) — all required.
  - `animators` (optional), keyed by object UUID. This works for any object, including nested groups and elements.
- Animator: `keyframes[]` (required). Each keyframe has:
  - `channel`: `"position"`, `"rotation"` or `"scale"`.
  - `time` (float).
  - `data_points[0].x/y/z`: strings or numbers. Each is a mXparser expression, not Molang. `variable.` is rewritten to `variable_`.
  - Interpolation is always linear; bezier and step fields are ignored.
- Units: position is in pixels (/16), rotation in degrees, scale is a factor.
- An expression that fails `checkSyntax()` evaluates to NaN, and the part disappears. Examples: an unknown variable, Molang `math.sin`, or IA's own `"(1-turret_cooldown)*2"`, which is missing the `variable.` prefix. mXparser functions such as `sin(x)` take radians.
- IA's convention: `length: 0`, a single keyframe at `time: 0` whose expression reads live variables. With `length > 0`, the clip loops on `time = (gameTime % 24000 + partialTick) / 20` seconds.
- Built-in variables (`BBAnimationVariables` static block; the jar is identical). Use them as `variable.<name>`:

| Variable | Set by | Meaning |
|---|---|---|
| `time` | `VehicleEntityRenderer.renderLocal` | seconds, as above |
| `engine_rotation` | `EngineVehicle.setAnimationVariables(float tickDelta)` | accumulated propeller angle, `(prev + getPropellerSpeed()) % 1000`. IA multiplies it by 40–150 for degrees. |
| `pressing_interpolated_x` | `VehicleEntity.setAnimationVariables` | +1 = left key, -1 = right key (smoothed) |
| `pressing_interpolated_y` | same | +1 = up, -1 = down |
| `pressing_interpolated_z` | same | +1 = forward/push, -1 = backward/pull |
| `velocity_x/y/z` | same | `getSpeedVector()` |
| `yaw`, `pitch`, `roll` | `RotaryCannon` / `Telescope.setAnimationVariables(T entity, float time)` | weapon aim in degrees (weapon models only) |
| `turret_yaw`, `turret_pitch`, `turret_cooldown`, `balloon_pitch`, `balloon_roll`, `chest` | `WarshipEntity` only | — |

  The `pressing_*` values update only when `isControlledByLocalInstance()`. Other players see control surfaces at neutral.

- Custom variables: call `BBAnimationVariables.register(String name)`, then `BBAnimationVariables.set(String name, float value)`.
  - `set` on a name that was never registered throws an NPE (`REGISTRY.get(name)` is null).
  - Expressions bind the `Argument` objects when the model is parsed. Register before the first resource reload, for example in the mod constructor; otherwise those expressions are NaN until the next F3+T.
  - `REGISTRY` is a plain `HashMap`.
  - Recommendation: drive addon-specific parts (gear, flaps, canopy, turret, tracks) from Java `AnimationConsumer`s (section 4). Use bbmodel expressions only for IA's own variables.

## 3. Render pipeline per frame (exact order)

`VehicleEntityRenderer.render(T entity, float yaw, float tickDelta, PoseStack matrixStack, MultiBufferSource vertexConsumerProvider, int light)`:

1. `pushPose`, then `YP.rotationDegrees(-yaw)`, `XP(entity.getViewXRot(tickDelta))`, `ZP(entity.getRoll(tickDelta))`.
2. `renderLocal(...)`:
   - `AircraftEntityRenderer` first adds the wind wobble (only when not on the ground).
   - Damage wobble.
   - `BBAnimationVariables.set("time", ...)` and `entity.setAnimationVariables(tickDelta)`.
   - Health tint: `r = health*0.6+0.4`, `g = b = health*0.4+0.6` (health is 0..1). Then `BBModelRenderer.renderModel(model, ..., getModel(entity), r, g, b, 1)`.
   - `InventoryVehicleRenderer` then renders weapons.
   - `AircraftEntityRenderer` then renders trails.
3. `popPose`, then `super.render` (name tag).

Model axes:
- 1 Blockbench pixel = 1/16 block.
- Model (0,0,0) = entity position (bottom centre of the bounding box).
- +Y is up.
- +Z is forward (the nose). The biplane propeller sits at z=+32 and the rudder at z=-41.5.
- +X is the pilot's left. Facing south (+Z), east (+X) is on your left.

From a Blender model with the nose at -Y and up at +Z, map each vertex as `bb = (x, z, -y) * 16`. That is a proper rotation (determinant +1), so Blender's loop winding stays valid.

`BBModelRenderer.renderObject(model, object, pose, source, light, time, entity, handler, r, g, b, a)` for each object, recursively:

```
push
translate(origin)
if animations[0] has an animator for object.uuid: translate(pos/16); mulPose(fromXYZ(rot°→rad)); scale(s)
mulPose(fromXYZ(object.rotation))
if object is a BBBone and handler != null: handler.animate(bone.name, entity, pose, time)   // your AnimationConsumer runs at the pivot
if object is a BBBone: translate(-origin)
if handler == null || !handler.render(object.name, model, object, source, entity, pose, light, time, handler):
    renderObjectInner(...)   // cubes and meshes: renderFaces; groups: visibility/LOD check, then recurse into children
pop
```

- LOD names: a group named `lod0` renders only when `entity.isWithinParticleRange()` (camera within 32 blocks, distSq < 1024). A group named `lod1` renders only beyond that.
- Render type: `BBModelRenderer.DEFAULT_VERTEX_CONSUMER_PROVIDER` returns `RenderType.entityCutout(tex)` for culled flat cubes, otherwise `RenderType.entityCutoutNoCull(tex)`. There is no translucency by default; alpha is cut out.
- Cost: every quad is pushed to the buffer each frame, and every animated channel re-evaluates its mXparser expression each frame. For scale, IA's largest model (warship) has 1,363 faces.

## 4. How a renderer defines and animates parts

API (signatures copied from source; they match `javap` of the jar):

```java
// immersive_aircraft.client.render.entity.renderer.utils.ModelPartRenderHandler<T extends Entity>
public ModelPartRenderHandler<T> add(String id, ModelPartRenderer.AnimationConsumer<T> animationConsumer)
public ModelPartRenderHandler<T> add(String id, ModelPartRenderer.RenderConsumer<T> renderConsumer)
public ModelPartRenderHandler<T> add(String id, ModelPartRenderer.AnimationConsumer<T> animationConsumer, ModelPartRenderer.RenderConsumer<T> renderConsumer)
public Map<String, ModelPartRenderer<T>> getObjects()
public void animate(String name, T entity, PoseStack matrixStack, float time)          // calls consumer.run(entity, 0, time, matrixStack)
public boolean render(String name, BBModel model, BBObject object, MultiBufferSource vertexConsumerProvider, T entity, PoseStack matrixStack, int light, float time, ModelPartRenderHandler<T> modelPartRenderer)
public ModelPartRenderHandler<T> vertexConsumerProvider(BBModelRenderer.VertexConsumerProvider vertexConsumerProvider)
public BBModelRenderer.VertexConsumerProvider getVertexConsumerProvider()

// immersive_aircraft.client.render.entity.renderer.utils.ModelPartRenderer<T extends Entity> (record: id, animationConsumer, renderConsumer)
interface AnimationConsumer<T> { void run(T entity, float yaw, float time, PoseStack matrixStack); }   // yaw is always 0; time is in seconds, not tickDelta
interface RenderConsumer<T extends Entity> { void run(BBModel model, BBObject object, MultiBufferSource vertexConsumerProvider, T entity, PoseStack matrixStack, int light, float time, ModelPartRenderHandler<T> modelPartRenderer); }

// immersive_aircraft.client.render.entity.renderer.utils.BBModelRenderer (all static)
<T extends VehicleEntity> void renderModel(BBModel model, PoseStack matrixStack, MultiBufferSource vertexConsumerProvider, int light, float time, T entity, ModelPartRenderHandler<T> modelPartRenderer, float red, float green, float blue, float alpha)
<T extends VehicleEntity> void renderObject(BBModel model, BBObject object, PoseStack matrixStack, MultiBufferSource vertexConsumerProvider, int light, float time, T entity, ModelPartRenderHandler<T> modelPartRenderer, float red, float green, float blue, float alpha)
<T extends VehicleEntity> void renderObjectInner(BBModel model, BBObject object, PoseStack matrixStack, MultiBufferSource vertexConsumerProvider, int light, float time, T entity, ModelPartRenderHandler<T> modelPartRenderer, float red, float green, float blue, float alpha)
void renderFaces(BBFaceContainer cube, PoseStack matrixStack, MultiBufferSource source, int light, float red, float green, float blue, float alpha, BBModelRenderer.VertexConsumerProvider provider)
void renderBanner(BBFaceContainer cube, PoseStack matrixStack, MultiBufferSource vertexConsumers, int light, boolean isBanner, List<Pair<Holder<BannerPattern>, DyeColor>> patterns)
void renderSailObject(BBMesh cube, PoseStack matrixStack, MultiBufferSource vertexConsumerProvider, int light, float time, float red, float green, float blue, float alpha)
void renderSailObject(BBMesh cube, PoseStack matrixStack, MultiBufferSource vertexConsumerProvider, int light, float time, float red, float green, float blue, float alpha, float distanceScale, float baseScale)
interface VertexConsumerProvider { VertexConsumer getBuffer(MultiBufferSource source, BBFaceContainer container, BBFace face); }
```

Rules:

- `add(name, AnimationConsumer)` runs for groups only. It runs after the bbmodel animation and the object rotation, with the pose at the group's `origin`. Calling `pose.mulPose(Axis.XP.rotationDegrees(a))` rotates the group about its pivot. You need `tickDelta`? Stash it in a field in your `renderLocal` override before calling `super`.
- `add(name, RenderConsumer)` runs for any object name at any depth, groups or elements. It replaces that object's default rendering, including the subtree for a group. The transforms are already applied.
  - To still draw the part, call `BBModelRenderer.renderObjectInner(...)`.
  - To draw a different object, call `renderOptionalObject(name, ...)`. That uses `objectsByName`, which holds elements and top-level groups only.
- Mutually exclusive parts (quadrocopter pattern): the group `engine` has a RenderConsumer that draws `"engine_" + (tickCount % 2)` with `renderOptionalObject`. Use the same pattern for afterburner on/off or gear up/down meshes.
- Built-in helpers you can pass as method references (see `AirshipEntityRenderer`):
  - `this::renderBanners`: RenderConsumer shape. Draws banner items from the BANNER slots onto elements named `banner_0`, `banner_1`, ... Those must be cube or mesh elements; only the origin is translated.
  - `renderSails(object, source, entity, pose, light, time)`: a waving mesh, tinted by the DYE slot.
  - `renderDyed(model, object, source, entity, pose, light, time, highlight, hideWhenUndyed)` and `renderUndyed(...)`. See section 6.
- Custom render types are set per handler, e.g. a translucent canopy:
  `.vertexConsumerProvider((src, c, f) -> c.getName().startsWith("glass") ? src.getBuffer(RenderType.entityTranslucent(f.texture.location)) : BBModelRenderer.DEFAULT_VERTEX_CONSUMER_PROVIDER.getBuffer(src, c, f))`.
  Subtrees drawn through `renderDyed`, `renderUndyed` or `renderOptionalObject` pass a null handler, so they use the default provider.
- Emissive parts (afterburner flame): in a RenderConsumer, call `renderObjectInner` or `renderFaces` with `LightTexture.FULL_BRIGHT` as the light value.
- UV scroll (tank tracks) is not supported. Write a RenderConsumer that copies `renderFaces` with a UV offset. Entity textures here are not atlas sprites, so `.mcmeta` animation does not apply.

How IA's own vehicles map onto this (all control surfaces are bbmodel expressions, not Java):

| Renderer | Handler entries | Animated groups (bbmodel animator) |
|---|---|---|
| `BiplaneEntityRenderer` | `"banners"` → `renderBanners` | `propeller` z=`engine_rotation*100`, `rudder` y=`-pressing_interpolated_x*18`, `elevator` x=`-pressing_interpolated_z*15` |
| `QuadrocopterEntityRenderer` | `"engine"` → anim (random shake) + render (`engine_0`/`engine_1`) | `propellor_0..3` y=`±engine_rotation*150` |
| `GyrodyneEntityRenderer` | `"wings"` → anim (cosNoise wobble) | `propeller`, `controller`, `controller_2` |
| `AirshipEntityRenderer` | `banners`, `colored`→`renderDyed(...,false,true)`, `uncolored`→`renderUndyed`, `flag`/`flag_small`/`flag_front`→`renderSails` | `propeller`, `controller` |
| `WarshipEntityRenderer` (extends `AirshipEntityRenderer`) | `*_balloon_colored/uncolored`, sail flags, `net`→`renderSailObject` | turret, balloon and propeller groups |
| `BambooHopperEntityRenderer` | none | propellers, rudders, flap |
| `CargoAirshipEntityRenderer` | inherits Airship | propellers, controller |

## 5. Renderer class hierarchy (pick a base)

```java
public abstract class VehicleEntityRenderer<T extends VehicleEntity> extends EntityRenderer<T>
    public VehicleEntityRenderer(EntityRendererProvider.Context context)
    protected abstract ModelPartRenderHandler<T> getModel(T entity);
    protected abstract ResourceLocation getModelId();
    public void render(T entity, float yaw, float tickDelta, PoseStack matrixStack, MultiBufferSource vertexConsumerProvider, int light)
    public void renderLocal(T entity, float yaw, float tickDelta, PoseStack matrixStack, PoseStack.Pose peek, MultiBufferSource vertexConsumerProvider, int light)
    public void renderOptionalObject(String name, BBModel model, MultiBufferSource vertexConsumerProvider, T entity, PoseStack matrixStack, int light, float time)
    public void renderOptionalObject(String name, BBModel model, MultiBufferSource vertexConsumerProvider, T entity, PoseStack matrixStack, int light, float time, float red, float green, float blue, float alpha)
    public boolean shouldRender(T entity, Frustum frustum, double x, double y, double z)
    protected double getCullingBoundingBoxInflation()      // default 1.0; warship uses 5.0
    public ResourceLocation getTextureLocation(T aircraft) // returns "minecraft:invalid", not used

public abstract class DyeableVehicleEntityRenderer<T extends DyeableVehicleEntity> extends VehicleEntityRenderer<T>   // renderDyed / renderUndyed
public abstract class InventoryVehicleRenderer<T extends InventoryVehicleEntity> extends DyeableVehicleEntityRenderer<T> // + weapons, renderBanners, renderSails
public abstract class AircraftEntityRenderer<T extends AircraftEntity> extends InventoryVehicleRenderer<T>                // + wind wobble, trails
    protected abstract ModelPartRenderHandler<T> getModel(AircraftEntity entity);   // NOTE: parameter is AircraftEntity, not T
```

- Jets: extend `AircraftEntityRenderer<T>` and override `getModel(AircraftEntity)`.
- Ground vehicles (tank, car, AA, artillery) whose entity extends `EngineVehicle`/`InventoryVehicleEntity` but not `AircraftEntity`: extend `InventoryVehicleRenderer<T>` and override `getModel(T)`. That skips wind wobble and trails but keeps weapons and dye.
- Set `this.shadowRadius` in the constructor.

Minimal jet renderer (not compiled; every IA call is a real signature from above):

```java
public class F16Renderer<T extends F16Entity> extends AircraftEntityRenderer<T> {
    private static final ResourceLocation ID = new ResourceLocation("skyforce", "f16"); // assets/skyforce/objects/f16.bbmodel
    private final ModelPartRenderHandler<T> model = new ModelPartRenderHandler<T>()
            .add("gear", (entity, yaw, time, pose) -> pose.mulPose(Axis.XP.rotationDegrees(entity.getGearAngle()))) // your entity method
            .add("afterburner", (m, obj, src, entity, pose, light, time, h) -> {
                if (entity.isAfterburnerOn()) BBModelRenderer.renderObjectInner(m, obj, pose, src, LightTexture.FULL_BRIGHT, time, entity, null, 1f, 1f, 1f, 1f);
            });

    public F16Renderer(EntityRendererProvider.Context ctx) { super(ctx); this.shadowRadius = 1.5f; }
    @Override protected ResourceLocation getModelId() { return ID; }
    @Override protected ModelPartRenderHandler<T> getModel(AircraftEntity entity) { return model; }
    @Override protected double getCullingBoundingBoxInflation() { return 4.0; }
}
```

Projectiles (missiles, bombs, flares) are not `VehicleEntity`s, and `renderModel`/`renderObject` are bounded `<T extends VehicleEntity>`. Two options:
- Call `BBModelRenderer.renderFaces(...)` on each `BBFaceContainer` in `model.objects.values()`. It needs no entity.
- Call `BBModelRenderer.<VehicleEntity>renderModel(model, pose, src, light, time, null, null, 1, 1, 1, 1)`. Per the source, the entity is only dereferenced for `lod0`/`lod1` groups. Untested.

Weapons mounted on vehicles:
- Register `WeaponRendererRegistry.register(ResourceLocation id, WeaponRenderer<? extends Weapon> renderer)`. The key is the weapon item's registry ID. Example: `register(new ResourceLocation("skyforce","missile_pod"), new SimpleWeaponRenderer(new ResourceLocation("skyforce","missile_pod")))`.
- `WeaponRenderer.render` applies `weapon.getMount().transform()`, calls `weapon.setAnimationVariables(entity, time)`, then renders with a null handler, so only bbmodel expressions animate it.
- If no renderer is registered, nothing draws.
- Mount-blocking weapons are hidden in first person for the rider.

## 6. Dye colours and `default_item_colors.json`

- Entity: `DyeableVehicleEntity`. All `InventoryVehicleEntity`s are dyeable.
  - `getDyeColor()` is -1 when undyed. It is synced and read from the item's `display.color` when the vehicle is placed.
  - `getDefaultDyeColor()` returns `0xFFFFFF`; override it.
  - `getBodyColor()` is the dye with brightness clamped to 0.18–0.95.
  - `getHighlightColor()` is the body colour with saturation ×0.883 and brightness ×1.115.
- Renderer:
  - `renderDyed(..., highlight, hideWhenUndyed)` draws the subtree tinted by body or highlight colour. It returns early if undyed and `hideWhenUndyed`.
  - `renderUndyed` draws the subtree untinted, only when undyed.
  - Both bypass the health tint.
- IA pattern: a group `colored` uses a grayscale texture (`airship_color.png`, the second entry in `textures[]`) and is tinted. A group `uncolored` holds the same geometry with a normal texture and shows only when undyed.
- Item: `immersive_aircraft.item.DyeableAircraftItem extends AircraftItem implements DyeableLeatherItem`. With it the vanilla armor-dye crafting recipe works, and cauldrons wash the colour off.
- Item tint: `ItemColors.getDyeColor(int defaultColor)` returns an `ItemColor` that tints layer 0 only (custom colour, or the default).
  - IA registers its own items from `ItemColors.ITEM_COLOR_PROVIDERS` (a mutable static `HashMap<Supplier<Item>, ItemColor>`) in `ClientForge.initItemColors(RegisterColorHandlersEvent.Item)`.
  - For skyforce, register in your own subscriber instead of mutating IA's map (handler order between mods is not guaranteed): `event.register(ItemColors.getDyeColor(0xA0A8B0), SkyforceItems.F16.get())`.
- `assets/immersive_aircraft/default_item_colors.json` (`{"immersive_aircraft:airship": 15517836, ...}`; 15517836 = 0xECC88C) is not referenced by any class in the jar (I searched all 200 classes) or in the source. It is dead data; do not rely on it. The live default is hard-coded in `ItemColors`.

## 7. Vehicle item model and texture

IA uses plain `item/generated` sprites; there is no 3D item renderer for vehicles.
- `assets/<ns>/models/item/<item_id>.json`
- `assets/<ns>/textures/item/<item_id>.png`

```json
// non-dyeable (biplane.json)
{ "parent": "item/generated", "textures": { "layer0": "immersive_aircraft:item/biplane" } }
// dyeable (airship.json): layer0 = grayscale mask tinted by ItemColor, layer1 = untinted overlay
{ "parent": "item/generated", "textures": { "layer0": "immersive_aircraft:item/airship_color", "layer1": "immersive_aircraft:item/airship" } }
```

For skyforce: `assets/skyforce/models/item/f16.json` with `"layer0": "skyforce:item/f16"` and `assets/skyforce/textures/item/f16.png`. A 3D item would need your own `IClientItemExtensions`/BEWLR; IA provides none.

## 8. Forge client registration

IA (`Renderer.bootstrap()` from `ClientForge.setup(FMLClientSetupEvent)`) calls `Registration.register(EntityType<T>, EntityRendererProvider<T>)`, which calls `EntityRenderers.register(type, constructor)`. For the addon, use the standard Forge event (signature verified in forge-1.20.1-47.3.0):

```java
@Mod.EventBusSubscriber(modid = "skyforce", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class SkyforceClient {
    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        // public <T extends Entity> void registerEntityRenderer(EntityType<? extends T>, EntityRendererProvider<T>)
        e.registerEntityRenderer(SkyforceEntities.F16.get(), F16Renderer::new);
    }
    @SubscribeEvent
    public static void itemColors(RegisterColorHandlersEvent.Item e) {
        // public void register(ItemColor, ItemLike...)
        e.register(ItemColors.getDyeColor(0xA0A8B0), SkyforceItems.F16.get());
    }
    @SubscribeEvent
    public static void setup(FMLClientSetupEvent e) {
        e.enqueueWork(() -> WeaponRendererRegistry.register(new ResourceLocation("skyforce", "missile_pod"),
                new SimpleWeaponRenderer(new ResourceLocation("skyforce", "missile_pod"))));
    }
}
```

Custom bbmodel variables, if you use them at all: call `BBAnimationVariables.register("skyforce_gear")` in the mod constructor, client side. It must run before the first resource reload (see section 2).

## 9. Checklist for the Blender to bbmodel converter

1. Write `meta {format_version:"4.9", model_format:"free", box_uv:false}` and `resolution {width:W, height:H}`.
2. Write one `textures[]` entry per material: `uuid`, `id` (string index), `name:"<file>.png"`, `width=uv_width=W`, `height=uv_height=H`. Optionally add `source` (base64) so Blockbench can show it; IA ignores it.
3. Export all geometry as `type:"mesh"` elements.
   - Positions: `bb = (x, z, -y) * 16` (Blender nose -Y, up +Z), minus the element's `origin`.
   - Quads stay in Blender loop order; triangles become `[a,b,c,c]`; n-gons must be split first.
   - UV: `u_px = u*W`, `v_px = (1-v)*H` (Blender's V axis points up; Blockbench's points down).
   - `"texture": <index>`.
4. Every element needs a unique `uuid` and a `name`. Every Blender object or bone that moves becomes an `outliner` group with `name` (the Java lookup key), `uuid`, `origin` (pivot, in bb pixels), optional `rotation` (degrees, ZYX), `"visibility": true` and `children`.
5. Put names that Java must find with `renderOptionalObject` (mutually exclusive variants, `banner_N`) either on elements or on top-level groups. Hook names (`add(...)`) can sit at any depth. Keep names unique; `objectsByName` keeps the last one.
6. Optional: `lod0` and `lod1` groups for near and far geometry.
7. Optional: `animations[0]` with `length:0` and single t=0 keyframes using `variable.engine_rotation` / `variable.pressing_interpolated_*`, for propellers, rudders and elevators.
8. Expect flat shading (one normal per quad), cutout alpha only, no face-UV rotation and integer `inflate`.
9. Ship the PNGs to `assets/skyforce/textures/entity/` and the `.bbmodel` to `assets/skyforce/objects/`.

## 10. Minimal valid `.bbmodel` (verified to load)

This was trimmed from IA's own files (biplane/quadrocopter structure) and loaded through IA 1.5.0's `BBModel` (section 11). Result: `root=4 objects=7 faces=14 tex=skyforce:textures/entity/test_jet.png`. Animation sample with `engine_rotation=0.25`, `pressing_interpolated_z=1`: propeller z=25°, elevator x=-15°.

It shows:
- a loose mesh with a quad and a triangle written as a degenerate quad;
- a cube under a pivot group;
- an animated mesh group;
- a nested group (reachable by hooks, not by `objectsByName`);
- a cube face dropped with `"texture": null`.

```json
{
  "meta": { "format_version": "4.9", "model_format": "free", "box_uv": false },
  "name": "test_jet",
  "resolution": { "width": 64, "height": 64 },
  "textures": [
    { "uuid": "6f1f7a2e-0000-4000-8000-000000000001", "id": "0", "name": "test_jet.png",
      "width": 64, "height": 64, "uv_width": 64, "uv_height": 64 }
  ],
  "elements": [
    { "type": "mesh", "uuid": "6f1f7a2e-0000-4000-8000-0000000000a1", "name": "fuselage",
      "origin": [0, 0, 0], "rotation": [0, 0, 0],
      "vertices": { "v0": [-4, 4, -24], "v1": [4, 4, -24], "v2": [4, 4, 24], "v3": [-4, 4, 24], "v4": [0, 12, 20] },
      "faces": {
        "f0": { "vertices": ["v3", "v2", "v1", "v0"],
                "uv": { "v0": [0, 0], "v1": [8, 0], "v2": [8, 48], "v3": [0, 48] }, "texture": 0 },
        "f1_tri_as_quad": { "vertices": ["v3", "v4", "v2", "v2"],
                "uv": { "v2": [16, 8], "v3": [8, 8], "v4": [12, 0] }, "texture": 0 }
      } },
    { "type": "cube", "uuid": "6f1f7a2e-0000-4000-8000-0000000000a2", "name": "blade",
      "from": [-8, 9.5, 31.5], "to": [8, 10.5, 32], "origin": [0, 10, 32], "rotation": [0, 0, 0],
      "faces": {
        "north": { "uv": [0, 50, 16, 51], "texture": 0 }, "east": { "uv": [0, 50, 1, 51], "texture": 0 },
        "south": { "uv": [0, 52, 16, 53], "texture": 0 }, "west": { "uv": [0, 50, 1, 51], "texture": 0 },
        "up":    { "uv": [0, 54, 16, 55], "texture": 0 }, "down": { "uv": [0, 56, 16, 57], "texture": 0 }
      } },
    { "type": "mesh", "uuid": "6f1f7a2e-0000-4000-8000-0000000000a3", "name": "elevator_surface",
      "origin": [0, 6, -22], "rotation": [0, 0, 0],
      "vertices": { "e0": [-12, 0, 2], "e1": [12, 0, 2], "e2": [12, 0, -4], "e3": [-12, 0, -4] },
      "faces": { "top": { "vertices": ["e0", "e1", "e2", "e3"],
                 "uv": { "e0": [20, 0], "e1": [44, 0], "e2": [44, 6], "e3": [20, 6] }, "texture": 0 } } },
    { "type": "cube", "uuid": "6f1f7a2e-0000-4000-8000-0000000000a4", "name": "strut",
      "from": [-0.5, 0, 9.5], "to": [0.5, 4, 10.5], "origin": [0, 4, 10],
      "faces": {
        "north": { "uv": [48, 0, 49, 4], "texture": 0 }, "east": { "uv": [48, 0, 49, 4], "texture": 0 },
        "south": { "uv": [48, 0, 49, 4], "texture": 0 }, "west": { "uv": [48, 0, 49, 4], "texture": 0 },
        "up":    { "uv": [48, 0, 49, 1], "texture": null }, "down": { "uv": [48, 0, 49, 1], "texture": 0 }
      } }
  ],
  "outliner": [
    "6f1f7a2e-0000-4000-8000-0000000000a1",
    { "name": "propeller", "uuid": "6f1f7a2e-0000-4000-8000-0000000000b1", "origin": [0, 10, 32],
      "rotation": [0, 0, 0], "visibility": true, "children": ["6f1f7a2e-0000-4000-8000-0000000000a2"] },
    { "name": "elevator", "uuid": "6f1f7a2e-0000-4000-8000-0000000000b2", "origin": [0, 6, -22],
      "visibility": true, "children": ["6f1f7a2e-0000-4000-8000-0000000000a3"] },
    { "name": "gear", "uuid": "6f1f7a2e-0000-4000-8000-0000000000b3", "origin": [0, 4, 10], "visibility": true,
      "children": [
        { "name": "gear_strut", "uuid": "6f1f7a2e-0000-4000-8000-0000000000b4", "origin": [0, 4, 10],
          "visibility": true, "children": ["6f1f7a2e-0000-4000-8000-0000000000a4"] }
      ] }
  ],
  "animations": [
    { "uuid": "6f1f7a2e-0000-4000-8000-0000000000c1", "name": "animation", "loop": "loop", "length": 0, "snapping": 24,
      "animators": {
        "6f1f7a2e-0000-4000-8000-0000000000b1": { "name": "propeller", "type": "bone", "keyframes": [
          { "channel": "rotation", "time": 0, "data_points": [ { "x": "0", "y": "0", "z": "variable.engine_rotation * 100" } ] } ] },
        "6f1f7a2e-0000-4000-8000-0000000000b2": { "name": "elevator", "type": "bone", "keyframes": [
          { "channel": "rotation", "time": 0, "data_points": [ { "x": "-variable.pressing_interpolated_z * 15", "y": "0", "z": "0" } ] } ] }
      } }
  ]
}
```

Notes on the skeleton:
- The `name`, `animators.*.name/type` fields are ignored by IA. They are kept so Blockbench can open the file.
- Blockbench itself will likely want a `source` on textures to display them.
- Untested: whether Blockbench accepts the duplicated vertex key in `f1_tri_as_quad`. If you need round-tripping through Blockbench, emit real quads only.

## 11. Load-test harness (to validate converter output)

Location: `C:\Users\Sayan\AppData\Local\Temp\claude\89d6f6adfb8dfaf7\91ce9c38-0051-4ae7-b2fa-a419cb071c1d\scratchpad\bbtest\` (`src/LoadTest.java`, `skeleton.bbmodel`, `stub/.../ResourceLocation.java`).

- It builds `new BBModel(json, new ResourceLocation("skyforce","test"))` from `ia.jar` for each file given.
- It prints root, object and face counts, the texture location and the animator samples, and flags NaN (bad expressions).
- Classpath: `out` (a test-only `ResourceLocation` stub with SRG getters `m_135827_`/`m_135815_`), `ia.jar`, the nested `MathParser.org-mXparser-5.2.1.jar`, gson 2.10.1, joml 1.10.5, log4j 2.19.
- Results:
  - `skeleton.bbmodel`: root=4 objects=7 faces=14, propeller 25°, elevator -15°.
  - `biplane`: faces=101.
  - `quadrocopter`: faces=98.
  - `warship`: faces=1363.
  - `rotary_cannon` and `airship` also load.
- It does not cover in-game rendering (texture binding, LOD, render types). That still needs an in-game check.
