package com.craftostudio.skyforce.hud.client;

/** Minimap display sizes, cycled with {@code SkyKeys.MINIMAP} (M): small, large, hidden. */
public enum MinimapMode {
    SMALL("small", 90, 64),
    LARGE("large", 150, 128),
    HIDDEN("hidden", 0, 0);

    private static final MinimapMode[] VALUES = values();

    /** Id saved in the client settings file. */
    final String id;
    /** Nominal diameter in GUI pixels (shrunk on small screens). */
    final int size;
    /** Map radius in blocks. */
    final int radius;

    MinimapMode(String id, int size, int radius) {
        this.id = id;
        this.size = size;
        this.radius = radius;
    }

    MinimapMode next() {
        return VALUES[(ordinal() + 1) % VALUES.length];
    }

    String langKey() {
        return "hud.skyforce.minimap.mode." + id;
    }

    /** English fallback shown if the lang file lacks the key (never a raw key on screen). */
    String fallback() {
        return switch (this) {
            case SMALL -> "small";
            case LARGE -> "large";
            case HIDDEN -> "hidden";
        };
    }

    static MinimapMode byId(String id, MinimapMode fallback) {
        if (id != null) {
            String trimmed = id.trim();
            for (MinimapMode mode : VALUES) {
                if (mode.id.equalsIgnoreCase(trimmed)) return mode;
            }
        }
        return fallback;
    }
}
