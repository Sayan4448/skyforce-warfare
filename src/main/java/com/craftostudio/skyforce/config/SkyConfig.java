package com.craftostudio.skyforce.config;

import net.minecraftforge.common.ForgeConfigSpec;

/** Server config (world/serverconfig/skyforce-server.toml), synced to clients. */
public final class SkyConfig {
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue EXPLOSIONS_BREAK_BLOCKS;
    public static final ForgeConfigSpec.DoubleValue BOMB_POWER;
    public static final ForgeConfigSpec.DoubleValue MISSILE_POWER;
    public static final ForgeConfigSpec.DoubleValue SHELL_POWER;
    public static final ForgeConfigSpec.IntValue ORBITAL_RADIUS;
    public static final ForgeConfigSpec.BooleanValue ORBITAL_BREAK_BLOCKS;
    public static final ForgeConfigSpec.IntValue ORBITAL_MAX_BLOCKS_PER_TICK;
    public static final ForgeConfigSpec.IntValue ORBITAL_COOLDOWN_TICKS;
    public static final ForgeConfigSpec.IntValue NUKE_RADIUS;
    public static final ForgeConfigSpec.BooleanValue NUKE_BREAK_BLOCKS;
    public static final ForgeConfigSpec.BooleanValue NUKE_RADIATION;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        b.push("explosions");
        EXPLOSIONS_BREAK_BLOCKS = b.comment("Bombs, missiles and shells break blocks (craters).").define("explosionsBreakBlocks", true);
        BOMB_POWER = b.comment("Bomb explosion power (TNT = 4).").defineInRange("bombPower", 5.0, 0.0, 20.0);
        MISSILE_POWER = b.defineInRange("missilePower", 3.5, 0.0, 20.0);
        SHELL_POWER = b.defineInRange("shellPower", 3.0, 0.0, 20.0);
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
        SPEC = b.build();
    }

    private SkyConfig() {}
}
