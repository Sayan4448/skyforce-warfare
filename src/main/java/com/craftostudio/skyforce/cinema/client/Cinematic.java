package com.craftostudio.skyforce.cinema.client;

import java.util.List;

/** An ordered list of shots played by {@link CinematicDirector}. */
public final class Cinematic {
    final List<Shot> shots;

    private Cinematic(List<Shot> shots) {
        if (shots.isEmpty()) throw new IllegalArgumentException("a cinematic needs at least one shot");
        this.shots = List.copyOf(shots);
    }

    public static Cinematic of(Shot... shots) {
        return new Cinematic(List.of(shots));
    }

    public static Cinematic of(List<Shot> shots) {
        return new Cinematic(shots);
    }
}
