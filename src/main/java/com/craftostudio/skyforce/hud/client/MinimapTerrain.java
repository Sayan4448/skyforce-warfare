package com.craftostudio.skyforce.hud.client;

import com.craftostudio.skyforce.SkyForce;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * Top-down terrain texture of the minimap: one texel per block, 512 x 512 texels, addressed toroidally by world
 * coordinates (texel = floorMod(block, 512)), so it never has to be shifted while the vehicle moves; the GUI samples
 * it with GL_REPEAT. Filled one 16 x 16 chunk at a time on the client tick (nearest chunks first, a few per tick,
 * time-capped), each chunk uploaded as a 16 x 16 sub-image. A rolling cursor then re-checks painted chunks every few
 * seconds so craters show up: in normal dimensions a chunk is repainted only when its surface heights (WORLD_SURFACE
 * heightmap, a cheap read) or its north / west neighbours' loaded state changed, so a finished map costs almost nothing
 * per tick; under a ceiling (no usable heightmap) one chunk is repainted every few ticks at most.
 * Colours: block MapColor of the WORLD_SURFACE heightmap, relief shading from the north / west height difference plus a
 * light altitude tint, water darkened by depth. Render thread only.
 */
final class MinimapTerrain {
    static final int SLOTS = 32;                  // chunk slots per side
    static final int SIZE = SLOTS * 16;           // texels (= blocks) per side
    static final ResourceLocation TEXTURE = new ResourceLocation(SkyForce.MOD_ID, "dynamic/minimap_terrain");

    private static final int MAX_CHUNK_RADIUS = 9;            // large map: 128 blocks + the chunk the vehicle is in
    private static final int BUDGET = 8;                      // chunks painted per tick
    private static final int CEILING_BUDGET = 2;              // Nether-like dimensions scan columns: fewer per tick
    private static final int REFRESH_MAX = 2;                 // rolling repaints per tick (from the same budget)
    private static final int REFRESH_SCAN = 32;               // spiral entries the refresh cursor visits per tick
    private static final int REFRESH_CHECKS = 6;              // heightmap checks per tick (256 cheap reads each)
    private static final int CEILING_REFRESH_INTERVAL = 4;    // under a ceiling: one repaint every 4 ticks at most
    private static final int MAX_BLANKS = 24;                 // stale slots blanked per tick past the budget
    private static final int RETRY_TICKS = 20;                // re-check an unloaded chunk after 1 s
    private static final int REFRESH_TICKS = 100;             // repaint a loaded chunk at most every 5 s
    private static final long TIME_BUDGET_NS = 1_500_000L;    // never spend more than ~1.5 ms per tick
    private static final int CEILING_SCAN = 48;               // blocks scanned down from the vehicle under a ceiling
    private static final long EMPTY = Long.MIN_VALUE;

    // NativeImage pixels are ABGR
    private static final int UNKNOWN = abgr(0x161B21);        // not loaded yet
    private static final int VOID = abgr(0x07080B);           // no block in the column

    /** Chunk offsets around the vehicle, nearest first, and the squared chunk radius each one needs. */
    private static final int[] SPIRAL_DX, SPIRAL_DZ, SPIRAL_NEED;

    private static final long[] SLOT_CHUNK = new long[SLOTS * SLOTS];
    private static final long[] SLOT_TICK = new long[SLOTS * SLOTS];
    private static final boolean[] SLOT_LOADED = new boolean[SLOTS * SLOTS];
    /** Surface signature of the chunk as last painted (normal dimensions only), see {@link #surfaceHash}. */
    private static final long[] SLOT_HASH = new long[SLOTS * SLOTS];
    private static final int[] HEIGHTS = new int[16 * 16];
    private static final BlockPos.MutableBlockPos POS = new BlockPos.MutableBlockPos();

    private static DynamicTexture texture;
    private static NativeImage image;
    private static boolean failed;
    private static ClientLevel level;
    private static int cursor;
    private static boolean bound;

