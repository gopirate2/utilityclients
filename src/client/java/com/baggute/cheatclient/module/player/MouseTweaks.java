package com.baggute.cheatclient.module.player;

import com.baggute.cheatclient.module.Category;
import com.baggute.cheatclient.module.Module;
import com.baggute.cheatclient.settings.BoolSetting;

/**
 * Shift-drag across container slots: left-drag quick-moves each hovered slot,
 * right-drag picks up half a stack and distributes one item per hovered slot
 * through vanilla's quick-craft sequence.
 *
 * The buttons and modifier requirement are consumed by ContainerMouseTweaksMixin.
 */
public final class MouseTweaks extends Module {
    private final BoolSetting requireShift = new BoolSetting("requireShift", "Require Shift for drag actions", true);
    private final BoolSetting leftDrag = new BoolSetting("leftDrag", "Left-button drag quick-move", true);
    private final BoolSetting rightDrag = new BoolSetting("rightDrag", "Right-button drag distributes one item per slot", true);

    public MouseTweaks() {
        super("MouseTweaks", "Shift-drag to quick-move items across container slots.", Category.PLAYER);
        addSetting(requireShift);
        addSetting(leftDrag);
        addSetting(rightDrag);
    }

    public boolean requiresShift() { return requireShift.get(); }
    public boolean allowsButton(int button) { return button == 0 ? leftDrag.get() : button == 1 && rightDrag.get(); }
}
