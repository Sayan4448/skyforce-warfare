package com.craftostudio.skyforce.hud.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;

/** V8: public view of the minimap terrain texture for other GUIs (the launcher screen). Render thread only. */
public final class MinimapTerrainAccess {
    /** Texels (= blocks) per side; the texture repeats (texel = floorMod(block, SIZE)). */
    public static final int SIZE = MinimapTerrain.SIZE;
    /** Blocks around the anchor the terrain cache fills (9 chunks). */
    public static final int REACH = 9 * 16;

    public static void tick(ClientLevel level, Entity anchor) {
        MinimapTerrain.tick(level, anchor, REACH);
    }

    public static boolean ready() {
        return MinimapTerrain.ready();
    }

    public static int textureId() {
        return MinimapTerrain.textureId();
    }

    private MinimapTerrainAccess() {}
}
