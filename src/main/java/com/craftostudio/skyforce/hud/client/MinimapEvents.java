package com.craftostudio.skyforce.hud.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.client.SkyKeys;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Client tick of the minimap: M key, terrain painting, entity scan (every 5 ticks), values read by the HUD. */
@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class MinimapEvents {
    private static final int SCAN_INTERVAL = 5;
    private static int scanCooldown;

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        LocalPlayer player = mc.player;
        boolean aboard = level != null && player != null && SkyKeys.ridingSkyforce();
        while (SkyKeys.MINIMAP.consumeClick()) {
            if (aboard) cycle(player);
        }
        if (!aboard || MinimapSettings.mode() == MinimapMode.HIDDEN) {
            MinimapMarkers.clear();
            if (level == null) MinimapTerrain.forgetLevel();
            return;
        }
        Entity anchor = player.getRootVehicle();
        int radius = MinimapSettings.mode().radius;
        MinimapTerrain.tick(level, anchor, radius);
        if (--scanCooldown <= 0) {
            scanCooldown = SCAN_INTERVAL;
            MinimapMarkers.scan(level, player, anchor, radius);
        }
        MinimapHud.topOffset = effectRows(mc, player);
        MinimapHud.altitude = altitude(level, anchor);
    }

    private static void cycle(LocalPlayer player) {
        MinimapMode mode = MinimapSettings.mode().next();
        MinimapSettings.set(mode);
        scanCooldown = 0; // markers right away when the map comes back
        player.displayClientMessage(Component.translatableWithFallback("hud.skyforce.minimap.mode", "Minimap: %s",
                Component.translatableWithFallback(mode.langKey(), mode.fallback())), true);
    }

    /** Vanilla draws status effect icons in the top-right corner: one row for beneficial, one below for harmful. */
    private static int effectRows(Minecraft mc, LocalPlayer player) {
        boolean beneficial = false, harmful = false;
        for (MobEffectInstance effect : player.getActiveEffects()) {
            if (!effect.showIcon()) continue;
            if (effect.getEffect().isBeneficial()) beneficial = true;
            else harmful = true;
        }
        int offset = harmful ? 52 : beneficial ? 26 : 0;
        return offset > 0 && mc.isDemo() ? offset + 15 : offset;
    }

    /** Height above the ground or water under the vehicle; plain Y under a ceiling; MIN_VALUE when unknown. */
    private static int altitude(ClientLevel level, Entity anchor) {
        if (level.dimensionType().hasCeiling()) return Mth.floor(anchor.getY());
        int x = Mth.floor(anchor.getX()), z = Mth.floor(anchor.getZ());
        LevelChunk chunk = level.getChunkSource().getChunk(x >> 4, z >> 4, ChunkStatus.FULL, false);
        if (chunk == null) return Integer.MIN_VALUE;
        int ground = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15) + 1;
        return Math.max(0, Mth.floor(anchor.getY() - ground));
    }

    private MinimapEvents() {}
}
