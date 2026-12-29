package com.baggute.cheatclient.module.combat;

import com.baggute.cheatclient.module.Category;
import com.baggute.cheatclient.module.Module;
import com.baggute.cheatclient.settings.BoolSetting;
import com.baggute.cheatclient.settings.DoubleSetting;
import com.baggute.cheatclient.util.Stealth;
import com.baggute.cheatclient.util.PhysicalInput;
import net.minecraft.util.Mth;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * Rotates toward a visible living target while attacking. Target selection and
 * rotation both come from AimPipeline, so it shares behaviour with AimAssist.
 */
public final class Aimbot extends Module {

    private final DoubleSetting range  = new DoubleSetting("range", "Target range", 4.5, 1.0, 6.0);
    private final DoubleSetting speed  = new DoubleSetting("speed", "Aim speed", 0.5, 0.05, 1.0);
    private final DoubleSetting fov    = new DoubleSetting("fov", "Target FOV", 120.0, 5.0, 180.0);
    private final BoolSetting snapEyes = new BoolSetting("aimEyes", "Aim at the head instead of the box", false);
    private LivingEntity tracked;
    private long lastFrame;
    private net.minecraft.client.multiplayer.ClientLevel lastLevel;
    private net.minecraft.client.player.LocalPlayer lastPlayer;

    public Aimbot() {
        super("Aimbot", "Rotates toward a visible living target while attacking.", Category.COMBAT);
        addSetting(range);
        addSetting(speed);
        addSetting(fov);
        addSetting(snapEyes);
    }

    @Override
    public void onTick() {
        Minecraft mc = Minecraft.getInstance();
        // The tracked entity belongs to one world and one local player; drop it
        // on unload, disconnect or dimension change before it can be reused.
        if (mc.level != lastLevel || mc.player != lastPlayer) {
            tracked = null;
            lastFrame = 0;
            lastLevel = mc.level;
            lastPlayer = mc.player;
        }
        if (mc.player == null || mc.level == null) return;
        if (mc.gui.screen() != null || mc.isPaused()) return;
        if (!mc.options.keyAttack.isDown() || !PhysicalInput.focused(mc)) { tracked = null; lastFrame = 0; return; }
        if (eligible(mc, tracked)) return;

        Entity target = AimPipeline.pickTarget(
                mc, range.get(), fov.get(), null, true);
        tracked = target instanceof LivingEntity living ? living : null;
    }

    private boolean eligible(Minecraft mc, LivingEntity target) {
        return target != null && target != mc.player && target.isAlive() && target.isAttackable()
                && !com.baggute.cheatclient.friends.FriendsManager.isFriend(target)
                && Stealth.eyeToHitbox(mc.player.getEyePosition(), target.getBoundingBox()) <= range.get()
                && AimPipeline.inFov(mc, target, fov.get()) && mc.player.hasLineOfSight(target);
    }
    @Override public void onRenderFrame(float partialTick) {
        // Rotation is tick-paced through AimPipeline; the render hook no longer
        // writes the player's view (which ran at frame rate and bypassed the
        // shared rotation arbiter).
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.level == null || mc.options == null
                || mc.gui.screen() != null || mc.isPaused() || !PhysicalInput.focused(mc)
                || !mc.options.keyAttack.isDown() || !eligible(mc, tracked)) return;
        Vec3 point = snapEyes.get() ? tracked.getEyePosition(partialTick)
                : tracked.getBoundingBox().getCenter();
        AimPipeline.tickRotate(mc, point, (float) (8.0 + 22.0 * speed.get()), true,
                2.0, AimPipeline.DEFAULT_DRIFT_PIXELS);
    }
    public static float smoothStep(float error, double speed, double seconds) {
        if (!Float.isFinite(error) || !Double.isFinite(seconds) || seconds <= 0) return 0;
        double amount = 1 - Math.exp(-seconds / (.02 + (1 - speed) * .10));
        double cap = (90 + 630 * speed) * seconds;
        return (float) Math.max(-cap, Math.min(cap, error * amount));
    }
    @Override protected void onEnable() { tracked = null; lastFrame = 0; lastLevel = null; lastPlayer = null; }
    @Override protected void onDisable() { tracked = null; lastFrame = 0; lastLevel = null; lastPlayer = null; }
    @Override public void onInputSuspended() { tracked = null; lastFrame = 0; lastLevel = null; lastPlayer = null; }
}
