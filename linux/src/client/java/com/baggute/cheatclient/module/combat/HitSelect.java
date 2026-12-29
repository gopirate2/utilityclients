// language: Java, file: HitSelect.java, target: Fabric 26.2
package com.baggute.cheatclient.module.combat;

import com.baggute.cheatclient.util.Stealth;

import com.baggute.cheatclient.UtilityClient;
import com.baggute.cheatclient.module.Category;
import com.baggute.cheatclient.module.Module;
import com.baggute.cheatclient.settings.BoolSetting;
import com.baggute.cheatclient.settings.DoubleSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * Withholds your clicks until the attack bar is actually full, then lands the
 * swing. Holding attack produces hits at exactly 1.0 charge instead of a spray of
 * 0.7-charge taps, which is what makes the knockback and the damage predictable.
 */
public class HitSelect extends Module {

    private final DoubleSetting minCharge;
    private final BoolSetting playersOnly;
    private final DoubleSetting range;
    private final BoolSetting requireMiss;

    public HitSelect() {
        super("HitSelect", "Only swings when the attack bar is full.", Category.COMBAT);

        this.minCharge = new DoubleSetting("minCharge", "Minimum attack charge to swing", 0.98, 0.5, 1.0);
        this.playersOnly = new BoolSetting("playersOnly", "Ignore mobs", true);
        this.range = new DoubleSetting("range", "Reach to check for a target", 3.0, 1.0, 6.0);
        this.requireMiss = new BoolSetting("requireMiss", "Skip the swing if it would miss anyway", true);

        addSetting(minCharge);
        addSetting(playersOnly);
        addSetting(range);
        addSetting(requireMiss);
    }

    @Override
    public void onTick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.gameMode == null) return;
        if (!mc.options.keyAttack.isDown()) return;
        if (mc.gui.screen() != null || mc.isPaused()) return;

        if (Stealth.charge(mc.player) < Math.max(Stealth.MIN_ATTACK_STRENGTH, minCharge.get())) return;

        LivingEntity target = pickTarget(mc);
        if (target == null) {
            // "requireMiss" off means swing anyway; before this branch the setting
            // changed nothing, because the null case simply did nothing.
            if (requireMiss.get()) return;
            mc.player.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            return;
        }

        Stealth.attack(mc, target);
    }

    /**
     * Called from the attack mixin. Withholding the click is the whole module: the
     * vanilla input loop still swings on every tick the button is down, so without
     * this the module only added a second, better-timed hit on top of the spray.
     */
    public static boolean shouldBlock(Minecraft mc) {
        net.minecraft.world.entity.Entity target = mc != null
                && mc.hitResult instanceof net.minecraft.world.phys.EntityHitResult hit
                ? hit.getEntity() : null;
        return shouldBlock(mc, target);
    }

    /**
     * Withhold only when the entity being attacked is the crosshair entity this
     * module is waiting to swing at. An attack aimed at a different entity (for
     * example staged by KillAura/AutoMace) must not be refused because the
     * crosshair happens to sit on something else.
     */
    public static boolean shouldBlock(Minecraft mc, net.minecraft.world.entity.Entity target) {
        if (UtilityClient.moduleManager == null || mc == null || mc.player == null || target == null) return false;
        Module module = UtilityClient.moduleManager.getByName("HitSelect");
        if (!(module instanceof HitSelect select) || !select.isEnabled()) return false;
        // Only withhold clicks aimed at an entity; never cancel vanilla mining.
        if (!(mc.hitResult instanceof net.minecraft.world.phys.EntityHitResult hit)
                || hit.getEntity() != target) return false;
        return Stealth.charge(mc.player) < Math.max(Stealth.MIN_ATTACK_STRENGTH, select.minCharge.get());
    }

    private LivingEntity pickTarget(Minecraft mc) {
        if (!(mc.hitResult instanceof net.minecraft.world.phys.EntityHitResult hit)
                || !(hit.getEntity() instanceof LivingEntity living)) return null;
        if (living == mc.player || living.isDeadOrDying() || living.getHealth() <= 0) return null;
        if (playersOnly.get() && !(living instanceof Player)) return null;
        if (com.baggute.cheatclient.friends.FriendsManager.isFriend(living)) return null;
        if (!Stealth.validTarget(mc.player, living)) return null;
        if (living.distanceToSqr(mc.player) > range.get() * range.get()) return null;
        return living;
    }
}
