// language: Java, file: WaterWalk.java, target: Fabric 26.2
package com.baggute.cheatclient.module.movement;

import com.baggute.cheatclient.UtilityClient;
import com.baggute.cheatclient.module.Category;
import com.baggute.cheatclient.module.Module;
import com.baggute.cheatclient.settings.BoolSetting;
import com.baggute.cheatclient.settings.DoubleSetting;
import com.baggute.cheatclient.util.Stealth;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Holds the player on the surface of water (and optionally lava).
 *
 * <p>The hold is a bounded vertical velocity nudge toward the fluid surface, not a
 * per-tick position rewrite: {@code setPos} to the surface put an impossible
 * teleport on the wire, and forcing {@code onGround} over open water was a plain
 * spoof. Gravity, collisions and the ground flag stay vanilla; the surface acts as
 * a landing support that arrests the fall and lifts a sinking player back up. The
 * hold is skipped when the destination is occupied: drifting under an overhang
 * must not push the player into a solid block.
 */
public class WaterWalk extends Module {

    /** Height of a full source block; flowing fluid is lower, but the pin only
     *  applies above a source, which is what a player can stand on. */
    private static final double SOURCE_SURFACE = 0.8888;
    /** An above-surface jump larger than this is a teleport or a dimension change, not a bob. */
    private static final double MAX_SNAP = 1.5;
    /** Cap on the upward source-fluid scan; bounds work in an arbitrarily tall column. */
    private static final int MAX_FLUID_SCAN = 256;
    /** Deepest submerged contact that gets lifted; a deep ocean column must not act as an elevator. */
    private static final double MAX_LIFT_DEPTH = 3.0;
    /** Largest upward correction per tick, below vanilla's 0.42 jump impulse. */
    private static final double MAX_LIFT = 0.25;
    /** Fraction of the remaining gap closed per tick while at or under the surface. */
    private static final double LIFT_GAIN = 0.5;

    private final DoubleSetting hoverHeight;
    private final BoolSetting lavaToo;
    private final BoolSetting forceSprint;
    /** Sprint was already issued for the current surface contact. */
    private boolean sprintApplied;
    /** This module issued the sprint command and still owns that sprint state. */
    private boolean sprintOwned;
    /** Player and level this module's sprint ownership belongs to. */
    private net.minecraft.client.player.LocalPlayer owner;
    private net.minecraft.client.multiplayer.ClientLevel ownerLevel;

    public WaterWalk() {
        super("WaterWalk", "Walk on top of water.", Category.MOVEMENT);
        this.hoverHeight = new DoubleSetting("hoverHeight", "Height above surface", 0.0, 0.0, 0.4);
        this.lavaToo     = new BoolSetting("lavaToo", "Also walk on lava", false);
        this.forceSprint = new BoolSetting("forceSprint", "Force sprint on water", true);
        addSetting(hoverHeight);
        addSetting(lavaToo);
        addSetting(forceSprint);
    }

