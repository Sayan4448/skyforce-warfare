package com.craftostudio.skyforce.jet;

/**
 * Client-side flight control mode. Plain static state so common code (the entity) can read it
 * without touching client classes; only the client key handler writes it.
 */
public final class ControlMode {
    /** true = mouse arcade (the jet steers toward the view), false = classic IA keyboard. */
    public static boolean mouseAim = true;

    private ControlMode() {}
}
