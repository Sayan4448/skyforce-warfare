package com.craftostudio.skyforce.space.cannon.client;

/**
 * Smooth local copy of a server effect's age, fed by its far visual messages (same idea as the V4 orbital visual
 * clock): it learns how many effect ticks pass per client tick (below 1 when the server TPS drops), eases drift out
 * without ever running backwards, and never runs more than one sync period past the last message (it holds there if
 * messages stop). {@link #release()} makes it free-running (one tick per client tick) for the aftermath of an effect
 * whose server side is gone. Shared by the plasma ball and the meteor visuals.
 */
public final class SyncClock {
    private static final float MIN_RATE = 0.25f, MAX_RATE = 1.0f, RATE_SMOOTHING = 0.35f;

    private final int syncTicks;
    private final float snapDrift, maxLead;
    private float age, step, rate = 1.0f;
    private int serverAge = -1;
    private int sinceSync;
    private boolean free;

    public SyncClock(int syncTicks) {
        this.syncTicks = Math.max(1, syncTicks);
        this.snapDrift = 2.5f * this.syncTicks + 4.0f;
        this.maxLead = this.syncTicks + 2.0f;
    }

    /** A message carrying the server age. */
    public void sync(int messageAge) {
        int at = Math.max(0, messageAge);
        if (serverAge >= 0 && at > serverAge && sinceSync > 0) {
            float measured = Math.max(MIN_RATE, Math.min(MAX_RATE, (at - serverAge) / (float) sinceSync));
            rate += (measured - rate) * RATE_SMOOTHING;
        }
        if (serverAge < 0 || Math.abs(at - age) > snapDrift) {
            age = at;
            step = 0.0f;
        }
        serverAge = at;
        sinceSync = 0;
    }

    /**
     * One client tick (not paused): counts the time since the last message (always, so a visual whose messages stopped
     * can be dropped), then moves the clock unless it is {@link #frozen()}. True if it moved.
     */
    public boolean tick() {
        sinceSync++;
        if (free) {
            step = 1.0f;
            age += step;
            return true;
        }
        if (frozen()) {
            step = 0.0f;
            return false;
        }
        float expected = serverAge + Math.min(rate * sinceSync, maxLead);
        float correction = Math.max(-0.5f, Math.min(0.5f, (expected - (age + rate)) * 0.25f));
        float room = Math.max(0.0f, serverAge + maxLead - age);
        step = Math.max(0.0f, Math.min(rate + correction, room));
        age += step;
        return true;
    }

    /** No more messages will come (the server side is gone): run on alone. */
    public void release() {
        free = true;
    }

    public boolean released() {
        return free;
    }

    /** Client ticks since the last message. */
    public int sinceSync() {
        return sinceSync;
    }

    /** No message for about two sync periods: the server stopped ticking the effect (out of simulation distance). */
    public boolean frozen() {
        return !free && sinceSync > 2.0f * syncTicks / rate + 5.0f;
    }

    public int age() {
        return (int) age;
    }

    public float ageF() {
        return age;
    }

    /** Smooth age for rendering ({@code partialTick} 0..1). */
    public float renderAge(float partialTick) {
        return frozen() ? age : age + step * partialTick;
    }
}
