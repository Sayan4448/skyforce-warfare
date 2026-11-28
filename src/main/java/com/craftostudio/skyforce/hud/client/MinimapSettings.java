package com.craftostudio.skyforce.hud.client;

import com.craftostudio.skyforce.SkyForce;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Client-only minimap preference (small / large / hidden), kept in a static and saved in
 * {@code config/skyforce-minimap.properties} so it survives restarts. Never synced, never read by the server.
 */
final class MinimapSettings {
    private static final String FILE = "skyforce-minimap.properties";
    private static final String KEY = "mode";

    private static MinimapMode mode;

    static MinimapMode mode() {
        if (mode == null) mode = load();
        return mode;
    }

    static void set(MinimapMode newMode) {
        mode = newMode;
        save(newMode);
    }

    private static Path file() {
        return FMLPaths.CONFIGDIR.get().resolve(FILE);
    }

    private static MinimapMode load() {
        try {
            Path path = file();
            if (!Files.isRegularFile(path)) return MinimapMode.SMALL;
            Properties props = new Properties();
            try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
                props.load(reader);
            }
            return MinimapMode.byId(props.getProperty(KEY), MinimapMode.SMALL);
        } catch (IOException | RuntimeException e) {
            SkyForce.LOGGER.warn("SkyForce minimap: could not read {} ({}), using the small map", FILE, e.toString());
            return MinimapMode.SMALL;
        }
    }

    private static void save(MinimapMode value) {
        try {
            Properties props = new Properties();
            props.setProperty(KEY, value.id);
            try (Writer writer = Files.newBufferedWriter(file(), StandardCharsets.UTF_8)) {
                props.store(writer, "SkyForce minimap: small, large or hidden (key M aboard a SkyForce vehicle)");
            }
        } catch (IOException | RuntimeException e) {
            SkyForce.LOGGER.warn("SkyForce minimap: could not save {} ({})", FILE, e.toString());
        }
    }

    private MinimapSettings() {}
}
