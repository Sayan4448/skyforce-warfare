package com.craftostudio.skyforce.space.blackhole.client;

import com.craftostudio.skyforce.SkyForce;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Effect textures of the black hole and the mothership, with fallbacks: the V5 space textures
 * ({@code textures/effect/space/<name>.png}, textures role) are used when the resource packs have them, else an existing
 * SkyForce effect texture, so a missing file never shows the purple-black checkerboard. The lookup is cached and cleared
 * on every resource reload ({@code BlackHoleClientSetup}).
 */
public final class FxTextures {
    private static final Map<ResourceLocation, Boolean> PRESENT = new ConcurrentHashMap<>();

    // existing V1-V4 effect textures (always present)
    public static final ResourceLocation BOMB_SWIRL = mod("textures/effect/bombs/swirl.png");
    public static final ResourceLocation BOMB_RING = mod("textures/effect/bombs/ring.png");
    public static final ResourceLocation BOMB_DISC = mod("textures/effect/bombs/disc.png");
    public static final ResourceLocation BOMB_GLOW = mod("textures/effect/bombs/glow.png");
    public static final ResourceLocation BOMB_SPARK = mod("textures/effect/bombs/spark.png");
    public static final ResourceLocation BOMB_PUFF = mod("textures/effect/bombs/puff.png");
    public static final ResourceLocation BEAM = mod("textures/effect/beam.png");
    public static final ResourceLocation STARS = mod("textures/effect/cinema/stars.png");
    public static final ResourceLocation FLARE = mod("textures/effect/cinema/flare.png");
    public static final ResourceLocation WHITE = mod("textures/effect/cinema/white.png");

    // V5 space textures (textures role)
    public static final ResourceLocation ACCRETION_DISK = space("accretion_disk");
    public static final ResourceLocation LENSING_RING = space("lensing_ring");
    public static final ResourceLocation PORTAL_VORTEX = space("portal_vortex");
    public static final ResourceLocation ALIEN_GLOW = space("alien_glow");
    public static final ResourceLocation ALIEN_BEAM = space("alien_beam");
    public static final ResourceLocation ENERGY_CORE = space("energy_core");

    private static ResourceLocation mod(String path) {
        return new ResourceLocation(SkyForce.MOD_ID, path);
    }

    private static ResourceLocation space(String name) {
        return mod("textures/effect/space/" + name + ".png");
    }

    /** True if the resource packs have this texture. */
    public static boolean has(ResourceLocation texture) {
        return PRESENT.computeIfAbsent(texture, t -> Minecraft.getInstance().getResourceManager().getResource(t).isPresent());
    }

    /** {@code wanted} if present, else {@code fallback}. */
    public static ResourceLocation or(ResourceLocation wanted, ResourceLocation fallback) {
        return has(wanted) ? wanted : fallback;
    }

    static void clear() {
        PRESENT.clear();
    }

    private FxTextures() {}
}
