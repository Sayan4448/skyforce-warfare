package com.craftostudio.skyforce.jet.client;

import com.craftostudio.skyforce.audio.CockpitMuffle;
import com.craftostudio.skyforce.jet.JetEntity;
import com.craftostudio.skyforce.jet.JetType;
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
 * Continuous jet whine following one jet. Every client runs one per nearby jet, so all players hear it.
 * Pitch and volume follow power, speed and afterburner, scaled per jet type (JetType.soundPitch / soundVolume).
 */
public class JetEngineSound extends AbstractTickableSoundInstance {
    private static final int RANGE = 128;  // blocks; overrides sounds.json so a jet is heard from afar
    private static final Map<JetEntity, JetEngineSound> PLAYING = new HashMap<>();

    private final JetEntity jet;
    private final JetType type;
    private int quietTicks;

    private JetEngineSound(JetEntity jet) {
        super(SkySounds.JET_ENGINE.get(), jet.getSoundSource(), SoundInstance.createUnseededRandom());
        this.jet = jet;
        this.type = jet.getJetType();
        looping = true;
        delay = 0;
        volume = 0.05f;
        pitch = 0.7f * type.soundPitch;
        x = jet.getX();
        y = jet.getY() + type.nozzleY();
        z = jet.getZ();
    }

    /** Starts a loop for every running jet in range that has none (also restarts loops the engine dropped). */
    static void tickAll(Minecraft mc) {
        if (mc.level.getGameTime() % 5 != 0) {
            return;
        }
        SoundManager sounds = mc.getSoundManager();
        Vec3 camera = mc.gameRenderer.getMainCamera().getPosition();
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (entity instanceof JetEntity jet && !jet.isRemoved() && jet.getEnginePower() > 0.02f
                    && jet.distanceToSqr(camera) < (double) RANGE * RANGE) {
                JetEngineSound sound = PLAYING.get(jet);
                if (sound == null || sound.isStopped() || !sounds.isActive(sound)) {
                    sound = new JetEngineSound(jet);
                    PLAYING.put(jet, sound);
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
        if (jet.isRemoved()) {
            stop();
            return;
        }
        float power = jet.getEnginePower();
        quietTicks = power < 0.02f ? quietTicks + 1 : 0;
        Vec3 camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        if (quietTicks > 40 || jet.distanceToSqr(camera) > (RANGE + 16.0) * (RANGE + 16.0)) {
            stop();  // frees the streaming channel; tickAll restarts it when needed
            return;
        }

        boolean afterburner = jet.isAfterburnerActive();
        float speed = (float) jet.visualSpeed;
        x = jet.getX();
        y = jet.getY() + type.nozzleY();
        z = jet.getZ();
        volume = Mth.clamp(power * (afterburner ? 1.0f : 0.7f) * type.soundVolume, 0.0f, 1.0f) * CockpitMuffle.factor(jet);
        pitch = Mth.clamp((0.6f + 0.45f * power + 0.06f * speed + (afterburner ? 0.12f : 0.0f)) * type.soundPitch, 0.5f, 2.0f);
    }
}
