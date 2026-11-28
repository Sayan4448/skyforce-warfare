package com.craftostudio.skyforce.jet;

import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;

/**
 * A skyforce aircraft whose local riders get the per-frame cockpit camera (jets and the Frelon; client side in
 * jet.client.CockpitCamera). Common code: nothing here touches a client class.
 * <p>
 * Rider convention while aboard: the player's own rotation stays the WORLD look direction (the screen centre), as on
 * foot and as in V3. Everything that reads it sees where the crosshair points: the vanilla pick (block outline, entity
 * target, bows), the remotes' ray and the strike laser, IA's turret aim, and the server's copy of the player. The look
 * relative to the cockpit, which the mouse turns and the camera rolls with the vehicle, is client state kept by
 * CockpitCamera; every frame it writes the matching world look back into the player. Leaving the vehicle therefore
 * keeps the view direction (only the roll returns to level), and the vehicles never turn their local rider per tick:
 * IA's adaptPlayerRotation is off while a local player rides.
 */
public interface CockpitView {
    /**
     * The camera of this local rider follows the vehicle attitude (keyboard flight, every seat). False: the view is
     * the player's own world look with a level horizon and the vehicle steers toward it (the jets' optional mouse mode).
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