    @Override
    public void onTick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            resetSprint();
            owner = null;
            ownerLevel = null;
            return;
        }
        if (owner != mc.player || ownerLevel != mc.level) {
            resetSprint();
            owner = mc.player;
            ownerLevel = mc.level;
        }
        if (!mc.player.isSprinting()) { sprintOwned = false; sprintApplied = false; }

        // A passenger's position belongs to the vehicle and creative flight has its
        // own physics; writing either one fights the game and desyncs the server.
        if (mc.player.isPassenger() || mc.player.isSpectator()) { resetSprint(); return; }
        if (mc.player.getAbilities().flying) { resetSprint(); return; }

        BlockPos fluid = fluidBlockUnder(mc);
        if (fluid == null) { resetSprint(); return; }

        double surfaceY = fluidSurfaceY(mc, fluid);
        Vec3 pos = mc.player.position();
        // Below-surface distance is capped by the scan, so only an above-surface jump is a teleport.
        if (pos.y - surfaceY > MAX_SNAP) { resetSprint(); return; }
        if (surfaceY - pos.y > MAX_LIFT_DEPTH) { resetSprint(); return; }

        // Never pin into a block: if the space the player would occupy at the target
        // height is obstructed (a ceiling one cell above the water), skip the lift.
        double rise = Math.max(0.0, surfaceY - pos.y);
        var targetBox = mc.player.getBoundingBox().move(0, rise + 0.01, 0);
        // Block-only: other entities overlapping the raised box must not stop the hold.
        if (!mc.level.noBlockCollision(mc.player, targetBox)) { resetSprint(); return; }

        boolean held = pos.y <= surfaceY;
        if (held) {
            // At or under the surface: nudge upward with a bounded velocity so the
            // vanilla step lands on the surface instead of us rewriting position.
            double lift = Math.min(MAX_LIFT, (surfaceY - pos.y) * LIFT_GAIN);
            Vec3 vel = mc.player.getDeltaMovement();
            if (vel.y < lift) {
                mc.player.setDeltaMovement(vel.x, lift, vel.z);
            }
            // The surface is the supporting ground here, so the fall is paid for.
            mc.player.fallDistance = 0.0f;
        }

        // One sprint command per contact, not a local setter call every tick.
        if (held && forceSprint.get() && !mc.player.isShiftKeyDown()) {
            if (!sprintApplied) {
                sprintApplied = true;
                if (!mc.player.isSprinting()) { Stealth.setSprinting(mc, true); sprintOwned = true; }
            }
        } else {
            resetSprint();
        }
    }

    /** Clears the per-contact sprint latch and ownership together. */
    private void resetSprint() {
        sprintApplied = false;
        sprintOwned = false;
    }

    /** True only while the owned player is still standing on the owned fluid contact. */
    private boolean hasActiveContact(Minecraft mc) {
        if (mc == null || mc.player == null || mc.level == null) return false;
        if (mc.player != owner || mc.level != ownerLevel) return false;
        if (mc.player.isPassenger() || mc.player.isSpectator() || mc.player.getAbilities().flying) return false;
        BlockPos fluid = fluidBlockUnder(mc);
        if (fluid == null) return false;
        double surfaceY = fluidSurfaceY(mc, fluid);
        Vec3 pos = mc.player.position();
        if (pos.y > surfaceY || surfaceY - pos.y > MAX_LIFT_DEPTH) return false;
        double rise = Math.max(0.0, surfaceY - pos.y);
        var targetBox = mc.player.getBoundingBox().move(0, rise + 0.01, 0);
        return mc.level.noBlockCollision(mc.player, targetBox);
    }

    /** Source block directly under the feet, or null when there is no fluid to stand on. */
    private BlockPos fluidBlockUnder(Minecraft mc) {
        BlockPos feet = mc.player.blockPosition();
        if (isSource(mc, feet)) return feet;
        BlockPos below = feet.below();
        return isSource(mc, below) ? below : null;
    }

    /**
     * Surface Y of the contiguous matching source-fluid column starting at {@code fluid}.
     * The scan is capped at {@link #MAX_FLUID_SCAN} blocks; a different or non-source
     * fluid ends the column.
     */
    private double fluidSurfaceY(Minecraft mc, BlockPos fluid) {
        boolean water = mc.level.getFluidState(fluid).is(FluidTags.WATER);
        BlockPos top = fluid;
        for (int i = 0; i < MAX_FLUID_SCAN; i++) {
            BlockPos above = top.above();
            var state = mc.level.getFluidState(above);
            if (!state.isSource() || state.is(FluidTags.WATER) != water) break;
            top = above;
        }
        return top.getY() + mc.level.getFluidState(top).getHeight(mc.level, top) + hoverHeight.get();
    }

    private boolean isSource(Minecraft mc, BlockPos pos) {
        var fluidState = mc.level.getBlockState(pos).getFluidState();
        if (fluidState.is(FluidTags.WATER) || (lavaToo.get() && fluidState.is(FluidTags.LAVA)))
            return fluidState.isSource();
        return false;
    }

    @Override
    protected void onEnable() {
        resetSprint();
        owner = null;
        ownerLevel = null;
        UtilityClient.LOGGER.info("[WaterWalk] enabled");
    }

    @Override
    protected void onDisable() {
        Minecraft mc = Minecraft.getInstance();
        if (sprintOwned && hasActiveContact(mc) && mc.player.isSprinting()) {
            try { Stealth.setSprinting(mc, false); } catch (Throwable ignored) { }
        }
        resetSprint();
        owner = null;
        ownerLevel = null;
        UtilityClient.LOGGER.info("[WaterWalk] disabled");
    }
}
