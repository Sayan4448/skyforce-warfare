package com.craftostudio.skyforce.cinema.client;

import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/**
 * One shot of a {@link Cinematic}. Time {@code t} is in ticks since the shot started (render time includes the partial
 * tick). A shot ends at {@link #maxTicks()} or earlier when {@link #tick} says so (events: bomb released, impact...).
 */
public interface Shot {
    /** Hard cap, in ticks. */
    int maxTicks();

    /** Client tick while this shot plays ({@code t} = whole ticks since its start); true = finished now. */
    default boolean tick(int t) {
        return false;
    }

    /** Fills the camera for render time {@code t}; {@code partialTick} is the frame's partial tick (entity interpolation). */
    void camera(float t, float partialTick, CameraState out);

    /** Non-null: this shot draws its own scene over the whole screen instead of showing the world (space). */
    @Nullable
    default SceneRenderer scene() {
        return null;
    }

    /** Line shown under the top letterbox bar, or null. */
    @Nullable
    default Component caption() {
        return null;
    }

    /** Colour (RGB) of the fade into this shot, and its length in ticks (0 = hard cut). */
    default int fadeInColor() {
        return 0x000000;
    }

    default int fadeInTicks() {
        return 5;
    }

    /** Colour (RGB) of the fade out of this shot before the next one starts, and its length in ticks. */
    default int fadeOutColor() {
        return 0x000000;
    }

    default int fadeOutTicks() {
        return 4;
    }
}
