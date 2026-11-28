package com.craftostudio.skyforce.space.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.registry.SkyEntities;
import com.craftostudio.skyforce.space.SpaceRemoteItem;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Client plumbing shared by the V5 space weapons (architect):
 * <ul>
 * <li>fallback renderers ({@link NoopRenderer}) for the space entities (V5) and the V7 wormhole and aliens, registered FIRST (highest priority): each
 * module registers its real renderer in its own client setup at normal priority, which replaces the fallback; an
 * entity whose module has no renderer yet is simply invisible instead of crashing the client;</li>
 * <li>the "recharging" readout of every {@link SpaceRemoteItem} (the vanilla item cooldown blocks use() client-side,
 * so the server never answers then).</li>
 * </ul>
 */
public final class SpaceClientSetup {
    @Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class Renderers {
        @SubscribeEvent(priority = EventPriority.HIGHEST)
        public static void fallbacks(EntityRenderersEvent.RegisterRenderers event) {
            event.registerEntityRenderer(SkyEntities.PLASMA_BALL.get(), NoopRenderer::new);
            event.registerEntityRenderer(SkyEntities.METEOR.get(), NoopRenderer::new);
            event.registerEntityRenderer(SkyEntities.BLACK_HOLE.get(), NoopRenderer::new);
            event.registerEntityRenderer(SkyEntities.MOTHERSHIP.get(), NoopRenderer::new);
            event.registerEntityRenderer(SkyEntities.CRUISE_MISSILE.get(), NoopRenderer::new);
            event.registerEntityRenderer(SkyEntities.MIRV_MISSILE.get(), NoopRenderer::new);
            event.registerEntityRenderer(SkyEntities.MIRV_WARHEAD.get(), NoopRenderer::new);
            // V7 placeholders: real renderers come from space-fix (wormhole) and aliens (aliens/client), normal priority
            event.registerEntityRenderer(SkyEntities.WORMHOLE.get(), NoopRenderer::new);
            event.registerEntityRenderer(SkyEntities.ALIEN_TRIPOD.get(), NoopRenderer::new);
            event.registerEntityRenderer(SkyEntities.ALIEN_DRONE.get(), NoopRenderer::new);
        }

        private Renderers() {}
    }

    @Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
    public static final class Events {
        /** Vanilla cooldowns block use(), so the "recharging" readout is answered here, client-side. */
        @SubscribeEvent
        public static void onUseKey(InputEvent.InteractionKeyMappingTriggered event) {
            if (!event.isUseItem()) return;
            LocalPlayer player = Minecraft.getInstance().player;
            if (player == null || player.isShiftKeyDown()) return; // sneak + right click changes the power instead
            ItemStack stack = player.getItemInHand(event.getHand());
            if (!(stack.getItem() instanceof SpaceRemoteItem item)) return;
            float left = player.getCooldowns().getCooldownPercent(item, 0f);
            if (left <= 0f) return; // ready: the server answers
            // Estimate from the full recharge (after a relog the mirror only holds what was left: shown a bit short).
            int total = player.getAbilities().instabuild ? SpaceRemoteItem.CREATIVE_COOLDOWN_TICKS : item.cooldownTicks();
            int seconds = Math.max(1, Mth.ceil(left * total / 20f));
            player.displayClientMessage(Component.translatableWithFallback("message.skyforce.space.cooldown",
                    "Recharging: %s s", seconds).withStyle(ChatFormatting.YELLOW), true);
        }

        private Events() {}
    }

    private SpaceClientSetup() {}
}
