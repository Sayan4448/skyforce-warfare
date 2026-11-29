package com.craftostudio.skyforce.space.cannon.client;

import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * Client sound that follows a moving visual (the falling plasma ball, the meteor): a server sound cannot move, and the
 * virtual path of these weapons is only known to the clients. It fades in and stops when {@code alive} turns false.
 * <p>Hearing range: the 1.20.1 sound engine fixes a sound's linear fall-off once, when it starts, from
 * {@code max(volume, 1) x attenuation distance}, and never again (ticks only update gain, pitch and position). A fade-in
 * that starts quiet would therefore pin the range to 1 x the sounds.json distance. So the range is given here in
 * blocks: the resolved sound is swapped for a copy whose attenuation distance is {@code range} (the gain falls linearly
 * to 0 at {@code range} blocks), and the gain stays at most 1 (the engine clamps it there anyway). {@code range} 0 keeps
 * the sounds.json distance.
 */
public final class FollowSound extends AbstractTickableSoundInstance {
    private final Supplier<Vec3> position;
    private final BooleanSupplier alive;
    private final float full;
    private final int fadeTicks, range;
    private int ticks;

    /**
     * @param volume gain once faded in (0-1)
     * @param range  hearing range in blocks (0 = the sounds.json attenuation distance)
     */
    public FollowSound(SoundEvent sound, SoundSource source, float volume, float pitch, int fadeTicks, int range,
                       Supplier<Vec3> position, BooleanSupplier alive) {
        super(sound, source, RandomSource.create());
        this.position = position;
        this.alive = alive;
        this.full = Mth.clamp(volume, 0.0f, 1.0f);
        this.fadeTicks = Math.max(1, fadeTicks);
        this.range = Math.max(0, range);
        this.pitch = pitch;
        this.volume = full / this.fadeTicks;
        this.attenuation = SoundInstance.Attenuation.LINEAR;
        this.looping = false;
        this.relative = false;
        move();
    }

    @Override
    public WeighedSoundEvents resolve(SoundManager manager) {
        WeighedSoundEvents events = super.resolve(manager);
        Sound s = sound;
        // The engine tells the missing / intentionally empty sounds apart by identity: never copy those.
        if (range > 0 && s != null && s != SoundManager.EMPTY_SOUND && s != SoundManager.INTENTIONALLY_EMPTY_SOUND
                && s.getAttenuationDistance() != range) {
            sound = new Sound(s.getLocation().toString(), s.getVolume(), s.getPitch(), s.getWeight(), s.getType(),
                    s.shouldStream(), s.shouldPreload(), range);
        }
        return events;
    }

    /** Loops the sound (a hum) until {@code alive} turns false. */
    public FollowSound looped() {
        this.looping = true;
        this.delay = 0;
        return this;
    }

    private void move() {
        Vec3 p = position.get();
        if (p != null) {
            x = p.x;
            y = p.y;
            z = p.z;
        }
    }

    @Override
    public void tick() {
        if (!alive.getAsBoolean()) {
            stop();
            return;
        }
        ticks++;
        volume = full * Math.min(1.0f, ticks / (float) fadeTicks);
        move();
    }

    @Override
    public boolean canStartSilent() {
        return true; // may start out of range and come closer
    }
}
