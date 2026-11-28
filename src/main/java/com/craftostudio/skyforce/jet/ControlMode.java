package com.craftostudio.skyforce.jet;

/**
 * Client-side flight control mode. Plain static state so common code (the entity) can read it
 * without touching client classes; only the client key handler writes it.
 */
public final class ControlMode {
    /** false = keyboard flight (V3 default), true = optional mouse arcade (the jet steers toward the view), key V. */
    public static boolean mouseAim = false;

    private ControlMode() {}
}
