package com.craftostudio.skyforce.orbital.client;

import com.craftostudio.skyforce.orbital.OrbitalTimeline;
import net.minecraft.world.phys.Vec3;

/** Client copy of one orbital strike's visual state, fed by OrbitalVisualMessage (no entity needed). */
public final class OrbitalVisual {
    /** No message for this many client ticks: the server stopped ticking the strike (outside simulation): freeze. */
    static final int FREEZE_AFTER = 15;
    /** No message for this long: drop it. */
    static final int DROP_AFTER = 200;

    public final int id;
    public double x, y, z;
    public float radius;
    public OrbitalTimeline timeline;
    /** Local age counter, re-synced from the server when it drifts. */
    int age;
    int sinceSync;

    OrbitalVisual(int id) {
        this.id = id;
    }

    public int age() {
        return age;
    }

    public boolean frozen() {
        return sinceSync > FREEZE_AFTER;
    }

    /** Smooth age for rendering ({@code partialTick} in 0..1); a frozen strike does not move on. */
    public float renderAge(float partialTick) {
        return frozen() ? age : age + partialTick;
    }

    public Vec3 position() {
        return new Vec3(x, y, z);
    }

    public boolean finished() {
        return age >= timeline.fadeEnd + 2;
    }
}
