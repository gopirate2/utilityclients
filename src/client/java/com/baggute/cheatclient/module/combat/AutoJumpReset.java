// language: Java, file: AutoJumpReset.java, target: Fabric 26.2
package com.baggute.cheatclient.module.combat;

import com.baggute.cheatclient.UtilityClient;
import com.baggute.cheatclient.module.Category;
import com.baggute.cheatclient.module.Module;
import com.baggute.cheatclient.settings.BoolSetting;
import com.baggute.cheatclient.settings.DoubleSetting;
import com.baggute.cheatclient.settings.IntSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

import java.util.Random;

/** Detects damage with knockback before movement and calls the vanilla grounded jump. A cooldown prevents repeated resets; physical key bindings remain untouched. */
public class AutoJumpReset extends Module {

    private final IntSetting jumpDelay;
    private final IntSetting holdTicks;
    private final BoolSetting onlyOnGround;
    private final BoolSetting requireKnockback;
    private final DoubleSetting minDamage;
    private final DoubleSetting chance;

    private final Random rng = new Random();

    private double lastHealth = -1.0;
    private Vec3 lastVelocity = Vec3.ZERO;
    private int pendingJumpTicks = 0;
    private int holdRemainingTicks = 0;
    private boolean syntheticJump;
    private boolean processedBeforeTick;
    private net.minecraft.client.player.LocalPlayer owner;

    public AutoJumpReset() {
        super("AutoJumpReset", "Jumps on the tick you get hit to cancel knockback.", Category.COMBAT);

        this.jumpDelay       = new IntSetting("jumpDelay", "Ticks to wait after the hit", 0, 0, 4);
        this.holdTicks       = new IntSetting("holdTicks", "Ticks before another jump reset", 1, 1, 4);
        this.onlyOnGround    = new BoolSetting("onlyOnGround", "Only jump when standing on ground", true);
        this.requireKnockback = new BoolSetting("requireKnockback", "Only jump on real knockback", true);
        this.minDamage       = new DoubleSetting("minDamage", "Minimum damage taken to react", 0.0, 0.0, 20.0);
        this.chance          = new DoubleSetting("chance", "Chance to react (%)", 100.0, 0.0, 100.0);

        addSetting(jumpDelay);
        addSetting(holdTicks);
        addSetting(onlyOnGround);
        addSetting(requireKnockback);
        addSetting(minDamage);
        addSetting(chance);
    }

