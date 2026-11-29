package com.craftostudio.skyforce.aliens.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.aliens.AlienEntity;
import com.craftostudio.skyforce.aliens.AlienTripodEntity;
import com.craftostudio.skyforce.config.SkyClientConfig;
import com.craftostudio.skyforce.registry.SkyEntities;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Client setup of the aliens: real renderers (replace the architect's no-op placeholders) and the user's cinematic. */
public final class AlienClientSetup {
    @Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class Renderers {
        @SubscribeEvent
        public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
            event.registerEntityRenderer(SkyEntities.ALIEN_TRIPOD.get(), AlienTripodRenderer::new);
            event.registerEntityRenderer(SkyEntities.ALIEN_DRONE.get(), AlienDroneRenderer::new);
        }

        private Renderers() {}
    }

    /**
     * A tripod that just joined the client level gets its synced data right after; it is checked on the next client
     * ticks: the user's own leading tripod with the cinematic flag starts the cinematic once.
     */
    @Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
    public static final class Events {
        private static final List<AlienTripodEntity> PENDING = new ArrayList<>();

        @SubscribeEvent
        public static void onJoin(EntityJoinLevelEvent event) {
            if (event.getLevel().isClientSide && event.getEntity() instanceof AlienTripodEntity t && !event.loadedFromDisk()) {
                PENDING.add(t);
            }
        }

        @SubscribeEvent
        public static void onClientTick(TickEvent.ClientTickEvent event) {
            if (event.phase != TickEvent.Phase.END || PENDING.isEmpty()) return;
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null || mc.level == null) {
                PENDING.clear();
                return;
            }
            UUID me = mc.player.getUUID();
            PENDING.removeIf(t -> {
                if (t.isRemoved() || t.level() != mc.level || t.tickCount > 40) return true;
                if (t.tickCount < 1) return false; // synced data not in yet
                if (t.hasFlag(AlienEntity.FLAG_CINEMATIC) && me.equals(t.ownerId()) && SkyClientConfig.cinematicSpace()) {
                    AlienCinematic.start(t);
                }
                return true;
            });
        }

        private Events() {}
    }

    private AlienClientSetup() {}
}
