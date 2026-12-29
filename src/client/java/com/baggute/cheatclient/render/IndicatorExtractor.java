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
        for (LivingEntity le : candidates) {
            double distSq = le.distanceToSqr(cam);
            Vec3 position = le.getPosition(partialTick);
            double y = position.y + le.getBbHeight() + 0.15;

            if (h != null && h.isEnabled() && (!h.playersOnly.get() || le instanceof Player) && distSq <= h.getRange() * h.getRange()) {
                hearts(new Vec3(position.x, y + .6, position.z), state.cameraRenderState.orientation,
                        le.getHealth(), le.getMaxHealth(), le.getAbsorptionAmount(), h.getScale(), h.getColor());
            }

            if (a != null && a.isEnabled() && (!a.playersOnly.get() || le instanceof Player) && distSq <= a.getRange() * a.getRange()) {
                icons(new Vec3(position.x, y + .2, position.z), state.cameraRenderState.orientation,
                        le.getArmorValue(), 20, 0, a.getScale(), a.getColor(), ARMOR_RUNS);
            }
        }
    }

    private static final int MAX_ENTITIES_PER_FRAME = 24;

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
        int normal = Math.max(1, Math.min(100, (int) Math.ceil(maximum / 2)));
        int extra = Math.max(0, Math.min(20, (int) Math.ceil(absorption / 2)));
        double pixel = .028 * scale;
        var q = orientation == null ? new org.joml.Quaternionf() : orientation;
        org.joml.Vector3f right = new org.joml.Vector3f(1,0,0).rotate(q);
        org.joml.Vector3f up = new org.joml.Vector3f(0,1,0).rotate(q);
        Vec3 r = new Vec3(right.x, right.y, right.z), u = new Vec3(up.x, up.y, up.z);
        for (int index = 0; index < normal + extra; index++) {
            int row = index / 10, column = index % 10;
            int rowCount = Math.min(10, normal + extra - row * 10);
            float remaining = index < normal ? health - index * 2 : absorption - (index - normal) * 2;
            int fill = remaining >= 2 ? 2 : remaining > 0 ? 1 : 0;
            int tint = index < normal ? color : 0xFFFFCC32;
            double left = (column * 8 - (rowCount * 8 - 1) / 2.0) * pixel;
            // One quad per run of same-kind pixels in a row instead of one per pixel:
            // identical icon, far fewer gizmo submissions and Vec3 temporaries.
            for (Run run : runs) {
                int from = run.x0(), to = run.x1();
                while (from <= to) {
                    int end = to;
                    if (fill == 1 && !run.edge() && from <= 3 && to > 3) end = 3; // half heart: left half tinted
                    int pixelColor = run.edge() ? 0xEE171717 : (fill == 2 || (fill == 1 && from <= 3)) ? tint : 0xBB542929;
                    double yOff = (-row * 8 - run.py()) * pixel;
                    Vec3 a = origin.add(r.scale(left + from * pixel)).add(u.scale(yOff));
                    Vec3 b = a.add(r.scale((end - from + 1) * pixel));
                    Vec3 c = b.add(u.scale(-pixel));
                    Vec3 d = a.add(u.scale(-pixel));
                    Gizmos.rect(a, b, c, d, GizmoStyle.fill(pixelColor)).setAlwaysOnTop();
                    from = end + 1;
                }
            }
        }
    }
}
