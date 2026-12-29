// language: Java, file: AutoClicker.java, target: Fabric 26.2
package com.baggute.cheatclient.module.combat;

import com.baggute.cheatclient.util.Stealth;

import com.baggute.cheatclient.module.Category;
import com.baggute.cheatclient.module.Module;
import com.baggute.cheatclient.settings.BoolSetting;
import com.baggute.cheatclient.settings.IntSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.EntityHitResult;

/** Clicks at most once per tick while the configured button is held. Entity clicks use gameMode.attack; mining requires a real non-air, non-liquid block hit within reach. */
public final class AutoClicker extends Module {

    private final IntSetting cps = new IntSetting("cps", "Clicks per second (tick-quantised, max 20)", 12, 1, 20);
    private final IntSetting jitter =
            new IntSetting("jitter", "Random extra delay (ms)", 0, 0, 40);
    private final BoolSetting playersOnly =
            new BoolSetting("playersOnly", "Only click players", false);
    private final IntSetting button =
            new IntSetting("button", "Mouse button: 0 = left (attack), 1 = right (use)", 0, 0, 1);
    private final BoolSetting resetCooldown =
            new BoolSetting("resetCooldown", "Require full attack charge before each click", true);
    private final BoolSetting swing = new BoolSetting("swing", "Swing hand", true);

    private long nextClickMs;
    private int lastClicks;
    private long windowStart;
    /** Vanilla suppressed a real press; owe one module click even if released early. */
    private boolean pressOwed;
    private int pressOwedTicks;
    /** Previous tick's physical hold state; pressOwed is armed only on its rising edge. */
    private boolean wasHeld;
    /** Player whose hold/press state belongs to the current edge tracking. */
    private net.minecraft.client.player.LocalPlayer clickPlayer;
    /** Ticks a deferred physical tap keeps retrying after the button came up. */
    private static final int PRESS_OWED_TIMEOUT = 12;

    public AutoClicker() {
        super("AutoClicker", "Performs real clicks at a fixed CPS.", Category.COMBAT);
        addSetting(cps);
        addSetting(jitter);
        addSetting(playersOnly);
        addSetting(button);
        addSetting(resetCooldown);
        addSetting(swing);
    }

