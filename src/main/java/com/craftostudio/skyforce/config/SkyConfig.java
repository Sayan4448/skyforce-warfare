package com.craftostudio.skyforce.config;

import net.minecraftforge.common.ForgeConfigSpec;

/** Server config (world/serverconfig/skyforce-server.toml), synced to clients. */
public final class SkyConfig {
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue EXPLOSIONS_BREAK_BLOCKS;
    public static final ForgeConfigSpec.DoubleValue BOMB_POWER;
    public static final ForgeConfigSpec.DoubleValue MISSILE_POWER;
    public static final ForgeConfigSpec.DoubleValue SHELL_POWER;
    /** V5: multiplies every SkyForce explosion / crater radius (bombs, missiles, shells, orbital, space weapons). */
    public static final ForgeConfigSpec.DoubleValue EXPLOSION_SCALE;
    public static final ForgeConfigSpec.IntValue ORBITAL_RADIUS;
    public static final ForgeConfigSpec.BooleanValue ORBITAL_BREAK_BLOCKS;
    public static final ForgeConfigSpec.IntValue ORBITAL_MAX_BLOCKS_PER_TICK;
    public static final ForgeConfigSpec.IntValue ORBITAL_COOLDOWN_TICKS;
    public static final ForgeConfigSpec.IntValue NUKE_RADIUS;
    public static final ForgeConfigSpec.BooleanValue NUKE_BREAK_BLOCKS;
    public static final ForgeConfigSpec.BooleanValue NUKE_RADIATION;
    /** V5: recharge of each space remote (Jupiter cannon, meteor, black hole, mothership, cruise missile, MIRV), per player. */
    public static final ForgeConfigSpec.IntValue SPACE_COOLDOWN_TICKS;
    /** V5: the space weapons break blocks (also needs explosionsBreakBlocks). */
    public static final ForgeConfigSpec.BooleanValue SPACE_BREAK_BLOCKS;
    /** V9: blocks thrown by a big explosion land only where the owner may build (false = they land anywhere). */
    public static final ForgeConfigSpec.BooleanValue FLYING_BLOCKS_RESPECT_PROTECTION;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        b.push("explosions");
        EXPLOSIONS_BREAK_BLOCKS = b.comment("Bombs, missiles and shells break blocks (craters).").define("explosionsBreakBlocks", true);
        BOMB_POWER = b.comment("Bomb explosion power (TNT = 4).").defineInRange("bombPower", 5.0, 0.0, 20.0);
        MISSILE_POWER = b.defineInRange("missilePower", 3.5, 0.0, 20.0);
        SHELL_POWER = b.defineInRange("shellPower", 3.0, 0.0, 20.0);
        EXPLOSION_SCALE = b.comment("Multiplies the radius of every SkyForce explosion and crater (bombs, missiles, shells,",
                        "orbital strike, space weapons). 0.5 = half as big, 2 = twice as big. Applied on top of the remote power level.")
                .defineInRange("explosionScale", 1.0, 0.25, 4.0);
        FLYING_BLOCKS_RESPECT_PROTECTION = b.comment("Blocks thrown by a big explosion land only where the bomb owner may build.",
                "false (default): they land anywhere, protected areas included.").define("flyingBlocksRespectProtection", false);
        b.pop();
        b.push("orbital");
        ORBITAL_RADIUS = b.comment("Radius of the orbital strike dome, in blocks.").defineInRange("orbitalRadius", 22, 4, 64);
        ORBITAL_BREAK_BLOCKS = b.comment("The orbital dome destroys blocks.").define("orbitalBreakBlocks", true);
        ORBITAL_MAX_BLOCKS_PER_TICK = b.comment("Block destruction budget per tick (lag guard).").defineInRange("orbitalMaxBlocksPerTick", 4000, 100, 100000);
        ORBITAL_COOLDOWN_TICKS = b.comment("Cooldown of the orbital remote, in ticks.").defineInRange("orbitalCooldownTicks", 600, 0, 72000);
        b.pop();
        b.push("bombs");
        NUKE_RADIUS = b.comment("Destruction radius of the nuclear bomb, in blocks.").defineInRange("nukeRadius", 40, 8, 96);
        NUKE_BREAK_BLOCKS = b.comment("The nuclear bomb destroys blocks.").define("nukeBreakBlocks", true);
        NUKE_RADIATION = b.comment("The nuclear bomb leaves a radioactive zone for a while.").define("nukeRadiation", true);
        b.pop();
        b.push("space");
        SPACE_COOLDOWN_TICKS = b.comment("Recharge of each space remote (Jupiter cannon, planetary strike, black hole, mothership,",
                        "cruise missile, MIRV), per player, in ticks (kept across relog and death).",
                        "Creative players only get a short anti double-click delay.")
                .defineInRange("spaceCooldownTicks", 1200, 0, 72000);
        SPACE_BREAK_BLOCKS = b.comment("The space weapons destroy blocks (explosionsBreakBlocks must be on too).")
                .define("spaceBreakBlocks", true);
        b.pop();
        SPEC = b.build();
    }

    /** {@link #EXPLOSION_SCALE}, or 1 when no world config is loaded (main menu tooltips, early client). */
    public static float explosionScale() {
        try {
            return EXPLOSION_SCALE.get().floatValue();
        } catch (IllegalStateException notLoaded) {
            return 1.0f;
        }
    }

    /** A radius (or an explosion power) from the code or the config, multiplied by {@link #EXPLOSION_SCALE}. */
    public static float scaled(float radius) {
        return radius * explosionScale();
    }

    /** Same, for doubles. */
    public static double scaled(double radius) {
        return radius * explosionScale();
    }

    /** {@link #SPACE_COOLDOWN_TICKS}, or its default when no world config is loaded. */
    public static int spaceCooldownTicks() {
        try {
            return SPACE_COOLDOWN_TICKS.get();
        } catch (IllegalStateException notLoaded) {
            return 1200;
        }
    }

    /** Space weapons may break blocks: both {@link #EXPLOSIONS_BREAK_BLOCKS} and {@link #SPACE_BREAK_BLOCKS} are on. */
    public static boolean spaceBreaksBlocks() {
        try {
            return EXPLOSIONS_BREAK_BLOCKS.get() && SPACE_BREAK_BLOCKS.get();
        } catch (IllegalStateException notLoaded) {
            return false;
        }
    }

    private SkyConfig() {}
}
