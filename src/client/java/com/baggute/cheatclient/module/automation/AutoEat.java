// language: Java, file: AutoEat.java, target: Fabric 26.2
package com.baggute.cheatclient.module.automation;

import com.baggute.cheatclient.module.Category;
import com.baggute.cheatclient.module.Module;
import com.baggute.cheatclient.settings.IntSetting;
import com.baggute.cheatclient.settings.BoolSetting;
import com.baggute.cheatclient.settings.StringSetting;
import com.baggute.cheatclient.module.apex.ApexSettings;
import com.baggute.cheatclient.util.ModuleUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;

/**
 * Eats the best hotbar food while hunger is at or below the threshold, then puts
 * the previous slot back.
 *
 * <p>The old version re-selected the food slot every tick and never checked what
 * it was selecting: an item with a {@code FOOD} component that restores nothing
 * (a cake, a stack of rotten flesh already used) would be held forever, and the
 * selection was re-sent after the meal was over. Selection now happens once, the
 * meal is allowed to finish, and the slot is restored exactly once.
 */
public final class AutoEat extends Module {

    private final IntSetting hunger =
            new IntSetting("hunger", "Start eating at hunger or below", 14, 1, 20);
    private final IntSetting minNutrition =
            new IntSetting("minNutrition", "Ignore food that restores less hunger than this", 1, 0, 20);
    private final BoolSetting preferNutrition = new BoolSetting("preferNutrition", "Prefer the food restoring the most hunger", false);
    private final StringSetting excludedFoods = new StringSetting("excludedFoods", "Comma-separated food IDs or fragments to avoid", "");

    private int oldSlot = -1;
    private ItemStack ownedUse;
    private int ownedSlot = -1;
    /** A stop was requested but the phase-gated release could not be sent yet. */
    private boolean stopping;

    public AutoEat() {
        super("AutoEat", "Automatically eats food below the configured hunger level.", Category.AUTOMATION);
        addSetting(hunger);
        addSetting(minNutrition);
        addSetting(preferNutrition);
        addSetting(excludedFoods);
    }

    @Override
    public void onTick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.gameMode == null) {
            clear();
            return;
        }
        // A pending stop must finish first, even while a screen is open: the
        // release is retried every tick until the phase gate lets it through.
        if (stopping || mc.gui.screen() != null || mc.isPaused()
                || mc.player.getFoodData().getFoodLevel() > hunger.get()) {
            stop(mc);
            return;
        }

        if (mc.player.isUsingItem()) return;
        // The player picked another slot while we held ours: the selection the
        // server last saw is gone, so there is nothing left to put back.
        if (ownedSlot >= 0 && mc.player.getInventory().getSelectedSlot() != ownedSlot) {
            clear();
            return;
        }
        int slot = findFoodSlot(mc);
        if (slot < 0) {
            stop(mc);
            return;
        }

        if (mc.player.getInventory().getSelectedSlot() != slot) {
            // One selection, then eat on the next tick with the food actually held.
            int from = mc.player.getInventory().getSelectedSlot();
            if (com.baggute.cheatclient.util.Stealth.swapSlot(mc, slot)) {
                if (oldSlot < 0) oldSlot = from;
                ownedSlot = slot;
            }
            return;
        }

        if (!mc.player.isUsingItem()) {
            if (!com.baggute.cheatclient.util.Stealth.canInteract(mc)) return;
            com.baggute.cheatclient.util.Stealth.useItem(mc, InteractionHand.MAIN_HAND);
            com.baggute.cheatclient.util.Stealth.markInteraction();
            if (mc.player.isUsingItem()) ownedUse = mc.player.getUseItem();
        }
    }

    private int findFoodSlot(Minecraft mc) {
        int needed = Math.max(1, minNutrition.get());
        int best = -1;
        int nutrition = -1;
        for (int i = 0; i < 9; i++) {
            ItemStack stack = mc.player.getInventory().getItem(i);
            FoodProperties food = stack.get(DataComponents.FOOD);
            if (!excludedFoods.get().isBlank() && ApexSettings.matches(excludedFoods.get(), stack.getItem().toString())) continue;
            if (food != null && food.nutrition() >= needed) {
                if (!preferNutrition.get()) return i;
                if (food.nutrition() > nutrition) { best = i; nutrition = food.nutrition(); }
            }
        }
        return best;
    }

    /**
     * Releases our use item, then puts the previous slot back exactly once.
     *
     * <p>A release or swap the arbiter refuses (screen open, paused, unfocused,
     * or phase-blocked) is never dropped: ownership is kept and the whole stop
     * is retried on the next tick until the release has gone out. Only then is
     * the slot restored; {@link com.baggute.cheatclient.util.Stealth#restoreSlot}
     * queues its own retry when a swap is blocked.
     */
    private void stop(Minecraft mc) {
        if (mc.player == null || mc.gameMode == null) {
            clear();
            return;
        }
        if (ownedUse != null && mc.player.isUsingItem()
                && mc.player.getUseItem() == ownedUse) {
            if (!com.baggute.cheatclient.util.Stealth.releaseUsingItemOrQueue(mc)) {
                stopping = true;
                return;
            }
        }
        ownedUse = null;
        // Another item is still in use; swapping now would cancel that use.
        if (mc.player.isUsingItem()) {
            stopping = true;
            return;
        }
        if (ownedSlot >= 0 && oldSlot >= 0 && ownedSlot != oldSlot
                && mc.player.getInventory().getSelectedSlot() == ownedSlot) {
            com.baggute.cheatclient.util.Stealth.restoreSlot(mc, oldSlot);
        }
        clear();
    }

    private void clear() {
        oldSlot = -1;
        ownedUse = null;
        ownedSlot = -1;
        stopping = false;
    }

    @Override
    public void onInputSuspended() {
        stop(Minecraft.getInstance());
    }

    @Override
    protected void onDisable() {
        Minecraft mc = Minecraft.getInstance();
        stop(mc);
        // The module stops ticking once disabled. If the release/restore could not go
        // out on this tick (screen open, paused, arbiter busy), Stealth retries the
        // release it queued, and the owed slot is queued here in the same way.
        // Never swap while a foreign item is in use: the swap would cancel that use.
        // Retain ownership instead so a later stop/enable can restore the slot.
        boolean foreignUse = mc.player != null && mc.player.isUsingItem() && ownedUse == null;
        if (mc.player != null && ownedSlot >= 0 && oldSlot >= 0 && ownedSlot != oldSlot
                && mc.player.getInventory().getSelectedSlot() == ownedSlot && !foreignUse) {
            com.baggute.cheatclient.util.Stealth.restoreSlot(mc, oldSlot);
            clear();
        }
    }
}
