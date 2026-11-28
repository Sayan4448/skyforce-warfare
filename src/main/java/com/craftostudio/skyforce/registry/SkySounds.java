package com.craftostudio.skyforce.registry;

import com.craftostudio.skyforce.SkyForce;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/** Names match assets/skyforce/sounds.json (ElevenLabs sounds, mono OGG). */
public final class SkySounds {
    public static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, SkyForce.MOD_ID);

    public static final RegistryObject<SoundEvent> JET_ENGINE = reg("jet_engine");
    public static final RegistryObject<SoundEvent> JET_AFTERBURNER = reg("jet_afterburner");
    public static final RegistryObject<SoundEvent> CANNON_BURST = reg("cannon_burst");
    public static final RegistryObject<SoundEvent> MACHINE_GUN = reg("machine_gun");
    public static final RegistryObject<SoundEvent> BOMB_WHISTLE = reg("bomb_whistle");
    public static final RegistryObject<SoundEvent> BIG_EXPLOSION = reg("big_explosion");
    public static final RegistryObject<SoundEvent> MISSILE_LAUNCH = reg("missile_launch");
    public static final RegistryObject<SoundEvent> LOCK_TONE = reg("lock_tone");
    public static final RegistryObject<SoundEvent> FLARE_LAUNCH = reg("flare_launch");
    public static final RegistryObject<SoundEvent> TANK_ENGINE = reg("tank_engine");
    public static final RegistryObject<SoundEvent> TANK_CANNON = reg("tank_cannon");
    public static final RegistryObject<SoundEvent> CAR_ENGINE = reg("car_engine");
    public static final RegistryObject<SoundEvent> ORBITAL_CHARGE = reg("orbital_charge");
    public static final RegistryObject<SoundEvent> ORBITAL_BEAM = reg("orbital_beam");
    public static final RegistryObject<SoundEvent> ORBITAL_DOME = reg("orbital_dome");
    public static final RegistryObject<SoundEvent> HELI_ROTOR = reg("heli_rotor");
    // V4 bombs / strikes
    public static final RegistryObject<SoundEvent> NUKE_BLAST = reg("nuke_blast");
    public static final RegistryObject<SoundEvent> NAPALM_BURN = reg("napalm_burn");
    public static final RegistryObject<SoundEvent> THERMOBARIC_BLAST = reg("thermobaric_blast");
    public static final RegistryObject<SoundEvent> EMP_BURST = reg("emp_burst");
    public static final RegistryObject<SoundEvent> SINGULARITY_HUM = reg("singularity_hum");
    public static final RegistryObject<SoundEvent> CRYO_FREEZE = reg("cryo_freeze");
    public static final RegistryObject<SoundEvent> QUAKE_RUMBLE = reg("quake_rumble");
    public static final RegistryObject<SoundEvent> SMOKE_HISS = reg("smoke_hiss");
    public static final RegistryObject<SoundEvent> JET_FLYBY = reg("jet_flyby");
    // V5 space weapons (sounds.json first points them at existing files; the sound module swaps in free SFX)
    public static final RegistryObject<SoundEvent> JUPITER_CANNON_FIRE = reg("jupiter_cannon_fire");
    public static final RegistryObject<SoundEvent> PLASMA_IMPACT = reg("plasma_impact");
    public static final RegistryObject<SoundEvent> METEOR_ENTRY = reg("meteor_entry");
    public static final RegistryObject<SoundEvent> METEOR_IMPACT = reg("meteor_impact");
    public static final RegistryObject<SoundEvent> BLACK_HOLE_OPEN = reg("black_hole_open");
    public static final RegistryObject<SoundEvent> BLACK_HOLE_COLLAPSE = reg("black_hole_collapse");
    public static final RegistryObject<SoundEvent> PORTAL_OPEN = reg("portal_open");
    public static final RegistryObject<SoundEvent> MOTHERSHIP_HUM = reg("mothership_hum");
    public static final RegistryObject<SoundEvent> MOTHERSHIP_BEAM = reg("mothership_beam");
    public static final RegistryObject<SoundEvent> CRUISE_BOOST = reg("cruise_boost");
    public static final RegistryObject<SoundEvent> MIRV_LAUNCH = reg("mirv_launch");
    public static final RegistryObject<SoundEvent> MIRV_SPLIT = reg("mirv_split");

    private static RegistryObject<SoundEvent> reg(String id) {
        return SOUNDS.register(id, () -> SoundEvent.createVariableRangeEvent(new ResourceLocation(SkyForce.MOD_ID, id)));
    }

    private SkySounds() {}
}
