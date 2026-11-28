package com.craftostudio.skyforce.hud.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.client.SkyKeys;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Score;
import net.minecraft.world.scores.Scoreboard;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Collection;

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
        sidebar(mc, level, player);
    }

    /**
     * Measures the vanilla scoreboard sidebar the way Gui#displayScoreboardSidebar lays it out (team-coloured slot
     * first, scores whose owner starts with '#' hidden, 15 lines at most), so the HUD can keep the map off it.
     * Per tick rather than per frame: vanilla builds these lists every frame anyway.
     */
    private static void sidebar(Minecraft mc, ClientLevel level, LocalPlayer player) {
        Scoreboard board = level.getScoreboard();
        Objective objective = null;
        PlayerTeam team = board.getPlayersTeam(player.getScoreboardName());
        if (team != null) {
            int color = team.getColor().getId();
            if (color >= 0) objective = board.getDisplayObjective(Scoreboard.DISPLAY_SLOT_TEAMS_SIDEBAR_START + color);
        }
        if (objective == null) objective = board.getDisplayObjective(Scoreboard.DISPLAY_SLOT_SIDEBAR);
        if (objective == null) {
            MinimapHud.sidebarLines = 0;
            return;
        }
        Collection<Score> scores = board.getPlayerScores(objective);
        int shown = 0;
        for (Score score : scores) {
            if (visible(score)) shown++;
        }
        // Vanilla skips (all scores - 15) of the visible ones when more than 15 are visible.
        int skip = shown > 15 ? scores.size() - 15 : 0;
        Font font = mc.font;
        int separator = font.width(": ");
        int lines = 0, width = font.width(objective.getDisplayName());
        for (Score score : scores) {
            if (!visible(score)) continue;
            if (skip > 0) {
                skip--;
                continue;
            }
            lines++;
            String owner = score.getOwner();
            Component name = PlayerTeam.formatNameForTeam(board.getPlayersTeam(owner), Component.literal(owner));
            width = Math.max(width, font.width(name) + separator + font.width(Integer.toString(score.getScore())));
        }
        MinimapHud.sidebarLines = lines; // 0 lines: vanilla draws nothing, not even the title
        MinimapHud.sidebarWidth = width;
    }

    private static boolean visible(Score score) {
        return score.getOwner() != null && !score.getOwner().startsWith("#");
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
