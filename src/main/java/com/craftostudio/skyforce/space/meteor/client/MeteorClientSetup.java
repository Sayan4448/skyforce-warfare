package com.craftostudio.skyforce.space.meteor.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.registry.SkyEntities;
import com.craftostudio.skyforce.space.SpaceVisualMessage;
import com.craftostudio.skyforce.space.client.SpaceVisuals;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

/**
 * Client registration of the planetary strike (MOD bus): the far visual handler of {@link SpaceVisualMessage#METEOR}.
 * The meteor entity only waits at its target (its fall is virtual), so the rock model is drawn by {@link MeteorVisuals}
 * on its path from the far visual, at any distance up to 512 blocks, not by the entity renderer.
 */
@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class MeteorClientSetup {
    @SubscribeEvent
    public static void clientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> SpaceVisuals.register(SpaceVisualMessage.METEOR, MeteorVisuals::receive));
    }

    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        // The entity sits at the target: drawing it there would be wrong; MeteorVisuals draws the rock on its path.
        event.registerEntityRenderer(SkyEntities.METEOR.get(), NoopRenderer::new);
    }

    private MeteorClientSetup() {}
}
