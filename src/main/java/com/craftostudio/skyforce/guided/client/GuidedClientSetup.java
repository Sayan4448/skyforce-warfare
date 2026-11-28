package com.craftostudio.skyforce.guided.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.guided.CruiseMissileEntity;
import com.craftostudio.skyforce.registry.SkyEntities;
import com.craftostudio.skyforce.space.SpaceVisualMessage;
import com.craftostudio.skyforce.space.client.SpaceVisuals;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

/**
 * Client registration of the guided weapons: entity renderers (normal priority: they replace the architect's NoopRenderer
 * fallbacks), the cruise missile HUD, the far-visual handlers of the CRUISE_MISSILE and MIRV kinds, and the engine
 * sound of every cruise missile this client sees.
 */
public final class GuidedClientSetup {
    @Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class ModEvents {
        @SubscribeEvent
        public static void clientSetup(FMLClientSetupEvent event) {
            event.enqueueWork(() -> {
                SpaceVisuals.register(SpaceVisualMessage.CRUISE_MISSILE, GuidedVisuals::receive);
                SpaceVisuals.register(SpaceVisualMessage.MIRV, GuidedVisuals::receive);
            });
        }

        @SubscribeEvent
        public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
            event.registerEntityRenderer(SkyEntities.CRUISE_MISSILE.get(), GuidedRenderers.Cruise::new);
            event.registerEntityRenderer(SkyEntities.MIRV_MISSILE.get(), GuidedRenderers.Mirv::new);
            event.registerEntityRenderer(SkyEntities.MIRV_WARHEAD.get(), GuidedRenderers.Warhead::new);
        }

        @SubscribeEvent
        public static void overlays(RegisterGuiOverlaysEvent event) {
            event.registerAboveAll("cruise_missile", CruiseMissileHud::render);
        }

        private ModEvents() {}
    }

    @Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
    public static final class ForgeEvents {
        /** Engine roar of each cruise missile arriving on this client. */
        @SubscribeEvent
        public static void onJoin(EntityJoinLevelEvent event) {
            if (event.getLevel().isClientSide && event.getEntity() instanceof CruiseMissileEntity missile) {
                Minecraft.getInstance().getSoundManager().play(new CruiseEngineSound(missile));
            }
        }

        private ForgeEvents() {}
    }

    private GuidedClientSetup() {}
}
