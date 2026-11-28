package com.craftostudio.skyforce.jet;

import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;

/**
 * A skyforce aircraft whose local riders get the per-frame cockpit camera (jets and the Frelon; client side in
 * jet.client.CockpitCamera). Common code: nothing here touches a client class.
 * <p>
 * Rider convention while aboard: the player's own rotation is the head's look RELATIVE to the cockpit. Its yaw is the
 * vehicle yaw plus the look-around offset (the vehicle turns it each tick, positionRider), its pitch is the head's own
 * pitch (mouse only, never the vehicle's). The camera adds the vehicle's interpolated attitude every frame.
 * Remote players therefore see the head turned and tilted relative to the seated body, as IA renders riders.
 */
public interface CockpitView {
    /**
     * The camera of this local rider follows the vehicle attitude (keyboard flight, every seat). False: the view is
     * the player's own world look and the vehicle steers toward it (the jets' optional mouse mode).
     */
    boolean cockpitFollows(Entity rider);

    /**
     * Client render thread: the vehicle whose camera is being set up this frame, from the start of the frame until the
     * camera angles are computed. During that window IA's GameRendererMixin (it pivots the eye with the vehicle using
     * the previous frame's camera angles, which made the eye swim in dives) must see no pitch and no roll: the
     * vehicles return 0 from getViewXRot(partial) and getRoll(partial) for it, and CockpitCamera places the eye itself.
     */
    final class Window {
        @Nullable
        private static Entity vehicle;

        public static void open(@Nullable Entity v) {
            vehicle = v;
        }

        public static void close() {
            vehicle = null;
        }

        public static boolean isOpenFor(Entity v) {
            return vehicle == v;
        }

        private Window() {}
    }
}
