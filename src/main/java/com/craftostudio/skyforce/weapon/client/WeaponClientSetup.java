package com.craftostudio.skyforce.weapon.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.registry.SkyEntities;
import com.craftostudio.skyforce.registry.SkyItems;
import com.craftostudio.skyforce.weapon.BeaconEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import immersive_aircraft.WeaponRendererRegistry;
import immersive_aircraft.client.render.entity.renderer.bullet.BulletEntityRenderer;
import immersive_aircraft.client.render.entity.weaponRenderer.SimpleWeaponRenderer;
import immersive_aircraft.entity.VehicleEntity;
import immersive_aircraft.entity.weapon.Weapon;
import immersive_aircraft.resources.BBModelLoader;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.registries.RegistryObject;

/**
 * Client registration of the weapon module: weapon models, projectile renderers and HUDs. Keys are the shared
 * {@link com.craftostudio.skyforce.client.SkyKeys} (V3: the module no longer registers its own).
 */
@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class WeaponClientSetup {
    @SubscribeEvent
    public static void clientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            weaponModel(SkyItems.JET_GUN);
            weaponModel(SkyItems.MISSILE_POD);
            weaponModel(SkyItems.BOMB_RACK);
            weaponModel(SkyItems.FLARE_LAUNCHER);
            weaponModel(SkyItems.ROCKET_POD);
            weaponModel(SkyItems.HEAVY_GUN);
            weaponModel(SkyItems.CLUSTER_BOMB_RACK);
            weaponModel(SkyItems.ORBITAL_BEACON_RACK);
        });
    }

    private static ResourceLocation model(String name) {
        return new ResourceLocation(SkyForce.MOD_ID, name);
    }

    /** Model id = item id (assets/skyforce/objects/<item id>.bbmodel). */
    private static void weaponModel(RegistryObject<Item> item) {
        WeaponRendererRegistry.register(item.getId(), new SafeWeaponRenderer(item.getId()));
    }

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        ResourceLocation missile = model("missile_projectile");
        event.registerEntityRenderer(SkyEntities.MISSILE.get(), ctx -> new BBProjectileRenderer<>(ctx,
                missile, (e, pt) -> e.flight.get(pt), 25.0f));
        // The guided missile uses its own model when the assets ship one, else the plain missile.
        ResourceLocation tvMissile = model("tv_missile_projectile");
        event.registerEntityRenderer(SkyEntities.TV_MISSILE.get(), ctx -> new BBProjectileRenderer<>(ctx,
                e -> tvMissile, missile, (e, pt) -> e.flight.get(pt), 0.0f));
        // A cluster bomb uses its own model when the assets ship one, else the plain bomb.
        ResourceLocation bomb = model("bomb_projectile"), clusterBomb = model("cluster_bomb_projectile");
        event.registerEntityRenderer(SkyEntities.BOMB.get(), ctx -> new BBProjectileRenderer<>(ctx,
                e -> e.isCluster() ? clusterBomb : bomb, bomb, (e, pt) -> e.flight.get(pt), 0.0f));
        event.registerEntityRenderer(SkyEntities.ROCKET.get(), ctx -> new BBProjectileRenderer<>(ctx,
                model("rocket_projectile"), (e, pt) -> e.flight.get(pt), 20.0f));
        event.registerEntityRenderer(SkyEntities.BOMBLET.get(), ctx -> new BBProjectileRenderer<>(ctx,
                model("bomblet_projectile"), (e, pt) -> e.flight.get(pt), 0.0f));
        event.registerEntityRenderer(SkyEntities.ORBITAL_BEACON.get(), ctx -> new BBProjectileRenderer<BeaconEntity>(ctx,
                model("beacon_projectile"), (e, pt) -> e.flight.get(pt), 0.0f)
                .withLight((e, pt, light) -> e.isLightOn(pt) ? LightTexture.FULL_BRIGHT : light));
        event.registerEntityRenderer(SkyEntities.FLARE.get(), NoopRenderer::new); // particles only
        event.registerEntityRenderer(SkyEntities.JET_BULLET.get(), BulletEntityRenderer::new); // IA's tracer sprite
    }

    @SubscribeEvent
    public static void overlays(RegisterGuiOverlaysEvent event) {
        event.registerAboveAll("weapons", WeaponHud::render);
        event.registerAboveAll("tv_missile", TvMissileHud::render);
        event.registerAboveAll("strike_marker", StrikeMarkers::renderHud);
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
