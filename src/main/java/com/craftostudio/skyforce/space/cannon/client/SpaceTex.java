package com.craftostudio.skyforce.space.cannon.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.bombs.client.BombRenderTypes;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;

import java.util.HashMap;
import java.util.Map;

/**
 * Effect textures of the Jupiter cannon and the planetary strike (textures/effect/space/*.png from the textures role, and
 * the V4 cinema textures), each with a fallback to a texture that is already in the mod: a missing file never shows the
 * purple-black "missing texture" squares. The lookup is cached (resource packs do not change mid-game for these).
 */
public final class SpaceTex {
    private static final Map<ResourceLocation, ResourceLocation> CACHE = new HashMap<>();
    private static final ResourceLocation BEAM = mod("textures/effect/beam.png");
    public static final ResourceLocation WHITE = mod("textures/effect/cinema/white.png");

    public static ResourceLocation plasma() {
        return space("plasma", BombRenderTypes.GLOW);
    }

    public static ResourceLocation plasmaTrail() {
        return space("plasma_trail", BEAM);
    }

    public static ResourceLocation meteorFire() {
        return space("meteor_fire", BombRenderTypes.FLAME);
    }

    public static ResourceLocation rockDust() {
        return space("rock_dust", BombRenderTypes.PUFF);
    }

    public static ResourceLocation jupiterRing() {
        return space("jupiter_ring", WHITE);
    }

    /** True when the ring texture exists (else the ring bands are drawn with vertex colours on white). */
    public static boolean hasJupiterRing() {
        return !jupiterRing().equals(WHITE);
    }

    public static ResourceLocation energyCore() {
        return space("energy_core", cinema("flare"));
    }

    public static ResourceLocation cinema(String name) {
        return pick(mod("textures/effect/cinema/" + name + ".png"), WHITE);
    }

    private static ResourceLocation space(String name, ResourceLocation fallback) {
        return pick(mod("textures/effect/space/" + name + ".png"), fallback);
    }

    /** {@code wanted} if the resource exists, else {@code fallback}. */
    public static synchronized ResourceLocation pick(ResourceLocation wanted, ResourceLocation fallback) {
        return CACHE.computeIfAbsent(wanted, w -> Minecraft.getInstance().getResourceManager().getResource(w).isPresent() ? w : fallback);
    }

    private static ResourceLocation mod(String path) {
        return new ResourceLocation(SkyForce.MOD_ID, path);
    }

    private SpaceTex() {}
}