    static {
        List<int[]> offsets = new ArrayList<>();
        for (int dx = -MAX_CHUNK_RADIUS; dx <= MAX_CHUNK_RADIUS; dx++) {
            for (int dz = -MAX_CHUNK_RADIUS; dz <= MAX_CHUNK_RADIUS; dz++) {
                // The vehicle can sit anywhere in its chunk: a chunk is needed when its nearest edge is within the radius.
                int ex = Math.max(0, Math.abs(dx) - 1), ez = Math.max(0, Math.abs(dz) - 1);
                int need = ex * ex + ez * ez;
                if (need <= MAX_CHUNK_RADIUS * MAX_CHUNK_RADIUS) offsets.add(new int[]{dx, dz, need});
            }
        }
        offsets.sort(Comparator.comparingInt(o -> o[0] * o[0] + o[1] * o[1]));
        SPIRAL_DX = new int[offsets.size()];
        SPIRAL_DZ = new int[offsets.size()];
        SPIRAL_NEED = new int[offsets.size()];
        for (int i = 0; i < offsets.size(); i++) {
            SPIRAL_DX[i] = offsets.get(i)[0];
            SPIRAL_DZ[i] = offsets.get(i)[1];
            SPIRAL_NEED[i] = offsets.get(i)[2];
        }
        Arrays.fill(SLOT_CHUNK, EMPTY);
    }

    static boolean ready() {
        return texture != null;
    }

    static int textureId() {
        return texture.getId();
    }

    /** Forget the level (logout): the cache is wiped when the next level shows up. */
    static void forgetLevel() {
        level = null;
    }

    /** Paints a few chunks around {@code anchor} for a map of {@code radius} blocks. Client tick, render thread. */
    static void tick(ClientLevel lvl, Entity anchor, int radius) {
        if (!ensureTexture()) return;
        if (lvl != level) {
            level = lvl;
            clearAll();
        }
        long start = System.nanoTime();
        long now = lvl.getGameTime();
        int pcx = Mth.floor(anchor.getX()) >> 4, pcz = Mth.floor(anchor.getZ()) >> 4;
        int chunkRadius = Math.min(MAX_CHUNK_RADIUS, (radius + 15) >> 4);
        int limit = chunkRadius * chunkRadius;
        boolean ceiling = lvl.dimensionType().hasCeiling();
        int budget = ceiling ? CEILING_BUDGET : BUDGET;
        int anchorY = Mth.floor(anchor.getY());
        bound = false;

        // 1. Chunks missing from the texture (new area, or an unloaded chunk due for a re-check), nearest first.
        //    Past the budget, slots still holding a far chunk seen earlier (512 blocks away) are blanked, so the map
        //    shows "unknown" rather than wrong terrain until they are painted.
        int built = 0, blanked = 0;
        boolean overTime = false;
        for (int i = 0; i < SPIRAL_DX.length; i++) {
            if (SPIRAL_NEED[i] > limit) continue;
            int cx = pcx + SPIRAL_DX[i], cz = pcz + SPIRAL_DZ[i];
            int slot = slot(cx, cz);
            long key = ChunkPos.asLong(cx, cz);
            if (SLOT_CHUNK[slot] == key && (SLOT_LOADED[slot] || now - SLOT_TICK[slot] < RETRY_TICKS)) continue;
            if (built < budget && !overTime) {
                if (build(lvl, cx, cz, slot, key, now, ceiling, anchorY)) {
                    built++;
                    overTime = System.nanoTime() - start > TIME_BUDGET_NS;
                }
            } else if (SLOT_CHUNK[slot] != key && SLOT_CHUNK[slot] != EMPTY) {
                blank(slot, key, cx, cz, now);
                if (++blanked >= MAX_BLANKS) break;
            }
        }
        if (overTime) return;

        // 2. Rolling refresh of what is already painted (explosions, digging), with what is left of the budget.
        //    Normal dimensions: a due chunk is repainted only if its surface signature changed (heightmap read only).
        //    Under a ceiling the heightmap is the roof, so it cannot tell: one plain repaint every few ticks, and only
        //    once the fill is done for this tick.
        int refreshes = ceiling
                ? (built == 0 && now % CEILING_REFRESH_INTERVAL == 0 ? 1 : 0)
                : Math.min(REFRESH_MAX, budget - built);
        int checks = REFRESH_CHECKS;
        for (int n = 0; n < REFRESH_SCAN && refreshes > 0 && checks > 0; n++) {
            cursor = (cursor + 1) % SPIRAL_DX.length;
            if (SPIRAL_NEED[cursor] > limit) continue;
            int cx = pcx + SPIRAL_DX[cursor], cz = pcz + SPIRAL_DZ[cursor];
            int slot = slot(cx, cz);
            long key = ChunkPos.asLong(cx, cz);
            if (SLOT_CHUNK[slot] != key || !SLOT_LOADED[slot] || now - SLOT_TICK[slot] < REFRESH_TICKS) continue;
            if (!ceiling) {
                checks--;
                LevelChunk chunk = lvl.getChunkSource().getChunk(cx, cz, ChunkStatus.FULL, false);
                if (chunk != null && surfaceHash(lvl, chunk, cx, cz) == SLOT_HASH[slot]) {
                    SLOT_TICK[slot] = now; // unchanged: check again in REFRESH_TICKS
                    continue;
                }
            }
            if (build(lvl, cx, cz, slot, key, now, ceiling, anchorY)) {
                refreshes--;
                if (System.nanoTime() - start > TIME_BUDGET_NS) return;
            }
        }
    }

