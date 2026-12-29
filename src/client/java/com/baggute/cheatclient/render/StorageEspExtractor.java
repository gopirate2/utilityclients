// language: Java, file: StorageEspExtractor.java, target: Fabric 26.2
package com.baggute.cheatclient.render;

import com.baggute.cheatclient.UtilityClient;
import com.baggute.cheatclient.module.render.StorageESP;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

public final class StorageEspExtractor {

    /** Hard cap on cached/drawn boxes: a dense storage room must not stall a frame. */
    private static final int MAX_ENTRIES = 1000;
    /** Chunks inspected per frame while a scan is in progress (bounds the hitch). */
    private static final int CHUNKS_PER_FRAME = 48;
    /** Boxes submitted per frame; the nearest entries win so a dense room stays bounded. */
    private static final int MAX_DRAWN_PER_FRAME = 256;

    private static final List<Entry> found = new ArrayList<>();
    /** Entries of the in-progress scan; swapped into {@link #found} on completion. */
    private static final List<Entry> pending = new ArrayList<>();
    /** In-radius, enabled entries for the current frame (scratch; refilled each frame). */
    private static final List<Entry> visible = new ArrayList<>();
    private static long lastScanNs = 0L;
    private static int lastChunkX = Integer.MIN_VALUE;
    private static int lastChunkZ = Integer.MIN_VALUE;
    private static int lastScanRadius = -1;
    private static net.minecraft.client.multiplayer.ClientLevel lastLevel;
    private static boolean scanning;
    private static BlockPos scanCenter;
    private static int scanRadius, minChunkX, maxChunkX, minChunkZ, maxChunkZ, cursorX, cursorZ;

    private record Entry(BlockPos pos, Block block) {}

    private StorageEspExtractor() {}

    /** Drops every cached entry and scan cursor (disable, world change, tests). */
    public static void reset() {
        found.clear();
        pending.clear();
        visible.clear();
        lastScanNs = 0L;
        lastChunkX = lastChunkZ = Integer.MIN_VALUE;
        lastScanRadius = -1;
        lastLevel = null;
        scanning = false;
        scanCenter = null;
    }

    public static void emitGizmos() {
        if (UtilityClient.moduleManager == null) return;

        StorageESP mod = (StorageESP) UtilityClient.moduleManager.getByName("StorageESP");
        if (mod == null || !mod.isEnabled()) { reset(); return; }

        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) { reset(); return; }
        // Cache entries belong to one world/level: never draw them across a change.
        if (lastLevel != null && lastLevel != mc.level) reset();
        lastLevel = mc.level;

        int radius = (int) mod.getRadius();
        int interval = mod.getScanIntervalMs();
        BlockPos center = mc.player.blockPosition();
        int cx = center.getX() >> 4;
        int cz = center.getZ() >> 4;

        long now = System.nanoTime();
        boolean needScan = radius != lastScanRadius
                || lastScanNs == 0L
                || now - lastScanNs > interval * 1_000_000L
                || cx != lastChunkX
                || cz != lastChunkZ;
        if (needScan && !scanning) beginScan(center, radius, cx, cz);
        if (scanning) advanceScan(mc, mod);

        double radiusSq = (double) radius * radius;
        visible.clear();
        for (Entry e : found) {
            if (e.pos().distSqr(center) > radiusSq) continue;
            // Colour/type enabled flags are read live so a setting toggle takes
            // effect immediately instead of waiting for the next rescan.
            if (mod.getColorFor(e.block()) == 0) continue;
            visible.add(e);
        }
        if (visible.size() > MAX_DRAWN_PER_FRAME) {
            // Bound the 12-lines-per-entry submission cost to the nearest boxes
            // even when the cache holds the full MAX_ENTRIES.
            visible.sort(java.util.Comparator.comparingDouble(e -> e.pos().distSqr(center)));
        }
        int drawn = Math.min(visible.size(), MAX_DRAWN_PER_FRAME);
        for (int i = 0; i < drawn; i++) {
            Entry e = visible.get(i);
            drawBox(e.pos(), mod.getColorFor(e.block()));
        }
    }

    private static void beginScan(BlockPos center, int radius, int cx, int cz) {
        // Build into `pending` and swap on completion: the previous results stay on
        // screen while the incremental scan runs instead of flickering every interval.
        pending.clear();
        scanning = true;
        scanCenter = center.immutable();
        scanRadius = radius;
        minChunkX = (center.getX() - radius) >> 4;
        maxChunkX = (center.getX() + radius) >> 4;
        minChunkZ = (center.getZ() - radius) >> 4;
        maxChunkZ = (center.getZ() + radius) >> 4;
        cursorX = minChunkX;
        cursorZ = minChunkZ;
        lastChunkX = cx;
        lastChunkZ = cz;
        lastScanRadius = radius;
    }

    /** Examines a bounded number of chunks per call so a full scan cannot hitch a frame. */
    private static void advanceScan(Minecraft mc, StorageESP mod) {
        int budget = CHUNKS_PER_FRAME;
        while (scanning && budget-- > 0) {
            if (cursorX > maxChunkX) { finishScan(); return; }
            LevelChunk chunk = mc.level.getChunkSource().getChunk(cursorX, cursorZ, false);
            if (chunk != null) collect(chunk, mod);
            if (++cursorZ > maxChunkZ) { cursorZ = minChunkZ; cursorX++; }
        }
    }

    private static void finishScan() {
        found.clear();
        found.addAll(pending);
        pending.clear();
        scanning = false;
        lastScanNs = System.nanoTime();
    }

    private static void collect(LevelChunk chunk, StorageESP mod) {
        for (BlockEntity be : chunk.getBlockEntities().values()) {
            if (pending.size() >= MAX_ENTRIES) { finishScan(); return; }
            BlockPos pos = be.getBlockPos();
            if (Math.abs(pos.getX() - scanCenter.getX()) > scanRadius) continue;
            if (Math.abs(pos.getY() - scanCenter.getY()) > scanRadius) continue;
            if (Math.abs(pos.getZ() - scanCenter.getZ()) > scanRadius) continue;

            Block block = be.getBlockState().getBlock();
            if (mod.getColorFor(block) == 0) continue;
            pending.add(new Entry(pos.immutable(), block));
        }
    }

    private static void drawBox(BlockPos pos, int color) {
        double x0 = pos.getX() + 0.005;
        double y0 = pos.getY() + 0.005;
        double z0 = pos.getZ() + 0.005;
        double x1 = pos.getX() + 0.995;
        double y1 = pos.getY() + 0.995;
        double z1 = pos.getZ() + 0.995;

        line(x0, y0, z0, x1, y0, z0, color);
        line(x1, y0, z0, x1, y0, z1, color);
        line(x1, y0, z1, x0, y0, z1, color);
        line(x0, y0, z1, x0, y0, z0, color);
        line(x0, y1, z0, x1, y1, z0, color);
        line(x1, y1, z0, x1, y1, z1, color);
        line(x1, y1, z1, x0, y1, z1, color);
        line(x0, y1, z1, x0, y1, z0, color);
        line(x0, y0, z0, x0, y1, z0, color);
        line(x1, y0, z0, x1, y1, z0, color);
        line(x1, y0, z1, x1, y1, z1, color);
        line(x0, y0, z1, x0, y1, z1, color);
    }

    private static void line(double x1, double y1, double z1,
                             double x2, double y2, double z2, int color) {
        Gizmos.line(new Vec3(x1, y1, z1), new Vec3(x2, y2, z2), color, 1.5F)
                .setAlwaysOnTop();
    }
}