    @Override
    public void onTick() {
        if (processedBeforeTick) { processedBeforeTick = false; return; }
        advance();
    }
    public void beforeTick() {
        advance(); processedBeforeTick = true;
    }
    private void advance() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            releaseJump(mc);
            owner = null;
            lastHealth = -1.0;
            lastVelocity = Vec3.ZERO;
            pendingJumpTicks = 0;
            return;
        }
        if (owner != mc.player) {
            // Respawn/dimension change: do not treat the new player's health as damage
            // or carry a pending jump across.
            releaseJump(mc);
            owner = mc.player;
            lastHealth = mc.player.getHealth() + mc.player.getAbsorptionAmount();
            lastVelocity = mc.player.getDeltaMovement();
            pendingJumpTicks = 0;
            return;
        }

        // Count the press down across whole ticks: the key has to still be down
        // when the input pass reads it, so the release happens one tick after the
        // last held tick, not on the first.
        if (mc.gui.screen() != null || mc.isPaused() || !focused(mc) || !mc.player.isAlive() || mc.player.isSleeping()) {
            releaseJump(mc); pendingJumpTicks = 0;
            lastHealth = mc.player.getHealth() + mc.player.getAbsorptionAmount();
            lastVelocity = mc.player.getDeltaMovement();
            return;
        }
        if (syntheticJump && --holdRemainingTicks <= 0) releaseJump(mc);

        if (pendingJumpTicks > 0 && --pendingJumpTicks == 0) {
            if (!onlyOnGround.get() || mc.player.onGround()) pressJump(mc);
        }

        double health = mc.player.getHealth() + mc.player.getAbsorptionAmount();
        Vec3 velocity = mc.player.getDeltaMovement();
        if (lastHealth < 0.0) {
            lastHealth = health;
            lastVelocity = velocity;
            return;
        }

        double lost = lastHealth - health;
        lastHealth = health;
        Vec3 previousVelocity = lastVelocity;
        lastVelocity = velocity;

        if (mc.gui.screen() != null || mc.isPaused()) return;
        if (lost <= 0.0 || lost < minDamage.get()) return;
        if (onlyOnGround.get() && !mc.player.onGround()) return;
        if (!mc.player.isAlive() || mc.player.isSleeping()) return;
        if (requireKnockback.get() && !hasKnockback(previousVelocity, velocity)) return;
        if (chance.get() < 100.0 && rng.nextDouble() * 100.0 >= chance.get()) return;
        if (pendingJumpTicks > 0 || syntheticJump) return;

        pendingJumpTicks = jumpDelay.get();
        if (pendingJumpTicks == 0) pressJump(mc);
    }

    /** True when the hit added a knockback-sized impulse over the previous tick's velocity. */
    private boolean hasKnockback(Vec3 before, Vec3 after) {
        // Absolute speed also matches ordinary walking, sprinting and an in-progress
        // jump. Compare against the previous sample instead: steady motion has almost
        // no delta, while a hit replaces part of the velocity and adds the impulse.
        double horizontalImpulse = Math.hypot(after.x - before.x, after.z - before.z);
        double verticalImpulse = after.y - before.y;
        return horizontalImpulse > 0.15 || (verticalImpulse > 0.25 && after.y > 0.2);
    }

    private static boolean focused(Minecraft mc) {
        try {
            return com.baggute.cheatclient.util.PhysicalInput.focused(mc);
        } catch (RuntimeException unreadable) {
            // Focus could not be read: fail safe into the release/reset branch.
            return false;
        }
    }

    private void pressJump(Minecraft mc) {
        // Never fight the human: if the key is already down, vanilla jumps anyway.
        if (mc.options == null || mc.options.keyJump.isDown()
                || (onlyOnGround.get() && !mc.player.onGround())
                || mc.player.isInWater() || mc.player.onClimbable() || mc.player.isPassenger()) return;
        // Hold the real jump key for holdTicks so the input pass does the jump,
        // matching what a player's press produces.
        mc.options.keyJump.setDown(true);
        syntheticJump = true;
        holdRemainingTicks = Math.max(1, holdTicks.get());
        UtilityClient.LOGGER.debug("[AutoJumpReset] jump reset fired");
    }

    private void releaseJump(Minecraft mc) {
        // Only undo our own synthetic hold; a real held jump key must survive.
        if (!syntheticJump) { holdRemainingTicks = 0; return; }
        if (mc != null && mc.options != null) {
            if (mc.getWindow() == null) {
                // No window means there is no physical key state to preserve.
                mc.options.keyJump.setDown(false);
            } else {
                boolean physicallyDown;
                try {
                    physicallyDown = com.baggute.cheatclient.util.PhysicalInput.down(mc, mc.options.keyJump);
                } catch (RuntimeException unreadable) {
                    // Unreadable, so a real held key cannot be ruled out: leave the
                    // key as-is and stay owner so the release is retried next tick.
                    return;
                }
                if (!physicallyDown) mc.options.keyJump.setDown(false);
            }
        }
        syntheticJump = false;
        holdRemainingTicks = 0;
    }

    @Override
    protected void onEnable() {
        processedBeforeTick = false;
        owner = null;
        lastHealth = -1.0;
        pendingJumpTicks = 0;
        holdRemainingTicks = 0;
        syntheticJump = false;
        UtilityClient.LOGGER.info("[AutoJumpReset] enabled");
    }

    @Override
    protected void onDisable() {
        processedBeforeTick = false;
        releaseJump(Minecraft.getInstance());
        owner = null;
        pendingJumpTicks = 0;
        lastHealth = -1.0;
        UtilityClient.LOGGER.info("[AutoJumpReset] disabled");
    }
}
