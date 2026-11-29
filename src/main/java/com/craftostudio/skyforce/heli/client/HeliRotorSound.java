package com.craftostudio.skyforce.heli.client;

import com.craftostudio.skyforce.audio.CockpitMuffle;
import com.craftostudio.skyforce.heli.FrelonEntity;
import com.craftostudio.skyforce.registry.SkySounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;

/**
 * Continuous rotor loop (skyforce:heli_rotor) following one helicopter. Every client runs one per nearby Frelon, so all
 * players hear the spin-up: pitch and volume follow the rotor speed, with a little more pitch under load (climbing,
 * fast cruise). Stops when the helicopter is removed, out of range, or its rotor has been still for 2 s.
 */
public class HeliRotorSound extends AbstractTickableSoundInstance {
    private static final int RANGE = 128;  // blocks; overrides sounds.json so a helicopter is heard from afar
    private static final Map<FrelonEntity, HeliRotorSound> PLAYING = new HashMap<>();

    private final FrelonEntity heli;
    private int quietTicks;

    private HeliRotorSound(FrelonEntity heli) {
        super(SkySounds.HELI_ROTOR.get(), heli.getSoundSource(), SoundInstance.createUnseededRandom());
        this.heli = heli;
        looping = true;
        delay = 0;
        volume = 0.05f;
        pitch = 0.5f;
        x = heli.getX();
        y = heli.getY() + 2.5;
        z = heli.getZ();
    }

    /** Starts a loop for every turning rotor in range that has none (also restarts loops the sound engine dropped). */
    static void tickAll(Minecraft mc) {
        if (mc.level.getGameTime() % 5 != 0) {
            return;
        }
        SoundManager sounds = mc.getSoundManager();
        Vec3 camera = mc.gameRenderer.getMainCamera().getPosition();
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (entity instanceof FrelonEntity heli && !heli.isRemoved() && heli.getRotorPower() > 0.02f
                    && heli.distanceToSqr(camera) < (double) RANGE * RANGE) {
                HeliRotorSound sound = PLAYING.get(heli);
                if (sound == null || sound.isStopped() || !sounds.isActive(sound)) {
                    sound = new HeliRotorSound(heli);
                    PLAYING.put(heli, sound);
                    sounds.play(sound);
                }
            }
        }
        PLAYING.entrySet().removeIf(e -> e.getKey().isRemoved() || e.getKey().level() != mc.level || e.getValue().isStopped());
    }

    static void clear() {
        PLAYING.clear();
    }

    @Override
    public boolean canStartSilent() {
        return true;
    }

    @Override
    public WeighedSoundEvents resolve(SoundManager manager) {
        WeighedSoundEvents events = super.resolve(manager);
        // The hearing range is fixed when playback starts (max(volume, 1) * attenuation distance): widen it here.
        if (sound != null && sound != SoundManager.EMPTY_SOUND && sound != SoundManager.INTENTIONALLY_EMPTY_SOUND) {
            sound = new Sound(sound.getLocation().toString(), sound.getVolume(), sound.getPitch(), sound.getWeight(),
                    sound.getType(), sound.shouldStream(), sound.shouldPreload(), RANGE);
        }
        return events;
    }

    @Override
    public void tick() {
        if (heli.isRemoved()) {
            stop();
            return;
        }
        float rotor = heli.getRotorPower();
        quietTicks = rotor < 0.02f ? quietTicks + 1 : 0;
        Vec3 camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        if (quietTicks > 40 || heli.distanceToSqr(camera) > (RANGE + 16.0) * (RANGE + 16.0)) {
            stop();  // frees the streaming channel; tickAll restarts it when needed
            return;
        }

        float load = (float) Mth.clamp(Math.max(heli.visualVerticalSpeed, 0.0) * 0.4 + heli.visualSpeed * 0.05, 0.0, 0.12);
        x = heli.getX();
        y = heli.getY() + 2.5;
        z = heli.getZ();
        volume = Mth.clamp(0.1f + 0.8f * rotor, 0.0f, 1.0f) * CockpitMuffle.factor(heli);
        pitch = Mth.clamp(0.5f + 0.5f * rotor + load, 0.5f, 2.0f);
    }
}
