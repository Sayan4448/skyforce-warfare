package com.craftostudio.skyforce.config;

import net.minecraftforge.common.ForgeConfigSpec;

/** Client settings (config/skyforce-client.toml), editable in game: Mods > SkyForce Warfare > Config. */
public final class SkyClientConfig {
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue CINEMATIC_ORBITAL;
    public static final ForgeConfigSpec.BooleanValue CINEMATIC_AIRSTRIKE;
    public static final ForgeConfigSpec.BooleanValue SCREEN_SHAKE;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        b.push("cinematics");
        CINEMATIC_ORBITAL = b.comment("Orbital strike cinematic for the player who fires (zoom on the planet, rings, beam, explosion).")
                .define("cinematicOrbital", true);
        CINEMATIC_AIRSTRIKE = b.comment("Airstrike cinematic for the caller (plane arriving, bomb release, impact).")
                .define("cinematicAirstrike", true);
        SCREEN_SHAKE = b.comment("Camera shake from big explosions.").define("screenShake", true);
        b.pop();
        SPEC = b.build();
    }

    private SkyClientConfig() {}
}
