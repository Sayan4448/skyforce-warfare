package com.craftostudio.skyforce.bombs.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.bombs.HeavyBombEntity;
import com.craftostudio.skyforce.registry.SkyEntities;
import com.craftostudio.skyforce.weapon.client.BBProjectileRenderer;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Client registration of the bombs module (MOD bus): falling bomb model, effect entity, flash / EMP overlay. */
@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class BombClientSetup {
    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        // skyforce:<id>_projectile when the assets ship it, else the plain bomb model
        ResourceLocation fallback = new ResourceLocation(SkyForce.MOD_ID, "bomb_projectile");
        event.registerEntityRenderer(SkyEntities.HEAVY_BOMB.get(), ctx -> new BBProjectileRenderer<HeavyBombEntity>(ctx,
                e -> e.getBombType().projectileModel(), fallback, (e, pt) -> e.flight.get(pt), 0.0f));
        event.registerEntityRenderer(SkyEntities.BOMB_EFFECT.get(), NoopRenderer::new); // drawn by BombVisuals
    }

    @SubscribeEvent
    public static void overlays(RegisterGuiOverlaysEvent event) {
        event.registerAboveAll("bomb_effects", BombVisuals::renderOverlay);
        event.registerAboveAll("blast_shock", BlastShockClient::renderOverlay); // V9 white screen
    }

    private BombClientSetup() {}
}
