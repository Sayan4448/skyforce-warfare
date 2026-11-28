package com.craftostudio.skyforce.bombs;

import com.craftostudio.skyforce.SkyForce;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;

/**
 * The 12 special bombs. Ids are item ids ("<id>"), never reorder (synced by ordinal).
 * <p>
 * {@link #radius} is the nominal effect radius in blocks (the nuke reads {@code SkyConfig.NUKE_RADIUS} instead),
 * {@link #visualTicks} how long clients draw the effect, {@link #visualRange} how far (blocks) its visual message goes.
 */
public enum BombType {
    NUKE("nuke_bomb", "Nuclear bomb", 0xFFFFD23C, 40.0f, 900, 640),
    NAPALM("napalm_bomb", "Napalm bomb", 0xFFFF7A1E, 12.0f, 230, 400),
    THERMOBARIC("thermobaric_bomb", "Thermobaric bomb", 0xFFFFB050, 14.0f, 170, 400),
    BUNKER_BUSTER("bunker_buster", "Bunker buster", 0xFFC8A070, 7.0f, 140, 320),
    TITAN("titan_bomb", "Titan bomb", 0xFFFF9040, 16.0f, 320, 480),
    EMP("emp_bomb", "EMP bomb", 0xFF60C8FF, 32.0f, 70, 400),
    SINGULARITY("singularity_bomb", "Singularity bomb", 0xFFC080FF, 22.0f, 150, 400),
    CRYO("cryo_bomb", "Cryo bomb", 0xFFA0F0FF, 12.0f, 180, 320),
    TESLA("tesla_bomb", "Tesla bomb", 0xFF80B0FF, 14.0f, 130, 400),
    SEISMIC("seismic_bomb", "Seismic bomb", 0xFFB08850, 18.0f, 130, 400),
    SMOKE("smoke_bomb", "Smoke bomb", 0xFFB0B0B0, 14.0f, 420, 400),
    SHRAPNEL("shrapnel_bomb", "Shrapnel bomb", 0xFFE0E0E0, 18.0f, 50, 320);

    private static final BombType[] VALUES = values();

    private final String id;
    private final String fallbackName;
    private final int color;
    private final float radius;
    private final int visualTicks;
    private final int visualRange;
    private final ResourceLocation model;

    BombType(String id, String fallbackName, int color, float radius, int visualTicks, int visualRange) {
        this.id = id;
        this.model = new ResourceLocation(SkyForce.MOD_ID, id + "_projectile");
        this.fallbackName = fallbackName;
        this.color = color;
        this.radius = radius;
        this.visualTicks = visualTicks;
        this.visualRange = visualRange;
    }

    public String id() {
        return id;
    }

    /** HUD colour (ARGB). */
    public int color() {
        return color;
    }

    /** Nominal effect radius in blocks (the nuke uses the server config instead). */
    public float radius() {
        return radius;
    }

    /** Client: ticks the effect is drawn after impact. */
    public int visualTicks() {
        return visualTicks;
    }

    /** Server: players within this distance receive the visual message (seen far beyond entity tracking). */
    public int visualRange() {
        return visualRange;
    }

    /** Item name, English when the language file lacks the key. */
    public MutableComponent displayName() {
        return Component.translatableWithFallback("item." + SkyForce.MOD_ID + "." + id, fallbackName);
    }

    /** Falling bomb model: skyforce:&lt;id&gt;_projectile (the renderer falls back to skyforce:bomb_projectile). */
    public ResourceLocation projectileModel() {
        return model;
    }

    /** By ordinal, or null when out of range (network input). */
    public static BombType byOrdinal(int ordinal) {
        return ordinal >= 0 && ordinal < VALUES.length ? VALUES[ordinal] : null;
    }
}
