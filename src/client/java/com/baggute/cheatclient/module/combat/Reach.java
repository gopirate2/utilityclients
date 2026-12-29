package com.baggute.cheatclient.module.combat;

import com.baggute.cheatclient.UtilityClient;
import com.baggute.cheatclient.module.Category;
import com.baggute.cheatclient.module.Module;
import com.baggute.cheatclient.settings.BoolSetting;
import com.baggute.cheatclient.settings.DoubleSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;

/** Extends the local crosshair entity ray without rotating or auto-attacking. */
public final class Reach extends Module {
    private final DoubleSetting range = new DoubleSetting("range", "Crosshair attack range", 3.5, 3, 6);
    private final BoolSetting onlyWhileClicking = new BoolSetting("onlyWhileClicking", "Only while left-click is held", true);
    public Reach() {
        super("Reach", "Extends crosshair entity targeting to the selected range.", Category.COMBAT);
        addSetting(range); addSetting(onlyWhileClicking);
    }
    private static Player lastVanillaPlayer;
    private static double lastVanillaRange;
    public static double effectiveRange(double vanilla, Player player) {
        // Remember the un-hooked return so Stealth.reachLimit can compare an active
        // extension against the real baseline instead of stacking or shrinking it.
        // Only the local player on the client thread is read back by reachLimit;
        // integrated-server queries for another Player must not overwrite the cache.
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.isSameThread() && player != null && player == mc.player) {
            lastVanillaPlayer = player;
            lastVanillaRange = vanilla;
        }
        double active = activeExtension(player);
        return active > 0 ? Math.max(vanilla, active) : vanilla;
    }
    /** Un-hooked entityInteractionRange() for the player just queried; best effort otherwise. */
    public static double rawEntityRange(Player player) {
        if (player == null) return 3.0;
        if (player == lastVanillaPlayer) return lastVanillaRange;
        // Read the attribute directly: entityInteractionRange() is hooked and would
        // return this module's extension, which the caller then buffers a second time.
        if (player.getAttributes() == null) return 3.0; // allocated regression fixture
        double vanilla = player.getAttributeValue(Attributes.ENTITY_INTERACTION_RANGE);
        return vanilla > 0.0 ? vanilla : 3.0;
    }
    /** Configured crosshair range while the module is actively extending the player, else 0. */
    public static double activeExtension(Player player) {
        Minecraft mc = Minecraft.getInstance();
        if (UtilityClient.isUnloaded() || UtilityClient.moduleManager == null || mc == null
                || player != mc.player || mc.options == null || mc.gui.screen() != null || mc.isPaused()) return 0.0;
        Module module = UtilityClient.moduleManager.getByName("Reach");
        if (!(module instanceof Reach reach) || !reach.isEnabled()
                || (reach.onlyWhileClicking.get() && !mc.options.keyAttack.isDown())) return 0.0;
        return reach.range.get();
    }
}