    private static int slot(int cx, int cz) {
        return ((cx & (SLOTS - 1)) << 5) | (cz & (SLOTS - 1));
    }

    /** Marks a slot as "this chunk, not painted yet" (dark), due for painting on the next tick. */
    private static void blank(int slot, long key, int cx, int cz, long now) {
        int tx = (cx & (SLOTS - 1)) << 4, tz = (cz & (SLOTS - 1)) << 4;
        SLOT_CHUNK[slot] = key;
        SLOT_LOADED[slot] = false;
        SLOT_TICK[slot] = now - RETRY_TICKS;
        image.fillRect(tx, tz, 16, 16, UNKNOWN);
        upload(tx, tz);
    }

    private static void upload(int tx, int tz) {
        if (!bound) {
            texture.bind();
            bound = true;
        }
        image.upload(0, tx, tz, tx, tz, 16, 16, false, false, false, false);
    }

    /** Paints and uploads one chunk; false when nothing had to be done (chunk still not loaded). */
    private static boolean build(ClientLevel lvl, int cx, int cz, int slot, long key, long now, boolean ceiling, int anchorY) {
        LevelChunk chunk = lvl.getChunkSource().getChunk(cx, cz, ChunkStatus.FULL, false);
        int tx = (cx & (SLOTS - 1)) << 4, tz = (cz & (SLOTS - 1)) << 4;
        boolean alreadyUnknown = SLOT_CHUNK[slot] == key && !SLOT_LOADED[slot];
        SLOT_CHUNK[slot] = key;
        SLOT_TICK[slot] = now;
        if (chunk == null) {
            SLOT_LOADED[slot] = false;
            if (alreadyUnknown) return false;
            image.fillRect(tx, tz, 16, 16, UNKNOWN);
        } else {
            SLOT_LOADED[slot] = true;
            paint(lvl, chunk, cx, cz, tx, tz, ceiling, anchorY);
            if (!ceiling) SLOT_HASH[slot] = surfaceHash(lvl, chunk, cx, cz);
        }
        upload(tx, tz);
        return true;
    }

    /**
     * Signature of what the painted chunk depends on and can change in play: its 256 surface heights, and whether the
     * north / west neighbours (edge shading) are loaded. A crater or a dug hole changes the heights. A block swapped at
     * the same height (dirt to stone) does not, and keeps its old colour until the chunk is painted again.
     */
    private static long surfaceHash(ClientLevel lvl, LevelChunk chunk, int cx, int cz) {
        long h = 1125899906842597L;
        for (int lz = 0; lz < 16; lz++) {
            for (int lx = 0; lx < 16; lx++) h = 31 * h + chunk.getHeight(Heightmap.Types.WORLD_SURFACE, lx, lz);
        }
        boolean north = lvl.getChunkSource().getChunk(cx, cz - 1, ChunkStatus.FULL, false) != null;
        boolean west = lvl.getChunkSource().getChunk(cx - 1, cz, ChunkStatus.FULL, false) != null;
        return h * 4 + (north ? 2 : 0) + (west ? 1 : 0);
    }

    private static void paint(ClientLevel lvl, LevelChunk chunk, int cx, int cz, int tx, int tz, boolean ceiling, int anchorY) {
        LevelChunk north = ceiling ? null : lvl.getChunkSource().getChunk(cx, cz - 1, ChunkStatus.FULL, false);
        LevelChunk west = ceiling ? null : lvl.getChunkSource().getChunk(cx - 1, cz, ChunkStatus.FULL, false);
        int minY = lvl.getMinBuildHeight();
        int sea = lvl.getSeaLevel();
        int baseX = cx << 4, baseZ = cz << 4;
        for (int lz = 0; lz < 16; lz++) {
            for (int lx = 0; lx < 16; lx++) {
                int wx = baseX + lx, wz = baseZ + lz;
                int h = ceiling ? ceilingTop(chunk, wx, wz, anchorY, minY) : chunk.getHeight(Heightmap.Types.WORLD_SURFACE, lx, lz);
                int color = VOID;
                if (h >= minY) {
                    BlockState state = chunk.getBlockState(POS.set(wx, h, wz));
                    MapColor mapColor = state.getMapColor(lvl, POS);
                    // Glass, barriers... have no map colour: look through them (a few blocks at most).
                    for (int guard = 0; mapColor == MapColor.NONE && h > minY && guard < 6; guard++) {
                        h--;
                        state = chunk.getBlockState(POS.set(wx, h, wz));
                        mapColor = state.getMapColor(lvl, POS);
                    }
                    if (mapColor == MapColor.WATER) {
                        color = water(chunk, wx, h, wz, minY);
                    } else if (mapColor != MapColor.NONE) {
                        int hn = lz > 0 ? HEIGHTS[(lz - 1) * 16 + lx] : neighbourHeight(north, wx, wz - 1, h);
                        int hw = lx > 0 ? HEIGHTS[lz * 16 + lx - 1] : neighbourHeight(west, wx - 1, wz, h);
                        color = shade(mapColor.col, (h - hn) + (h - hw), h - sea);
                    }
                }
                HEIGHTS[lz * 16 + lx] = h;
                image.setPixelRGBA(tx + lx, tz + lz, color);
            }
        }
    }

