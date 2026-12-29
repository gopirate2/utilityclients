package com.baggute.cheatclient.render;

import com.baggute.cheatclient.UtilityClient;
import com.baggute.cheatclient.module.render.ArmorIndicators;
import com.baggute.cheatclient.module.render.HealthIndicators;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

public final class IndicatorExtractor {

    private IndicatorExtractor() {}

    public static void emit(LevelRenderState state) {
        if (UtilityClient.moduleManager == null) return;
        var mc = net.minecraft.client.Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;

        HealthIndicators h = (HealthIndicators) UtilityClient.moduleManager.getByName("HealthIndicators");
        ArmorIndicators a = (ArmorIndicators) UtilityClient.moduleManager.getByName("ArmorIndicators");
        boolean healthOn = h != null && h.isEnabled();
        boolean armorOn = a != null && a.isEnabled();
        // Neither indicator enabled: skip the candidate list and the entity scan.
        if (!healthOn && !armorOn) return;
        Vec3 cam = state.cameraRenderState.pos;
        float partialTick = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);

        // distanceToSqr() is squared, so the limit has to be squared as well.
        double maxRangeSq = maxRangeSq(h, a);

        // Bounded: only the nearest few entities get indicators, so a crowd of mobs
        // cannot submit tens of thousands of gizmo rects in a single frame.
        java.util.List<LivingEntity> candidates = new java.util.ArrayList<>();
        for (var e : mc.level.entitiesForRendering()) {
            if (!(e instanceof LivingEntity le) || e == mc.player) continue;
            if (le.distanceToSqr(cam) > maxRangeSq) continue;
            candidates.add(le);
        }
        if (candidates.size() > MAX_ENTITIES_PER_FRAME) {
            candidates.sort(java.util.Comparator.comparingDouble(e -> e.distanceToSqr(cam)));
            candidates = candidates.subList(0, MAX_ENTITIES_PER_FRAME);
        }
        quadsRemaining = MAX_QUADS_PER_FRAME;
        frameBudgetActive = true;
        try {
            for (LivingEntity le : candidates) {
                double distSq = le.distanceToSqr(cam);
                Vec3 position = le.getPosition(partialTick);
                double y = position.y + le.getBbHeight() + 0.15;

                if (healthOn && (!h.playersOnly.get() || le instanceof Player) && distSq <= h.getRange() * h.getRange()) {
                    hearts(new Vec3(position.x, y + .6, position.z), state.cameraRenderState.orientation,
                            le.getHealth(), le.getMaxHealth(), le.getAbsorptionAmount(), h.getScale(), h.getColor());
                }

                if (armorOn && (!a.playersOnly.get() || le instanceof Player) && distSq <= a.getRange() * a.getRange()) {
                    icons(new Vec3(position.x, y + .2, position.z), state.cameraRenderState.orientation,
                            le.getArmorValue(), 20, 0, a.getScale(), a.getColor(), ARMOR_RUNS);
                }
            }
        } finally {
            frameBudgetActive = false;
        }
    }

    private static final int MAX_ENTITIES_PER_FRAME = 24;
    /**
     * Global per-frame ceiling on emitted indicator quads (one icon is ~15 quads).
     * A full health + absorption bar is ~900 quads, so 2048 keeps a few entities
     * readable while bounding the worst case regardless of crowd size. Must stay
     * above the ActivationChecks fixture (168 quads for an 11-icon heart bar).
     */
    private static final int MAX_QUADS_PER_FRAME = 2048;
    private static int quadsRemaining = MAX_QUADS_PER_FRAME;
    private static boolean frameBudgetActive;

    private static double maxRangeSq(HealthIndicators h, ArmorIndicators a) {
        double range = 0;
        if (h != null && h.isEnabled()) range = h.getRange();
        if (a != null && a.isEnabled()) range = Math.max(range, a.getRange());
        return range * range;
    }

    // Minecraft-style pixel heart silhouette, empty border plus full/half colored interiors.
    private static final String[] HEART = {".##.##.", "#######", "#######", ".#####.", "..###..", "...#..."};
    private static final String[] ARMOR = {"##...##", "#######", ".#####.", ".#####.", ".#####.", ".#####."};
    private record Run(int py, int x0, int x1, boolean edge) {}
    private static final Run[] HEART_RUNS = runs(HEART);
    private static final Run[] ARMOR_RUNS = runs(ARMOR);

    /** Splits each row into runs of same-kind pixels (edge or interior). */
    private static Run[] runs(String[] shape) {
        java.util.List<Run> out = new java.util.ArrayList<>();
        for (int py = 0; py < shape.length; py++) {
            String row = shape[py];
            int px = 0;
            while (px < row.length()) {
                if (row.charAt(px) == '.') { px++; continue; }
                boolean edge = isEdge(shape, py, px);
                int start = px;
                while (px + 1 < row.length() && row.charAt(px + 1) != '.'
                        && isEdge(shape, py, px + 1) == edge) px++;
                out.add(new Run(py, start, px, edge));
                px++;
            }
        }
        return out.toArray(new Run[0]);
    }

    private static boolean isEdge(String[] shape, int py, int px) {
        return py == 0 || py == shape.length - 1 || px == 0 || px == 6
                || (px > 0 && shape[py].charAt(px - 1) == '.')
                || (px < 6 && shape[py].charAt(px + 1) == '.')
                || (py > 0 && shape[py - 1].charAt(px) == '.')
                || (py + 1 < shape.length && shape[py + 1].charAt(px) == '.');
    }

    public static void hearts(Vec3 origin, org.joml.Quaternionf orientation, float health, float maximum,
                              float absorption, double scale, int color) {
        icons(origin, orientation, health, maximum, absorption, scale, color, HEART_RUNS);
    }
    private static void icons(Vec3 origin, org.joml.Quaternionf orientation, float health, float maximum,
                              float absorption, double scale, int color, Run[] runs) {
        if (!Float.isFinite(health) || !Float.isFinite(maximum) || !Float.isFinite(absorption)
                || !Double.isFinite(scale) || scale <= 0) return;
        // Direct calls (tests, other renderers) get their own full budget; only
        // emit() shares one budget across all entities in a frame.
        if (!frameBudgetActive) quadsRemaining = MAX_QUADS_PER_FRAME;
        int normal = Math.max(1, Math.min(100, (int) Math.ceil(maximum / 2)));
        int extra = Math.max(0, Math.min(20, (int) Math.ceil(absorption / 2)));
        double pixel = .028 * scale;
        var q = orientation == null ? new org.joml.Quaternionf() : orientation;
        org.joml.Vector3f right = new org.joml.Vector3f(1,0,0).rotate(q);
        org.joml.Vector3f up = new org.joml.Vector3f(0,1,0).rotate(q);
        double rx = right.x, ry = right.y, rz = right.z;
        double ux = up.x, uy = up.y, uz = up.z;
        double ox = origin.x, oy = origin.y, oz = origin.z;
        for (int index = 0; index < normal + extra; index++) {
            // Each icon needs up to 2 quads per run (the half-heart split breaks one
            // interior run in two); never emit a partial one.
            if (quadsRemaining < runs.length * 2) return;
            int row = index / 10, column = index % 10;
            int rowCount = Math.min(10, normal + extra - row * 10);
            float remaining = index < normal ? health - index * 2 : absorption - (index - normal) * 2;
            int fill = remaining >= 2 ? 2 : remaining > 0 ? 1 : 0;
            int tint = index < normal ? color : 0xFFFFCC32;
            double left = (column * 8 - (rowCount * 8 - 1) / 2.0) * pixel;
            // One quad per run of same-kind pixels in a row instead of one per pixel:
            // identical icon, far fewer gizmo submissions. Run spans are precomputed
            // and the four corners are built straight from the rotated basis, with no
            // chained Vec3 temporaries per quad.
            for (Run run : runs) {
                int from = run.x0(), to = run.x1();
                double yTop = (-row * 8 - run.py()) * pixel;
                double yBottom = yTop - pixel;
                while (from <= to) {
                    int end = to;
                    if (fill == 1 && !run.edge() && from <= 3 && to > 3) end = 3; // half heart: left half tinted
                    int pixelColor = run.edge() ? 0xEE171717 : (fill == 2 || (fill == 1 && from <= 3)) ? tint : 0xBB542929;
                    double xa = left + from * pixel, xb = left + (end + 1) * pixel;
                    double ax = ox + rx * xa + ux * yTop, ay = oy + ry * xa + uy * yTop, az = oz + rz * xa + uz * yTop;
                    double bx = ox + rx * xb + ux * yTop, by = oy + ry * xb + uy * yTop, bz = oz + rz * xb + uz * yTop;
                    double cx = ox + rx * xb + ux * yBottom, cy = oy + ry * xb + uy * yBottom, cz = oz + rz * xb + uz * yBottom;
                    double dx = ox + rx * xa + ux * yBottom, dy = oy + ry * xa + uy * yBottom, dz = oz + rz * xa + uz * yBottom;
                    if (quadsRemaining <= 0) return;
                    Gizmos.rect(new Vec3(ax, ay, az), new Vec3(bx, by, bz), new Vec3(cx, cy, cz), new Vec3(dx, dy, dz),
                            GizmoStyle.fill(pixelColor)).setAlwaysOnTop();
                    quadsRemaining--;
                    from = end + 1;
                }
            }
        }
    }
}
