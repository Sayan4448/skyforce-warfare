package com.craftostudio.skyforce.space.blackhole.client;

import net.minecraft.util.Mth;

/**
 * Smooth local copy of a server effect's age, fed by its far-visual messages (same scheme as the V4 orbital visual):
 * it learns the server pace (below 1 tick per client tick when the server TPS drops), eases drift out without ever
 * running backwards, never runs more than one sync period past the last message, and jumps only on a big gap (first
 * message, reload, long stall). Used by the black hole and mothership visuals and their cinematics.
 */
public final class FxClock {
    private static final float MIN_RATE = 0.25f, MAX_RATE = 1.0f, RATE_SMOOTHING = 0.35f;

    private final int syncTicks;
    private final float snapDrift, maxLead;
    private float age, step, rate = 1.0f;
    private int serverAge = -1;
    private int sinceSync;

    /** {@code syncTicks}: server ticks between two messages. */
    public FxClock(int syncTicks) {
        this.syncTicks = Math.max(1, syncTicks);
        this.snapDrift = 2.5f * this.syncTicks + 4.0f;
        this.maxLead = this.syncTicks + 2.0f;
    }

    /** A message carrying the server age. */
    public void sync(int messageAge) {
        int at = Math.max(0, messageAge);
        if (serverAge >= 0 && at > serverAge && sinceSync > 0) {
            float measured = Mth.clamp((at - serverAge) / (float) sinceSync, MIN_RATE, MAX_RATE);
            rate = Mth.lerp(RATE_SMOOTHING, rate, measured);
        }
        if (serverAge < 0 || Math.abs(at - age) > snapDrift) {
            age = at;
            step = 0.0f;
        }
        serverAge = Math.max(serverAge, at);
        sinceSync = 0;
    }

    /** One client tick (not paused). */
    public void tick() {
        sinceSync++;
        if (frozen()) {
            step = 0.0f;
            return;
        }
        float expected = serverAge + Math.min(rate * sinceSync, maxLead);
        float correction = Mth.clamp((expected - (age + rate)) * 0.25f, -0.5f, 0.5f);
        float room = Math.max(0.0f, serverAge + maxLead - age);
        step = Mth.clamp(rate + correction, 0.0f, room);
        age += step;
    }

    /** No message for about two sync periods: the server stopped ticking the effect (outside simulation distance). */
    public boolean frozen() {
        return sinceSync > 2.0f * syncTicks / rate + 5.0f;
    }

    /** Client ticks since the last message. */
    public int sinceSync() {
        return sinceSync;
    }

    /** Whole age. */
    public int age() {
        return (int) age;
    }

    /** Smooth age for rendering ({@code partialTick} 0..1). */
    public float render(float partialTick) {
        return age + step * partialTick;
    }
}
