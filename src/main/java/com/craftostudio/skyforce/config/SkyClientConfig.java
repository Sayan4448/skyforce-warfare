package com.craftostudio.skyforce.config;

import net.minecraftforge.common.ForgeConfigSpec;

/** Client settings (config/skyforce-client.toml), editable in game: Mods > SkyForce Warfare > Config. */
public final class SkyClientConfig {
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue CINEMATIC_ORBITAL;
    public static final ForgeConfigSpec.BooleanValue CINEMATIC_AIRSTRIKE;
    public static final ForgeConfigSpec.BooleanValue SCREEN_SHAKE;
    /** V5: cinematics of the space remotes for the player who fires (Jupiter cannon, meteor, black hole, mothership, MIRV). */
    public static final ForgeConfigSpec.BooleanValue CINEMATIC_SPACE;
    /** V7: muffle outside sounds while flying in first person (flight-audio module, package audio). */
    public static final ForgeConfigSpec.BooleanValue COCKPIT_MUFFLE;
    /** First launch: the French / English choice screen was answered. */
    public static final ForgeConfigSpec.BooleanValue LANGUAGE_CHOSEN;

    /** V9: cinematics of the nuclear bomb, the missile launcher and the alien invasion for the player who fires. */
    public static final ForgeConfigSpec.BooleanValue CINEMATIC_NUKE, CINEMATIC_LAUNCHER, CINEMATIC_ALIENS;
    /** V9: real screen-space distortion behind the wormhole and the black hole (auto-off with a shader pack). */
    public static final ForgeConfigSpec.BooleanValue DISTORTION;
    /** V9: white flash, blur and ringing ears near a big explosion. */
    public static final ForgeConfigSpec.BooleanValue BLAST_EFFECTS;
    /** V9: false = Q/D bank and turn the jet (classic); true = Q/D yaw, arrows roll and pitch. */
    public static final ForgeConfigSpec.BooleanValue ROLL_ARROWS;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        b.push("cinematics");
        CINEMATIC_ORBITAL = b.comment("Orbital strike cinematic for the player who fires (zoom on the planet, rings, beam, explosion).")
                .define("cinematicOrbital", true);
        CINEMATIC_AIRSTRIKE = b.comment("Airstrike cinematic for the caller (plane arriving, bomb release, impact).")
                .define("cinematicAirstrike", true);
        SCREEN_SHAKE = b.comment("Camera shake from big explosions.").define("screenShake", true);
        CINEMATIC_SPACE = b.comment("Space weapon cinematics for the player who fires (Jupiter cannon, planetary strike, black hole,",
                "alien mothership, MIRV). Never played when you stand in the blast zone.").define("cinematicSpace", true);
        CINEMATIC_NUKE = b.comment("Nuclear bomb cinematic for the player who drops it.").define("cinematicNuke", true);
        CINEMATIC_LAUNCHER = b.comment("Missile launcher cinematic for the player who fires.").define("cinematicLauncher", true);
        CINEMATIC_ALIENS = b.comment("Alien invasion cinematic for the player who calls it.").define("cinematicAliens", true);
        b.pop();
        b.push("effects");
        DISTORTION = b.comment("Real image distortion behind the wormhole and the black hole. Switched off by itself when a shader pack is active.")
                .define("distortion", true);
        BLAST_EFFECTS = b.comment("White flash, blurred view and ringing ears when a big explosion goes off near you.").define("blastEffects", true);
        b.pop();
        b.push("controls");
        ROLL_ARROWS = b.comment("Jet: false = Q/D bank and turn (classic). true = Q/D turn flat, arrow keys roll and pitch.").define("rollArrows", false);
        b.pop();
        b.push("sound");
        COCKPIT_MUFFLE = b.comment("Muffle the outside sounds while you fly a plane or helicopter in first person.")
                .define("cockpitMuffle", true);
        b.pop();
        LANGUAGE_CHOSEN = b.comment("The first-launch French / English screen was answered (set false to see it again).").define("languageChosen", false);
        SPEC = b.build();
    }

    /** {@link #CINEMATIC_SPACE}, or its default when the client config is not loaded yet. */
    public static boolean cinematicSpace() {
        try {
            return CINEMATIC_SPACE.get();
        } catch (IllegalStateException notLoaded) {
            return true;
        }
    }

    /** {@link #COCKPIT_MUFFLE}, or its default when the client config is not loaded yet. */
    public static boolean cockpitMuffle() {
        try {
            return COCKPIT_MUFFLE.get();
        } catch (IllegalStateException notLoaded) {
            return true;
        }
    }

    /** {@link #SCREEN_SHAKE}, or its default when the client config is not loaded yet. */
    public static boolean screenShake() {
        try {
            return SCREEN_SHAKE.get();
        } catch (IllegalStateException notLoaded) {
            return true;
        }
    }

    /** Any client switch, or its default when the client config is not loaded yet. */
    public static boolean on(ForgeConfigSpec.BooleanValue v) {
        try {
            return v.get();
        } catch (IllegalStateException notLoaded) {
            return v.getDefault();
        }
    }

    private SkyClientConfig() {}
}