    private static int neighbourHeight(LevelChunk chunk, int wx, int wz, int fallback) {
        return chunk == null ? fallback : chunk.getHeight(Heightmap.Types.WORLD_SURFACE, wx & 15, wz & 15);
    }

    /** Under a ceiling (Nether): first solid block below the vehicle instead of the bedrock roof. */
    private static int ceilingTop(LevelChunk chunk, int wx, int wz, int anchorY, int minY) {
        int y = Math.min(anchorY, chunk.getHeight(Heightmap.Types.WORLD_SURFACE, wx & 15, wz & 15));
        for (int i = 0; i < CEILING_SCAN && y >= minY; i++, y--) {
            if (!chunk.getBlockState(POS.set(wx, y, wz)).isAir()) return y;
        }
        return minY - 1;
    }

    /** Light from the north-west: slopes facing it are brighter; higher ground slightly lighter. */
    private static int shade(int rgb, int slope, int aboveSea) {
        float f = 1.0f + Mth.clamp(slope, -4, 4) * 0.06f + Mth.clamp(aboveSea / 96.0f, -1.0f, 1.0f) * 0.10f;
        return scaled(rgb, f);
    }

    /** Water darkens with depth (up to 12 blocks), with a light checker in the mid depths like vanilla maps. */
    private static int water(LevelChunk chunk, int wx, int h, int wz, int minY) {
        int depth = 1;
        while (depth < 12 && h - depth >= minY && !chunk.getBlockState(POS.set(wx, h - depth, wz)).getFluidState().isEmpty()) {
            depth++;
        }
        float f = 1.10f - depth * 0.045f;
        if (depth >= 4 && depth <= 8 && ((wx + wz) & 1) == 0) f -= 0.05f;
        return scaled(MapColor.WATER.col, f);
    }

    private static int scaled(int rgb, float f) {
        int r = Mth.clamp((int) (((rgb >> 16) & 0xFF) * f), 0, 255);
        int g = Mth.clamp((int) (((rgb >> 8) & 0xFF) * f), 0, 255);
        int b = Mth.clamp((int) ((rgb & 0xFF) * f), 0, 255);
        return 0xFF000000 | b << 16 | g << 8 | r;
    }

    private static int abgr(int rgb) {
        return scaled(rgb, 1.0f);
    }

    private static boolean ensureTexture() {
        if (texture != null) return true;
        if (failed) return false;
        try {
            image = new NativeImage(NativeImage.Format.RGBA, SIZE, SIZE, false);
            image.fillRect(0, 0, SIZE, SIZE, UNKNOWN);
            texture = new DynamicTexture(image); // uploads the whole image once
            Minecraft.getInstance().getTextureManager().register(TEXTURE, texture);
            texture.bind();
            // The GUI samples past the texture edge on purpose (toroidal addressing).
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL11.GL_REPEAT);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL11.GL_REPEAT);
            Arrays.fill(SLOT_CHUNK, EMPTY);
            return true;
        } catch (RuntimeException e) {
            failed = true;
            texture = null;
            SkyForce.LOGGER.error("SkyForce minimap: could not create the terrain texture, terrain disabled", e);
            return false;
        }
    }

    private static void clearAll() {
        Arrays.fill(SLOT_CHUNK, EMPTY);
        Arrays.fill(SLOT_LOADED, false);
        image.fillRect(0, 0, SIZE, SIZE, UNKNOWN);
        texture.upload();
        cursor = 0;
    }

    private MinimapTerrain() {}
}
