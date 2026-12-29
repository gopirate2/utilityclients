package com.baggute.cheatclient;

import com.baggute.cheatclient.module.player.MouseTweaks;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.HashSet;
import java.util.Set;
import org.lwjgl.glfw.GLFW;

/** Container drag state outside game classes, usable at startup and after attach. */
public final class ContainerMouseHooks {
    private ContainerMouseHooks() {}
    private static final Map<Object, Drag> DRAGS = new WeakHashMap<>();
    /** Low two bits of a QUICK_CRAFT button: 0 = left, 1 = right, 2 = creative clone. */
    private static final int RIGHT_DRAG_TYPE = 1;
    private static Method slotAt;
    private static Method click;
    private static final class Drag {
        final int button;
        final Set<Integer> visited = new HashSet<>();
        /** Slots entered with the right button held, in visit order (vanilla quickCraftSlots). */
        final Set<Integer> craftVisited = new HashSet<>();
        final List<Slot> craftSlots = new ArrayList<>();
        boolean owned, cancelled;
        Drag(int button) { this.button = button; }
    }
    public static void clear() { DRAGS.clear(); }

    /** The same gate applies to press, drag and release; mid-drag changes revoke the drag. */
    private static boolean allows(MouseTweaks tweaks, MouseButtonEvent event) {
        return tweaks.isEnabled()
                && tweaks.allowsButton(event.button())
                && (!tweaks.requiresShift() || (event.modifiers() & GLFW.GLFW_MOD_SHIFT) != 0);
    }

    /** 0 = press, 1 = drag, 2 = release. */
    public static boolean handle(Object screen, Object input, int phase) {
        if (phase == 2) {
            Drag drag = DRAGS.get(screen);
            if (input instanceof MouseButtonEvent event && drag != null && drag.button == event.button()) {
                DRAGS.remove(screen);
                // Deferred right-drag distribution: vanilla sends the QUICK_CRAFT
                // sequence on release, never a per-slot click while dragging.
                // A drag revoked mid-way (Shift released, module disabled) must not
                // still send the QUICK_CRAFT sequence on release.
                if (drag.button == 1 && !drag.cancelled && !drag.craftSlots.isEmpty()
                        && !UtilityClient.isUnloaded() && UtilityClient.moduleManager != null) {
                    var module = UtilityClient.moduleManager.getByName("MouseTweaks");
                    if (module instanceof MouseTweaks tweaks && allows(tweaks, event)) {
                        dischargeRightDrag(screen, drag);
                    }
                }
                return drag.owned;
            }
            return false;
        }
        if (!(screen instanceof AbstractContainerScreen<?>) || !(input instanceof MouseButtonEvent event)
                || UtilityClient.isUnloaded() || UtilityClient.moduleManager == null) return false;
        var module = UtilityClient.moduleManager.getByName("MouseTweaks");
        Drag previous = DRAGS.get(screen);
        if (!(module instanceof MouseTweaks tweaks) || !allows(tweaks, event)) {
            if (previous != null) previous.cancelled = true;
            return phase == 1 && previous != null && previous.owned;
        }
        if (phase == 1 && (previous == null || previous.button != event.button())) return false;
        if (phase != 0 && phase != 1) return false;
        if (phase == 0) { previous = new Drag(event.button()); DRAGS.put(screen, previous); }
        if (previous.cancelled) return previous.owned;
        try {
            if (slotAt == null) {
                slotAt = AbstractContainerScreen.class.getDeclaredMethod("getHoveredSlot", double.class, double.class);
                click = AbstractContainerScreen.class.getDeclaredMethod("slotClicked", Slot.class, int.class, int.class, ContainerInput.class);
                slotAt.setAccessible(true); click.setAccessible(true);
            }
            Slot slot = (Slot) slotAt.invoke(screen, event.x(), event.y());
            if (slot == null || !slot.isActive() || slot.isFake()) return previous.owned;
            if (event.button() == 0 && !slot.hasItem()) return previous.owned;
            if (event.button() == 1 && phase == 1) {
                // Collect only; the same eligibility test vanilla's
                // mouseDragged/shouldAddSlotToQuickCraft applies to quickCraftSlots.
                if (previous.owned && previous.craftVisited.add(slot.index)) {
                    AbstractContainerMenu menu = ((AbstractContainerScreen<?>) screen).getMenu();
                    ItemStack carried = menu.getCarried();
                    if (!carried.isEmpty() && carried.getCount() > previous.craftSlots.size()
                            && AbstractContainerMenu.canItemQuickReplace(slot, carried, true)
                            && slot.mayPlace(carried) && menu.canDragTo(slot)) {
                        previous.craftSlots.add(slot);
                    }
                }
                return previous.owned;
            }
            if (previous.visited.add(slot.index)) {
                click.invoke(screen, slot, slot.index, event.button(),
                        event.button() == 0 ? ContainerInput.QUICK_MOVE : ContainerInput.PICKUP);
                previous.owned = true;
            }
            return previous.owned;
        } catch (ReflectiveOperationException failure) {
            DRAGS.remove(screen);
            UtilityClient.LOGGER.error("MouseTweaks container hook failed", failure);
            return false;
        }
    }

    /**
     * Vanilla's quickCraftToSlots wire shape for a right-button drag: start header
     * (slot -999), one add header per dragged slot, then the end header. The
     * button packs the drag type in the low two bits and the header above it.
     */
    private static void dischargeRightDrag(Object screen, Drag drag) {
        if (click == null) return;
        try {
            // getQuickcraftMask(header, type): header occupies the low two bits,
            // the drag type the high two bits (getQuickcraftHeader masks & 3,
            // getQuickcraftType shifts >> 2). Vanilla sends header 0 (start),
            // 1 (add) and 2 (end) with the drag type on every packet.
            click.invoke(screen, (Slot) null, -999,
                    AbstractContainerMenu.getQuickcraftMask(AbstractContainerMenu.QUICKCRAFT_HEADER_START, RIGHT_DRAG_TYPE),
                    ContainerInput.QUICK_CRAFT);
            for (Slot target : drag.craftSlots) {
                click.invoke(screen, target, target.index,
                        AbstractContainerMenu.getQuickcraftMask(AbstractContainerMenu.QUICKCRAFT_HEADER_CONTINUE, RIGHT_DRAG_TYPE),
                        ContainerInput.QUICK_CRAFT);
            }
            click.invoke(screen, (Slot) null, -999,
                    AbstractContainerMenu.getQuickcraftMask(AbstractContainerMenu.QUICKCRAFT_HEADER_END, RIGHT_DRAG_TYPE),
                    ContainerInput.QUICK_CRAFT);
        } catch (ReflectiveOperationException failure) {
            UtilityClient.LOGGER.error("MouseTweaks quick-craft release failed", failure);
        }
    }
}
