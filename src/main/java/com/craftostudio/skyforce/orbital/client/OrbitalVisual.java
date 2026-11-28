package com.craftostudio.skyforce.orbital.client;

import com.craftostudio.skyforce.orbital.OrbitalStrikeEntity;
import com.craftostudio.skyforce.orbital.OrbitalTimeline;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Client copy of one orbital strike's visual state, fed by OrbitalVisualMessage (no entity needed).
 * <p>
 * The age is a smooth local clock that follows the server's pace instead of snapping to each message: it learns how
 * many strike ticks pass per client tick (below 1 when the server TPS drops), eases out any drift without ever running
 * backwards, and never gets more than one sync period ahead of the last message (it holds there if messages stop).
 */
public final class OrbitalVisual {
    /** Server ticks between two messages. */
    static final int SYNC_TICKS = OrbitalStrikeEntity.VISUAL_SYNC_TICKS;
    /** No message for this long: drop it. */
    static final int DROP_AFTER = 200;
    /** Pace bounds, in strike ticks per client tick (0.25 = a 5 TPS server; the server never runs above 20 TPS). */
    private static final float MIN_RATE = 0.25f, MAX_RATE = 1f;
    /** How fast the pace estimate follows a new measure (0..1). */
    private static final float RATE_SMOOTHING = 0.35f;
    /** Further than this from a message (reload, long stall): jump to it instead of easing. */
    private static final float SNAP_DRIFT = 2.5f * SYNC_TICKS;
    /** The clock may run this far past the last message before it waits for the next one. */
    private static final float MAX_LEAD = SYNC_TICKS + 2f;

    public final int id;
    public double x, y, z;
    public float radius;
    public OrbitalTimeline timeline;
    /** Smooth local age, in strike ticks. */
    private float age;
    /** Advance of the last client tick, for render interpolation. */
    private float step;
    /** Estimated strike ticks per client tick. */
    private float rate = 1f;
    /** Age carried by the last message, -1 before the first one. */
    private int serverAge = -1;
    /** Client ticks since the last message. */
    int sinceSync;
    /** Last whole age particles were spawned for (each whole age spawns once, even when the clock runs slow or fast). */
    int particleAge = -1;

    OrbitalVisual(int id) {
        this.id = id;
    }

    /** A message: learn the server pace from it and remember its age (drift is eased out in {@link #advance()}). */
    void sync(int messageAge) {
        int at = Math.max(0, messageAge);
        if (serverAge >= 0 && at > serverAge && sinceSync > 0) {
            float measured = Mth.clamp((at - serverAge) / (float) sinceSync, MIN_RATE, MAX_RATE);
            rate = Mth.lerp(RATE_SMOOTHING, rate, measured);
        }
        if (serverAge < 0 || Math.abs(at - age) > SNAP_DRIFT) {
            age = at;
            step = 0f;
            particleAge = at - 1; // no burst of every skipped tick's particles
        }
        serverAge = at;
        sinceSync = 0;
    }

    /** One client tick (not frozen; {@link #sinceSync} already counts it): moves the clock, never backwards. */
    void advance() {
        float expected = serverAge + Math.min(rate * sinceSync, MAX_LEAD); // the server's age now, as far as we know
        float correction = Mth.clamp((expected - (age + rate)) * 0.25f, -0.5f, 0.5f);
        float room = Math.max(0f, serverAge + MAX_LEAD - age);
        step = Mth.clamp(rate + correction, 0f, room);
        age += step;
    }

    /** Whole age: shots, particles and timeline events. */
    public int age() {
        return (int) age;
    }

    /**
     * No message for about two sync periods (at the measured pace): the server stopped ticking the strike (outside
     * simulation distance): no more particles or motion.
     */
    public boolean frozen() {
        return sinceSync > 2f * SYNC_TICKS / rate + 5f;
    }

    /** Smooth age for rendering ({@code partialTick} in 0..1); a frozen strike does not move on. */
    public float renderAge(float partialTick) {
        return frozen() ? age : age + step * partialTick;
    }

    public Vec3 position() {
        return new Vec3(x, y, z);
    }

    public boolean finished() {
        return age >= timeline.fadeEnd + 2;
    }
}
