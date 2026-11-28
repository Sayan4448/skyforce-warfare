package com.craftostudio.skyforce.weapon.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.registry.SkyEntities;
import com.craftostudio.skyforce.registry.SkyItems;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import immersive_aircraft.WeaponRendererRegistry;
import immersive_aircraft.client.render.entity.renderer.bullet.BulletEntityRenderer;
import immersive_aircraft.client.render.entity.weaponRenderer.SimpleWeaponRenderer;
import immersive_aircraft.entity.VehicleEntity;
import immersive_aircraft.entity.weapon.Weapon;
import immersive_aircraft.resources.BBModelLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.registries.RegistryObject;
import net.minecraft.world.item.Item;
import org.lwjgl.glfw.GLFW;

/** Client registration of the weapon module: weapon models, projectile renderers, keys and HUD. */
@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class WeaponClientSetup {
    public static final String CATEGORY = "key.categories.skyforce";
    // Z: free in vanilla and IA (X is vanilla's creative "load hotbar" activator). Shown as W on AZERTY.
    public static final KeyMapping NEXT_WEAPON = new KeyMapping("key.skyforce.next_weapon", KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_Z, CATEGORY);
    public static final KeyMapping FLARES = new KeyMapping("key.skyforce.flares", KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_G, CATEGORY);

    @SubscribeEvent
    public static void clientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            weaponModel(SkyItems.JET_GUN);
            weaponModel(SkyItems.MISSILE_POD);
            weaponModel(SkyItems.BOMB_RACK);
            weaponModel(SkyItems.FLARE_LAUNCHER);
        });
    }

    /** Model id = item id (assets/skyforce/objects/<item id>.bbmodel). */
    private static void weaponModel(RegistryObject<Item> item) {
        WeaponRendererRegistry.register(item.getId(), new SafeWeaponRenderer(item.getId()));
    }

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(SkyEntities.MISSILE.get(), ctx -> new BBProjectileRenderer<>(ctx,
                new ResourceLocation(SkyForce.MOD_ID, "missile_projectile"), (e, pt) -> e.flight.get(pt), 25.0f));
        event.registerEntityRenderer(SkyEntities.BOMB.get(), ctx -> new BBProjectileRenderer<>(ctx,
                new ResourceLocation(SkyForce.MOD_ID, "bomb_projectile"), (e, pt) -> e.flight.get(pt), 0.0f));
        event.registerEntityRenderer(SkyEntities.FLARE.get(), NoopRenderer::new); // particles only
        event.registerEntityRenderer(SkyEntities.JET_BULLET.get(), BulletEntityRenderer::new); // IA's tracer sprite
    }

    @SubscribeEvent
    public static void keys(RegisterKeyMappingsEvent event) {
        event.register(NEXT_WEAPON);
        event.register(FLARES);
    }

    @SubscribeEvent
    public static void overlays(RegisterGuiOverlaysEvent event) {
        event.registerAboveAll("weapons", WeaponHud::render);
    }

    /** SimpleWeaponRenderer that skips a missing model instead of crashing the client. */
    private static final class SafeWeaponRenderer extends SimpleWeaponRenderer {
        private final ResourceLocation id;

        SafeWeaponRenderer(ResourceLocation id) {
            super(id);
            this.id = id;
        }

        @Override
        public <T extends VehicleEntity> void render(T entity, Weapon weapon, PoseStack matrixStack, MultiBufferSource buffers, int light, float time) {
            if (BBModelLoader.MODELS.get(id) != null) super.render(entity, weapon, matrixStack, buffers, light, time);
        }
    }

    private WeaponClientSetup() {}
}