    @Override
    public void onTick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.gameMode == null || mc.level == null || mc.options == null) {
            resetPress();
            clickPlayer = null;
            return;
        }
        if (clickPlayer != null && clickPlayer != mc.player) resetPress();
        clickPlayer = mc.player;

        if (mc.gui.screen() != null || mc.isPaused()) {
            nextClickMs = 0;
            pressOwed = false;
            pressOwedTicks = 0;
            wasHeld = false;
            return;
        }
        // No button, no clicks. The timer resets so the first click after a hold
        // lands immediately instead of waiting out the previous interval.
        boolean held = holding(mc);
        if (!held) {
            wasHeld = false;
            nextClickMs = 0;
            if (pressOwed) {
                // The press tick cancelled vanilla and this module's click was deferred
                // (rotation/charge/phase). Finish the physical tap once even though the
                // button came up before the retry tick, instead of swallowing it.
                // Bounded: a refusal (charge floor, AntiMiss) must not fire long after.
                if (++pressOwedTicks > PRESS_OWED_TIMEOUT) {
                    pressOwed = false;
                    pressOwedTicks = 0;
                } else if (click(mc)) {
                    pressOwed = false;
                    pressOwedTicks = 0;
                }
            }
            return;
        }
        if (!wasHeld) {
            // A new physical press whose first tick may not be able to click yet;
            // owed only from the press edge, never re-armed on every held tick.
            pressOwed = true;
            pressOwedTicks = 0;
        }
        wasHeld = true;
        pressOwedTicks = 0;

        long now = System.currentTimeMillis();
        if (nextClickMs == 0) nextClickMs = now;
        int rate = Math.max(1, Math.min(20, cps.get()));
        long interval = intervalMs(rate);
        if (interval < 50L) interval = 50L;
        // A stall (alt-tab, chunk load) must not bank a burst of clicks.
        if (now - nextClickMs > 500L) nextClickMs = now;
        if (now >= nextClickMs) {
            if (click(mc)) {
                pressOwed = false;
                pressOwedTicks = 0;
                // Schedule from the previous ideal due time, not from "now": the
                // module polls at 20 Hz, but an 83 ms (12 CPS) interval must average
                // 12 clicks/s instead of collapsing to one per tick (20 CPS).
                nextClickMs += interval;
                if (nextClickMs <= now) nextClickMs = now + interval;
            } else {
                // Charge/phase refused the click this tick: retry next tick without
                // drifting the schedule.
                nextClickMs = now;
            }
        }
    }

    /** True while the configured mouse button is held. */
    private boolean holding(Minecraft mc) {
        if (button.get() == 0) return mc.options.keyAttack.isDown();
        // KillAura's auto-block holds keyUse synthetically; only a real right-button
        // press counts as the user's hold for the clicker.
        return mc.options.keyUse.isDown()
                && com.baggute.cheatclient.util.PhysicalInput.down(mc, mc.options.keyUse);
    }

    private void resetPress() {
        nextClickMs = 0;
        pressOwed = false;
        pressOwedTicks = 0;
        wasHeld = false;
    }

    /** True while this module owns the physical button and vanilla must not click too. */
    public boolean ownsClick(Minecraft mc) {
        return isEnabled() && mc != null && mc.player != null && mc.level != null
                && mc.gameMode != null && mc.options != null
                && mc.gui.screen() == null && !mc.isPaused()
                && com.baggute.cheatclient.util.PhysicalInput.focused(mc)
                && holding(mc);
    }

    /** Left-click ownership for vanilla startAttack/continueAttack blocking. */
    public boolean ownsAttack(Minecraft mc) {
        return button.get() == 0 && ownsClick(mc);
    }

    /** Right-click ownership for vanilla startUseItem blocking. */
    public boolean ownsUse(Minecraft mc) {
        return button.get() == 1 && ownsClick(mc);
    }

    private long intervalMs(int rate) {
        long base = 1000L / rate;
        int spread = jitter.get();
        if (spread <= 0) return base;
        long offset = java.util.concurrent.ThreadLocalRandom.current().nextInt(spread + 1);
        return Math.max(1L, base + offset);
    }

    /** One click, through the same paths a physical mouse press uses. */
    private boolean click(Minecraft mc) {
        // A click that lands on the same tick as a rotation packet is the pattern the
        // combat check keys on, and the interaction resolves against the view the
        // server held before the turn arrived. Skip this tick; the next one is clean.
        if (Stealth.rotatedThisTick() || Stealth.swappedThisTick()) return false;

        if (button.get() == 1) {
            return clickRight(mc);
        }

        if (AntiMiss.shouldBlockClick(mc)) return false;
        Entity target = aimedTarget(mc);

        if (target != null) {
            // Never reset the attack-strength ticker: that produced uncharged
            // packets every tick and is the strongest anti-cheat signal here.
            // The charge setting still acts as the floor through Stealth.
            // "Require full attack charge" (true) means 1.0; off keeps the 0.95 floor.
            float floor = resetCooldown.get() ? 1.0f : Stealth.MIN_ATTACK_STRENGTH;
            if (!Stealth.attack(mc, target, swing.get(), floor)) return false;
            countClick();
            return true;
        }

        // No entity in front: this is a mining click, so drive the destroy path
        // the same way a held button does. Minecraft.startAttack() is private and
        // only reaches these two calls anyway.
        if (mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit) {
            if (!validMiningHit(mc, hit) || !Stealth.canInteract(mc)) return false;
            // startDestroyBlock returns false for a block already being broken, and
            // that is exactly when the progress has to be continued instead.
            if (!mc.gameMode.startDestroyBlock(hit.getBlockPos(), hit.getDirection())) {
                mc.gameMode.continueDestroyBlock(hit.getBlockPos(), hit.getDirection());
            }
            Stealth.markInteraction();
        }
        if (swing.get()) mc.player.swing(InteractionHand.MAIN_HAND);
        countClick();
        return true;
    }

    /** Right click: use the held item, or use it on whatever is aimed at. */
    private boolean clickRight(Minecraft mc) {
        // playersOnly is a click filter for both buttons: on the right button it
        // must stop non-player entity/block/air interactions too.
        if (playersOnly.get() && !(mc.hitResult instanceof EntityHitResult playerHit
                && playerHit.getEntity() instanceof Player)) return false;
        InteractionResult result;
        if (mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit
                && hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) {
            result = Stealth.useItemOn(mc, InteractionHand.MAIN_HAND, hit);
        } else if (mc.hitResult instanceof EntityHitResult entityHit) {
            result = Stealth.interact(mc, entityHit.getEntity(), entityHit,
                    InteractionHand.MAIN_HAND);
        } else if (!mc.player.getMainHandItem().isEmpty()) {
            result = Stealth.useItem(mc, InteractionHand.MAIN_HAND);
        } else {
            // Vanilla skips useItem for an empty hand clicking air; there is no use
            // packet or swing to mirror in that case.
            return false;
        }
        if (result == null || !result.consumesAction()) return false;
        if (swing.get() && result instanceof InteractionResult.Success success
                && success.swingSource() == InteractionResult.SwingSource.CLIENT) {
            mc.player.swing(InteractionHand.MAIN_HAND);
        }
        countClick();
        return true;
    }
    public static boolean validMiningHit(Minecraft mc, net.minecraft.world.phys.BlockHitResult hit) {
        if (mc == null || mc.player == null || mc.level == null || hit == null
                || hit.getType() != net.minecraft.world.phys.HitResult.Type.BLOCK
                || !Stealth.inBlockReach(mc.player, hit.getBlockPos())) return false;
        var state = mc.level.getBlockState(hit.getBlockPos());
        return !state.isAir() && !(state.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock);
    }

    private void countClick() {
        long now = System.currentTimeMillis();
        if (now - windowStart >= 1000L) {
            windowStart = now;
            lastClicks = 0;
        }
        lastClicks++;
    }

    /** Clicks performed in the current one-second window; the HUD reads this. */
    public int clicksThisSecond() {
        return lastClicks;
    }

    private Entity aimedTarget(Minecraft mc) {
        if (!(mc.hitResult instanceof EntityHitResult hit)) return null;
        Entity aimed = hit.getEntity();
        if (!(aimed instanceof LivingEntity living) || !living.isAlive()) return null;
        if (playersOnly.get() && !(aimed instanceof Player)) return null;
        // The arbiter's limit, not a flat 3.0: it tracks interaction range plus the
        // latency buffer that belongs with it.
        if (!Stealth.inEntityReach(mc.player, aimed)) return null;
        return aimed;
    }

    @Override
    protected void onEnable() {
        nextClickMs = 0;
        lastClicks = 0;
        windowStart = System.currentTimeMillis();
        pressOwed = false;
        pressOwedTicks = 0;
        wasHeld = false;
        clickPlayer = null;
    }

    @Override
    protected void onDisable() {
        pressOwed = false;
        pressOwedTicks = 0;
        wasHeld = false;
        clickPlayer = null;
        nextClickMs = 0;
    }
}
