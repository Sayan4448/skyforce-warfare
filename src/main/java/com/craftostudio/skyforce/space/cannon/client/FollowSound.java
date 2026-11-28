package com.craftostudio.skyforce.space.cannon.client;

import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * Client sound that follows a moving visual (the falling plasma ball, the meteor): a server sound cannot move, and the
 * virtual path of these weapons is only known to the clients. It fades in, stops when {@code alive} turns false, and
 * carries as far as {@code volume} x the sounds.json attenuation distance.
 */
public final class FollowSound extends AbstractTickableSoundInstance {
    private final Supplier<Vec3> position;
    private final BooleanSupplier alive;
    private final float full;
    private final int fadeTicks;
    private int ticks;

    public FollowSound(SoundEvent sound, SoundSource source, float volume, float pitch, int fadeTicks,
                       Supplier<Vec3> position, BooleanSupplier alive) {
        super(sound, source, RandomSource.create());
        this.position = position;
        this.alive = alive;
        this.full = volume;
        this.fadeTicks = Math.max(1, fadeTicks);
        this.pitch = pitch;
        this.volume = volume / this.fadeTicks;
        this.attenuation = SoundInstance.Attenuation.LINEAR;
        this.looping = false;
        this.relative = false;
        move();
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
