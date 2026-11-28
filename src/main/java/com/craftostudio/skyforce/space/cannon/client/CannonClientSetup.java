package com.craftostudio.skyforce.space.cannon.client;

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
 * Client registration of the Jupiter cannon (MOD bus): the far visual handler of {@link SpaceVisualMessage#PLASMA_BALL}.
 * The plasma ball entity only waits at its target (its fall is virtual), so it has no model of its own: everything is
 * drawn by {@link PlasmaVisuals} from the far visual, at any distance up to 512 blocks.
 */
@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class CannonClientSetup {
    @SubscribeEvent
    public static void clientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> SpaceVisuals.register(SpaceVisualMessage.PLASMA_BALL, PlasmaVisuals::receive));
    }

    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        // The entity sits at the target: drawing it there would be wrong; PlasmaVisuals draws the ball on its path.
        event.registerEntityRenderer(SkyEntities.PLASMA_BALL.get(), NoopRenderer::new);
    }

    private CannonClientSetup() {}
}
