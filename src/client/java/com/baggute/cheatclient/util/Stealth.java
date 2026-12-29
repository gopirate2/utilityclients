// language: Java, file: Stealth.java, target: Fabric 26.2
package com.baggute.cheatclient.util;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.component.PiercingWeapon;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Tick-phase arbiter for every module that touches the wire.
 *
 * <p>Three checks that used to live in each module separately now live here, so a
 * module cannot be written that violates them:
 *
 * <ul>
 *   <li><b>Phase separation.</b> A rotation packet and an interaction packet in the
 *       same tick is the shape a combat check looks for: the server sees a view that
 *       snaps onto the target and a hit resolved against it inside one 50 ms slice.
 *       Real hands rotate, then click. {@link #canAttack} refuses while
 *       {@link #rotatedThisTick()} is set, so the attack lands on the next tick.</li>
 *   <li><b>Reach.</b> {@link #reachLimit} is derived from the player's own
 *       {@code entityInteractionRange()}, not from a slider. The buffer is capped at
 *       {@link #REACH_BUFFER} blocks, which is inside the server's own tolerance and
 *       absorbs the ping spike between the check and the packet.</li>
 *   <li><b>Charge.</b> {@link #strengthReady} is the 0.95 floor. Anything lower is a
 *       hit the server resolves with a reduced damage multiplier and flags as an
 *       early swing.</li>
 * </ul>
 *
 * <p>{@link #attack} additionally guarantees at most one attack packet per tick. A
 * second attempt in the same tick is turned into a swing animation, which is what a
 * player holding a high click rate actually produces.
 */
public final class Stealth {

    /** Blocks of slack on top of {@code entityInteractionRange()}. */
    public static final double REACH_BUFFER = 0.5;

    /** Blocks of slack on top of {@code blockInteractionRange()}. */
    public static final double BLOCK_REACH_BUFFER = 0.5;

    /** Minimum attack charge. Below this the server sees an early swing. */
    public static final float MIN_ATTACK_STRENGTH = 0.95f;

    private Stealth() {}

    // ---- tick phase ----

    private static int tick;
    private static boolean rotatedThisTick;
    private static boolean attackedThisTick;
    private static boolean swappedThisTick;
    private static boolean interactedThisTick;
    private static LocalPlayer sessionPlayer;
    /** Pending hotbar restores: each entry is {slot, selection expected before retry}. */
    private static final java.util.ArrayDeque<int[]> restoreQueue = new java.util.ArrayDeque<>();
    /**
     * A release that could not go out when a module was disabled. The module stops
     * ticking, so Stealth retries this on later ticks (and drops it if the player's
     * use already ended or changed to a different item).
     */
    private static LocalPlayer pendingReleasePlayer;
    private static net.minecraft.world.item.ItemStack pendingReleaseUse;
    private static int lastRotationTick = -1;
    private static int lastAttackTick = -1;
    private static int lastSwapTick = -1;
    /** How far the target may drift before the staged silent aim is refreshed. */
    private static final float DIRECTED_AIM_TOLERANCE = 2.0f;
    /** A staged aim that cannot be delivered within this many ticks is abandoned. */
    private static final int DIRECTED_AIM_TIMEOUT_TICKS = 12;
    private static LocalPlayer directedPlayer;
    /** Module that owns the staged aim; another module must not cancel or replace it. */
    private static Object directedOwner;
    private static int directedTargetId = -1;
    private static float directedAimYaw, directedAimPitch;
    /** Tick the aim rotation went out; -1 when the server view is not aimed. */
    private static int directedAimTick = -1;
    private static int directedDriveTick = -1;
    /** Tick this staged aim sequence began; bounds total refreshes so it cannot livelock. */
    private static int directedStartTick = -1;
    /** The visible camera rotation when the silent aim rotation was sent. */
    private static float directedVisibleYaw, directedVisiblePitch;
    /** The server is still looking along the silent aim and needs the camera view back. */
    private static boolean directedRestorePending;
    private static Exchange exchange;
    private static boolean processingExchange;
    private static final class Exchange {
        final LocalPlayer player;
        final int source, destination;
        net.minecraft.world.item.ItemStack expectedSource, expectedDestination, expectedCursor;
        int phase, ticks, recoverTicks;
        Exchange(LocalPlayer player, int source, int destination) {
            this.player = player;
            this.source = source;
            this.destination = destination;
            capture();
        }
        void capture() {
            expectedSource = player.inventoryMenu.getSlot(source).getItem().copy();
            expectedDestination = player.inventoryMenu.getSlot(destination).getItem().copy();
            expectedCursor = player.inventoryMenu.getCarried().copy();
        }
    }

    /** Advances the clock and clears the per-tick flags. Called once per client tick. */
    public static void beginTick() {
        LocalPlayer current = Minecraft.getInstance().player;
        if (current != sessionPlayer) {
            reset();
            sessionPlayer = current;
        }
        tick++;
        rotatedThisTick = false;
        attackedThisTick = false;
        swappedThisTick = false;
        interactedThisTick = false;
        advanceExchange(Minecraft.getInstance());
        if (directedPlayer != null && directedPlayer != current) clearDirected();
        if (directedAimTick >= 0 && (tick - directedStartTick > DIRECTED_AIM_TIMEOUT_TICKS
                || tick - directedDriveTick > 2)) {
            abandonDirected();
        }
        if (directedRestorePending && directedPlayer == current && current != null) {
            Minecraft mc = Minecraft.getInstance();
            if (canRotate(mc) && current.connection != null) {
                current.connection.send(new ServerboundMovePlayerPacket.Rot(
                        current.getYRot(), current.getXRot(), current.onGround(), current.horizontalCollision));
                directedRestorePending = false;
                directedPlayer = null;
                directedOwner = null;
                markRotation();
            }
        }
        if (pendingReleasePlayer != null && current != null) {
            if (pendingReleasePlayer != current || !current.isUsingItem()
                    || pendingReleaseUse == null
                    || !net.minecraft.world.item.ItemStack.isSameItemSameComponents(
                            current.getUseItem(), pendingReleaseUse)) {
                pendingReleasePlayer = null;
                pendingReleaseUse = null;
            } else if (releaseUsingItem(Minecraft.getInstance())) {
                pendingReleasePlayer = null;
                pendingReleaseUse = null;
            }
        }
        if (!restoreQueue.isEmpty() && current != null) {
            // LIFO per-owner restores: unwinding the newest swap first lets chained
            // restores (A restored 0->1, then B swapped 1->2) walk back to the original
            // slot 0; a FIFO would drop A when B's swap changed the expected selection.
            int[] pending = restoreQueue.peekLast();
            if (current.isUsingItem()) {
                // A use is still active: swapping now would cancel it. Wait and keep
                // the entry; only the selection check may drop it.
            } else if (current.getInventory().getSelectedSlot() != pending[1]) {
                // The player (or another module) changed the selection: what this entry
                // expected is gone, so drop it rather than fighting over the hotbar.
                restoreQueue.pollLast();
            } else if (swapSlot(Minecraft.getInstance(), pending[0])) {
                restoreQueue.pollLast();
            }
        }
    }

    /** Monotonic client tick counter, starting at 1 on the first tick after load. */
    public static int tick() {
        return tick;
    }

    public static boolean rotatedThisTick() { return rotatedThisTick; }
    public static boolean attackedThisTick() { return attackedThisTick; }
    public static boolean swappedThisTick() { return swappedThisTick; }

    /** Ticks since the last rotation packet; {@link Integer#MAX_VALUE} if none yet. */
    public static int ticksSinceRotation() {
        return lastRotationTick < 0 ? Integer.MAX_VALUE : tick - lastRotationTick;
    }

    /** Ticks since the last attack packet; {@link Integer#MAX_VALUE} if none yet. */
    public static int ticksSinceAttack() {
        return lastAttackTick < 0 ? Integer.MAX_VALUE : tick - lastAttackTick;
    }

    public static int ticksSinceSwap() {
        return lastSwapTick < 0 ? Integer.MAX_VALUE : tick - lastSwapTick;
    }

    /** Marks that this tick's rotation went out. Blocks any attack in the same tick. */
    public static void markRotation() {
        rotatedThisTick = true;
        lastRotationTick = tick;
        com.baggute.cheatclient.module.misc.ActionTiming.consumed();
    }

    private static void markAttack() {
        attackedThisTick = true;
        lastAttackTick = tick;
        com.baggute.cheatclient.module.misc.ActionTiming.consumed();
    }

    private static void markSwap() {
        swappedThisTick = true;
        lastSwapTick = tick;
        com.baggute.cheatclient.module.misc.ActionTiming.consumed();
    }

    private static void clearDirected() {
        directedPlayer = null;
        directedOwner = null;
        directedTargetId = -1;
        directedAimTick = -1;
        directedDriveTick = -1;
        directedStartTick = -1;
        directedVisibleYaw = 0f;
        directedVisiblePitch = 0f;
        directedRestorePending = false;
    }

    /** Drop a staged aim; if a rotation is already on the wire, schedule its restore. */
    private static void abandonDirected() {
        if (directedAimTick >= 0) directedRestorePending = true;
        directedTargetId = -1;
        directedAimTick = -1;
        directedDriveTick = -1;
        directedStartTick = -1;
    }

    /** Module teardown: stop driving a staged aim and put the server view back. */
    public static void cancelDirected(Minecraft mc) {
        if (mc != null && mc.player != null && directedPlayer == mc.player) abandonDirected();
    }

    /** Module teardown that only releases an aim this owner actually staged. */
    public static void cancelDirected(Minecraft mc, Object owner) {
        if (mc != null && mc.player != null && directedPlayer == mc.player
                && directedOwner == owner) abandonDirected();
    }

    /** Clears the clock. Called when the client disconnects so ticks do not leak. */
    public static void reset() {
        tick = 0;
        rotatedThisTick = false;
        attackedThisTick = false;
        swappedThisTick = false;
        lastRotationTick = -1;
        lastAttackTick = -1;
        lastSwapTick = -1;
        clearDirected();
        restoreQueue.clear();
        pendingReleasePlayer = null;
        pendingReleaseUse = null;
        exchange = null;
        processingExchange = false;
        sessionPlayer = null;
        interactedThisTick = false;
        com.baggute.cheatclient.module.combat.AimPipeline.reset();
        com.baggute.cheatclient.module.misc.ActionTiming.reset();
    }

    // ---- reach ----

    /** Longest distance at which an entity attack is still accepted by the server. */
    public static double reachLimit(Player player) {
        if (player == null) return 3.0;
        // The Reach module's hook already returns the user's chosen crosshair
        // range. Stacking the latency buffer on top of that let a 6.0 setting
        // reach 6.5; an active extension is the cap, buffer included.
        player.entityInteractionRange(); // lets the Reach mixin record the raw vanilla value
        double baseline = com.baggute.cheatclient.module.combat.Reach.rawEntityRange(player) + REACH_BUFFER;
        double active = com.baggute.cheatclient.module.combat.Reach.activeExtension(player);
        // Never shrink below the inactive baseline (a 3.0 Reach setting used to lower
        // the limit from 3.5), and never stack the buffer on an active extension.
        return active > 0 ? Math.max(active, baseline) : baseline;
    }

    /** Longest distance at which a use-on-block is still accepted by the server. */
    public static double blockReachLimit(Player player) {
        return player == null ? 4.5 : player.blockInteractionRange() + BLOCK_REACH_BUFFER;
    }

    /**
     * Distance from the eye to the closest point on an entity's hitbox.
     *
     * <p>The eye-to-box measure, not {@code distanceTo}: centre distance understates
     * the real gap on a wide entity and overstates it on a tall one, and the server
     * measures the box.
     */
    public static double eyeToHitbox(Vec3 eye, AABB box) {
        double dx = Math.max(Math.max(box.minX - eye.x, 0), eye.x - box.maxX);
        double dy = Math.max(Math.max(box.minY - eye.y, 0), eye.y - box.maxY);
        double dz = Math.max(Math.max(box.minZ - eye.z, 0), eye.z - box.maxZ);
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    public static boolean inEntityReach(Player player, Entity target) {
        if (player == null || target == null) return false;
        return eyeToHitbox(player.getEyePosition(), target.getBoundingBox()) <= reachLimit(player);
    }

    public static boolean inBlockReach(Player player, BlockPos pos) {
        if (player == null || pos == null) return false;
        Vec3 eye = player.getEyePosition();
        Vec3 centre = new Vec3(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
        return eye.distanceTo(centre) <= blockReachLimit(player);
    }

    // ---- charge ----

    /** Attack charge sampled at vanilla's 0.5 partial tick. */
    public static float charge(Player player) {
        return player == null ? 0.0f : player.getAttackStrengthScale(0.5f);
    }

    /** True when the held item is charged enough to swing without a damage penalty. */
    public static boolean strengthReady(Player player) {
        return player != null && charge(player) >= MIN_ATTACK_STRENGTH;
    }

    // ---- arbitration ----

    /**
     * Whether an attack can go out on this tick.
     *
     * <p>False means "not yet", never "never": the caller leaves its target selected
     * and asks again next tick. Every refusal reason is a one-tick deferral except
     * reach, which is a real reject.
     */
    public static boolean canAttack(Minecraft mc, Entity target) {
        if (mc == null || mc.player == null || mc.gameMode == null) return false;
        if (!validTarget(mc.player, target) || !canInteract(mc)) return false;
        if (com.baggute.cheatclient.module.combat.AntiMiss.shouldBlock(mc.player, target)
                || com.baggute.cheatclient.module.combat.HitSelect.shouldBlock(mc, target)) return false;
        if (!strengthReady(mc.player)) return false;
        return inEntityReach(mc.player, target);
    }

    /**
     * Sends one attack packet, or a swing when this tick's packet is already spent.
     *
     * @return true when a real attack went out
     */
    public static boolean attack(Minecraft mc, Entity target) {
        return attack(mc, target, true);
    }

    /**
     * Same as {@link #attack(Minecraft, Entity)} with the animation suppressed.
     *
     * @param swingAnimation false to send the interaction without the arm swing
     */
    public static boolean attack(Minecraft mc, Entity target, boolean swingAnimation) {
        return fire(mc, target, swingAnimation, MIN_ATTACK_STRENGTH);
    }

    /** Sends a burst attack while retaining target, reach and per-tick arbitration. */
    public static boolean attackUncharged(Minecraft mc, Entity target, boolean swingAnimation) {
        return fire(mc, target, swingAnimation, 0.0f);
    }

    public static boolean attack(Minecraft mc, Entity target, boolean swingAnimation, float minimumCharge) {
        if (!Float.isFinite(minimumCharge)) return false;
        // The documented 0.95 floor is the minimum for a normal swing. Only the
        // explicit shield-pressure paths call attackUncharged()/attackDirected()
        // below; a per-module "minimum charge" setting may raise the floor, never
        // lower it below the server's damage-penalty threshold.
        return fire(mc, target, swingAnimation,
                Math.max(MIN_ATTACK_STRENGTH, Math.min(1.0f, minimumCharge)));
    }

    /**
     * Staged "silent aim" attack. The aim rotation is a server-only packet on its
     * own tick, the hit follows on a later tick once that view is on the wire, and
     * the visible view is restored on a later tick again. The local camera is never
     * modified by this path.
     *
     * <p>The previous body emitted {@code Rot(aim) -> attack -> Rot(restore)} inside
     * one 50 ms slice. A rotation packet and an interaction packet in the same slice
     * is the textbook snap-hit shape, and it also bypassed the per-tick arbiter.
     * Callers ask again every tick while they want the hit; this method returns
     * false while the aim is still travelling and true once the attack went out.
     */
    public static boolean attackDirected(Minecraft mc, Entity target, float yaw, float pitch,
                                         boolean swingAnimation, float minimumCharge) {
        return attackDirected(null, mc, target, yaw, pitch, swingAnimation, minimumCharge);
    }

    /**
     * Owner-tagged form. AutoMace and AutoStunSlam share one staged aim; a request
     * from a module that does not own it must not cancel or replace that aim.
     */
    public static boolean attackDirected(Object owner, Minecraft mc, Entity target, float yaw, float pitch,
                                         boolean swingAnimation, float minimumCharge) {
        if (!Float.isFinite(yaw) || !Float.isFinite(pitch) || !Float.isFinite(minimumCharge)
                || mc == null || mc.player == null || mc.gameMode == null
                || target == null || mc.player.connection == null) return false;
        LocalPlayer player = mc.player;
        float clampedPitch = Math.max(-90.0f, Math.min(90.0f, pitch));
        float floor = Math.max(MIN_ATTACK_STRENGTH, Math.min(1.0f, minimumCharge));
        if (directedPlayer != null && directedPlayer != player) clearDirected();
        boolean staged = directedPlayer == player && directedAimTick >= 0;
        if (staged && directedOwner != null && directedOwner != owner) return false;
        boolean blocked = com.baggute.cheatclient.module.combat.AntiMiss.shouldBlock(player, target)
                || com.baggute.cheatclient.module.combat.HitSelect.shouldBlock(mc, target);
        if (!validTarget(player, target) || charge(player) < floor || blocked) {
            if (directedPlayer == player) abandonDirected();
            return false;
        }

        if (directedPlayer == player && directedAimTick >= 0) {
            if (player.isPassenger()) {
                // While riding, vanilla's LocalPlayer.tick resends the camera rotation on
                // the wire every tick before modules run. A server-only aim cannot survive
                // that, so never fire from a stale staged view.
                abandonDirected();
                return false;
            }
            directedDriveTick = tick;
            if (directedTargetId != target.getId()) { abandonDirected(); return false; }
            float drift = Math.max(Math.abs(net.minecraft.util.Mth.wrapDegrees(yaw - directedAimYaw)),
                    Math.abs(clampedPitch - directedAimPitch));
            // If the player moved the camera after the aim packet, vanilla's own
            // rotation packet has overwritten the silent aim on the wire. Refresh
            // the aim on a fresh rotation tick instead of hitting from the visible
            // view (or missing with a stale aim).
            boolean cameraMoved = Math.abs(net.minecraft.util.Mth.wrapDegrees(
                    player.getYRot() - directedVisibleYaw)) > 0.01f
                    || Math.abs(player.getXRot() - directedVisiblePitch) > 0.01f;
            if (drift > DIRECTED_AIM_TOLERANCE || cameraMoved) {
                // The target moved out of the aimed cone. Refresh the server view on
                // a fresh rotation tick and let the hit wait for it again.
                if (tick > directedAimTick && canRotate(mc)) {
                    player.connection.send(new ServerboundMovePlayerPacket.Rot(
                            yaw, clampedPitch, player.onGround(), player.horizontalCollision));
                    directedAimYaw = yaw;
                    directedAimPitch = clampedPitch;
                    directedAimTick = tick;
                    // directedStartTick deliberately stays at the first staging tick:
                    // continuous target drift refreshes the aim but must not extend the
                    // timeout forever (the previous code livelocked under movement).
                    directedVisibleYaw = player.getYRot();
                    directedVisiblePitch = player.getXRot();
                    markRotation();
                }
                return false;
            }
            if (tick <= directedAimTick) return false;
            if (fire(mc, target, swingAnimation, floor)) {
                directedAimTick = -1;
                directedTargetId = -1;
                directedDriveTick = -1;
                directedStartTick = -1;
                directedRestorePending = true;
                return true;
            }
            return false;
        }

        // No staged aim. If the visible view already covers the target, vanilla has
        // put that rotation on the wire and the click can go out on this tick.
        if (directedRestorePending) return false;
        float localYawError = Math.abs(net.minecraft.util.Mth.wrapDegrees(yaw - player.getYRot()));
        float localPitchError = Math.abs(clampedPitch - player.getXRot());
        if (localYawError <= 1.0f && localPitchError <= 1.0f)
            return fire(mc, target, swingAnimation, floor);

        if (player.isPassenger()) return false;
        if (!canRotate(mc)) return false;
        player.connection.send(new ServerboundMovePlayerPacket.Rot(
                yaw, clampedPitch, player.onGround(), player.horizontalCollision));
        directedPlayer = player;
        directedOwner = owner;
        directedTargetId = target.getId();
        directedAimYaw = yaw;
        directedAimPitch = clampedPitch;
        directedAimTick = tick;
        directedDriveTick = tick;
        directedStartTick = tick;
        directedVisibleYaw = player.getYRot();
        directedVisiblePitch = player.getXRot();
        markRotation();
        return false;
    }

    private static boolean fire(Minecraft mc, Entity target, boolean swingAnimation, float minimumCharge) {
        if (mc == null || mc.player == null || mc.gameMode == null) return false;
        if (!validTarget(mc.player, target) || !canInteract(mc)) return false;
        if (com.baggute.cheatclient.module.combat.AntiMiss.shouldBlock(mc.player, target)
                || com.baggute.cheatclient.module.combat.HitSelect.shouldBlock(mc, target)) return false;
        if (charge(mc.player) < minimumCharge) return false;
        if (!inEntityReach(mc.player, target)) return false;

        PiercingWeapon piercing = mc.player.getMainHandItem().get(net.minecraft.core.component.DataComponents.PIERCING_WEAPON);
        if (piercing != null) return attack(mc, piercing, target);
        mc.gameMode.attack(mc.player, target);
        if (swingAnimation) mc.player.swing(InteractionHand.MAIN_HAND);
        markAttack();
        return true;
    }

    /**
     * Sends one piercing attack (a spear STAB), under the same arbitration as a
     * plain attack: no rotation or swap on this tick, one interaction per tick, and
     * the target inside interaction range.
     *
     * @return true when the STAB went out
     */
    public static boolean piercingAttack(Minecraft mc, PiercingWeapon weapon, Entity target) {
        return attack(mc, weapon, target);
    }

    public static boolean attack(Minecraft mc, PiercingWeapon weapon, Entity target) {
        if (!canAttack(mc, weapon, target)) return false;
        mc.gameMode.piercingAttack(weapon);
        mc.player.swing(InteractionHand.MAIN_HAND);
        markAttack();
        return true;
    }

    /**
     * Convenience form of {@link #lungeAttack(Minecraft, int, Entity, boolean)}:
     * the spear slot is selected on one tick and the stab goes out on a later tick
     * once the server already knows the spear is held.
     */
    public static boolean attack(Minecraft mc, int spearSlot, Entity target) {
        return lungeAttack(mc, spearSlot, target, false);
    }

    /**
     * Staged spear lunge: the carried-item packet goes out alone (returns false)
     * and the stab follows on a later tick. The previous atomic body sent both in
     * one 50 ms slice, so the server resolved the stab against the previous hotbar
     * slot. An intentional miss makes an empty swing; a null target alone would
     * still find spear victims.
     */
    public static boolean lungeAttack(Minecraft mc, int spearSlot, Entity target, boolean intentionalMiss) {
        if (!canInteract(mc) || !strengthReady(mc.player) || spearSlot < 0 || spearSlot > 8) return false;
        if (target != null && (!validTarget(mc.player, target) || !inEntityReach(mc.player, target)
                || com.baggute.cheatclient.module.combat.AntiMiss.shouldBlock(mc.player, target)
                || com.baggute.cheatclient.module.combat.HitSelect.shouldBlock(mc, target))) return false;
        PiercingWeapon weapon = mc.player.getInventory().getItem(spearSlot)
                .get(net.minecraft.core.component.DataComponents.PIERCING_WEAPON);
        if (weapon == null || mc.player.getCooldowns().isOnCooldown(mc.player.getInventory().getItem(spearSlot))) return false;
        // One packet class per tick: the carried-item packet goes out alone and
        // the stab follows on a later tick once the server already knows the spear
        // is held. The previous body sent both in the same 50 ms slice, so the
        // server resolved the stab against the previous hotbar slot.
        if (mc.player.getInventory().getSelectedSlot() != spearSlot) {
            swapSlot(mc, spearSlot);
            return false;
        }
        if (!intentionalMiss) mc.gameMode.piercingAttack(weapon);
        mc.player.swing(InteractionHand.MAIN_HAND);
        markAttack();
        return true;
    }

    /** An air STAB has no entity reach to test, but retains phase and charge gates. */
    public static boolean canAttack(Minecraft mc, PiercingWeapon weapon, Entity target) {
        if (weapon == null || mc == null || mc.player == null || !canInteract(mc)
                || !strengthReady(mc.player)
                || !weapon.equals(mc.player.getMainHandItem().get(net.minecraft.core.component.DataComponents.PIERCING_WEAPON))) return false;
        return target == null || canAttack(mc, target);
    }

    /**
     * Animation only. Sends the swing packet and nothing the server can resolve as a
     * hit, which is what a click that landed on air produces.
     */
    public static void swing(Minecraft mc) {
        if (mc == null || mc.player == null) return;
        mc.player.swing(InteractionHand.MAIN_HAND);
    }

    private static java.lang.reflect.Method sprintSender;
    private static java.lang.reflect.Field serverSprint;
    public static boolean serverSprinting(LocalPlayer player) {
        try {
            if (serverSprint == null) { serverSprint = LocalPlayer.class.getDeclaredField("wasSprinting"); serverSprint.setAccessible(true); }
            return player != null && serverSprint.getBoolean(player);
        } catch (ReflectiveOperationException ignored) { return false; }
    }
    /** Uses vanilla's command sender so its cached sprint state cannot emit duplicate commands. */
    public static void setSprinting(Minecraft mc, boolean sprinting) {
        if (mc == null || mc.player == null || mc.player.connection == null) return;
        mc.player.setSprinting(sprinting);
        try {
            if (sprintSender == null) {
                sprintSender = net.minecraft.client.player.LocalPlayer.class.getDeclaredMethod("sendIsSprintingIfNeeded");
                sprintSender.setAccessible(true);
            }
            sprintSender.invoke(mc.player);
        } catch (ReflectiveOperationException failure) {
            com.baggute.cheatclient.UtilityClient.LOGGER.error("Sprint reset sender failed", failure);
        }
    }

    /**
     * Sends a carried-item packet and marks the swap phase.
     *
     * <p>A swap on the same tick as an attack makes the server resolve the hit against
     * an item the player was not holding when the attack packet was authored. The
     * gate refuses in that direction too: a swap is deferred to the tick after the
     * attack, and the attack is deferred to the tick after the swap.
     *
     * @return true when the packet was sent
     */
    public static boolean swapSlot(Minecraft mc, int slot) {
        if (mc == null || mc.player == null || mc.player.connection == null) return false;
        if (slot < 0 || slot > 8) return false;
        if (mc.player.getInventory().getSelectedSlot() == slot) return true;
        if (mc.gui.screen() != null || mc.isPaused() || !PhysicalInput.focused(mc)) return false;
        if (swapBlocked()) return false;

        mc.player.getInventory().setSelectedSlot(slot);
        if (mc.player.connection != null) {
            sendCarriedItem(mc, slot);
        }
        markSwap();
        return true;
    }

    private static java.lang.reflect.Field carriedIndex;
    /** Keep vanilla's carried-item cache aligned with the explicit selection packet. */
    private static void sendCarriedItem(Minecraft mc, int slot) {
        mc.player.connection.send(new ServerboundSetCarriedItemPacket(slot));
        if (mc.gameMode == null) return;
        try {
            if (carriedIndex == null) { carriedIndex = net.minecraft.client.multiplayer.MultiPlayerGameMode.class.getDeclaredField("carriedIndex"); carriedIndex.setAccessible(true); }
            carriedIndex.setInt(mc.gameMode, slot);
        } catch (ReflectiveOperationException failure) {
            com.baggute.cheatclient.UtilityClient.LOGGER.error("Carried-item cache sync failed", failure);
        }
    }

    /** True when an interaction this tick would collide with a swap on the wire. */
    public static boolean swapBlocked() {
        return swappedThisTick || rotatedThisTick || attackedThisTick || interactedThisTick
                || ticksSinceRotation() == 1
                || (exchange != null && exchange.phase < 3 && !processingExchange)
                || !com.baggute.cheatclient.module.misc.ActionTiming.ready();
    }

    /** Lifecycle cleanup retries on the next tick without bypassing arbitration. */
    public static void restoreSlot(Minecraft mc, int slot) {
        if (mc == null || mc.player == null || slot < 0 || slot > 8) return;
        // Never swap while an item is in use: swapping cancels the use. Queue the
        // restore and let beginTick send it once the use has finished.
        if (!mc.player.isUsingItem() && swapSlot(mc, slot)) return;
        int expected = mc.player.getInventory().getSelectedSlot();
        // Re-queue at the tail: the newest request must be the first unwound by
        // the LIFO drain, even when it refreshes an entry already in the queue.
        restoreQueue.removeIf(pending -> pending[0] == slot);
        if (restoreQueue.size() >= 16) restoreQueue.poll();
        restoreQueue.add(new int[]{slot, expected});
    }

    public static boolean canRotate(Minecraft mc) {
        return mc != null && mc.player != null && mc.level != null && mc.gui.screen() == null
                && !mc.isPaused() && PhysicalInput.focused(mc) && !rotatedThisTick
                && !attackedThisTick && !swappedThisTick && !interactedThisTick && exchange == null
                && com.baggute.cheatclient.module.misc.ActionTiming.ready();
    }

    public static boolean canInteract(Minecraft mc) {
        return mc != null && mc.player != null && mc.gameMode != null
                && mc.player.connection != null && mc.level != null
                && mc.gui.screen() == null && !mc.isPaused() && PhysicalInput.focused(mc) && mc.player.isAlive()
                && !mc.player.isSpectator() && !swapBlocked();
    }

    public static void markInteraction() {
        interactedThisTick = true;
        com.baggute.cheatclient.module.misc.ActionTiming.consumed();
    }

    public static net.minecraft.world.InteractionResult useItem(Minecraft mc, InteractionHand hand) {
        if (!canInteract(mc)) return net.minecraft.world.InteractionResult.FAIL;
        net.minecraft.world.InteractionResult result = mc.gameMode.useItem(mc.player, hand);
        if (result != net.minecraft.world.InteractionResult.FAIL) markInteraction();
        return result;
    }

    /**
     * Phase-gated release of the currently used item. A release is an
     * interaction packet class, so it must not share a tick with a rotation or a
     * carried-item swap.
     */
    public static boolean releaseUsingItem(Minecraft mc) {
        if (!canInteract(mc) || mc.player == null || mc.gameMode == null) return false;
        if (!mc.player.isUsingItem()) return true;
        mc.gameMode.releaseUsingItem(mc.player);
        markInteraction();
        return true;
    }

    /**
     * Releases the current use now, or on a later tick through {@link #beginTick()}
     * when the arbiter/screen/pause currently refuses. For module teardown paths that
     * run once and then stop ticking.
     */
    public static boolean releaseUsingItemOrQueue(Minecraft mc) {
        if (mc == null || mc.player == null || mc.gameMode == null) return false;
        if (!mc.player.isUsingItem()) return true;
        if (releaseUsingItem(mc)) return true;
        pendingReleasePlayer = mc.player;
        pendingReleaseUse = mc.player.getUseItem().copy();
        return false;
    }

    /** Select and use one hotbar item as one ordered interaction, without an equip-only tick. */
    public static net.minecraft.world.InteractionResult useItemSelected(Minecraft mc, InteractionHand hand,
            int slot, String expectedItem, float yaw, float pitch) {
        if (!canInteract(mc) || hand == null || slot < 0 || slot > 8 || expectedItem == null
                || !Float.isFinite(yaw) || !Float.isFinite(pitch))
            return net.minecraft.world.InteractionResult.FAIL;
        LocalPlayer player = mc.player;
        var stack = hand == InteractionHand.OFF_HAND ? player.getOffhandItem() : player.getInventory().getItem(slot);
        if (!ModuleUtils.matches(stack, expectedItem) || player.getCooldowns().isOnCooldown(stack))
            return net.minecraft.world.InteractionResult.FAIL;
        // A carried-item packet and an item-use packet must not share a tick: the
        // server resolves the use against the slot it knew before the swap.
        if (hand == InteractionHand.MAIN_HAND && player.getInventory().getSelectedSlot() != slot) {
            swapSlot(mc, slot);
            return net.minecraft.world.InteractionResult.PASS;
        }
        float oldYaw = player.getYRot(), oldPitch = player.getXRot();
        try {
            player.setYRot(yaw);
            player.setXRot(net.minecraft.util.Mth.clamp(pitch, -90.0f, 90.0f));
            net.minecraft.world.InteractionResult result = mc.gameMode.useItem(player, hand);
            // Only a use that actually went out spends the tick's interaction budget;
            // a FAIL sent no packet, so callers may retry another item this tick.
            if (result != net.minecraft.world.InteractionResult.FAIL) markInteraction();
            return result;
        } finally {
            player.setYRot(oldYaw);
            player.setXRot(oldPitch);
        }
    }

    /** The use-item packet carries its own direction; retain the visible view. */
    public static net.minecraft.world.InteractionResult useItemDirected(Minecraft mc, InteractionHand hand,
            float yaw, float pitch) {
        if (!canInteract(mc) || !Float.isFinite(yaw) || !Float.isFinite(pitch))
            return net.minecraft.world.InteractionResult.FAIL;
        LocalPlayer player = mc.player;
        float oldYaw = player.getYRot(), oldPitch = player.getXRot();
        try {
            player.setYRot(yaw);
            player.setXRot(net.minecraft.util.Mth.clamp(pitch, -90.0f, 90.0f));
            return useItem(mc, hand);
        } finally {
            player.setYRot(oldYaw);
            player.setXRot(oldPitch);
        }
    }

    public static net.minecraft.world.InteractionResult useItemOn(Minecraft mc, InteractionHand hand,
            net.minecraft.world.phys.BlockHitResult hit) {
        if (!canInteract(mc) || hit == null || !inBlockReach(mc.player, hit.getBlockPos())
                || mc.player.getEyePosition().distanceTo(hit.getLocation()) > blockReachLimit(mc.player))
            return net.minecraft.world.InteractionResult.FAIL;
        net.minecraft.world.InteractionResult result = mc.gameMode.useItemOn(mc.player, hand, hit);
        markInteraction();
        return result;
    }

    /**
     * Right-click on an entity, under the same interaction phase as a block use.
     *
     * <p>A module that calls {@code gameMode.interact} directly can put an entity
     * interaction on the same tick as a rotation or a swap, which is the two-packets-
     * one-slice shape the arbiter exists to prevent.
     */
    public static net.minecraft.world.InteractionResult interact(Minecraft mc, Entity entity,
            net.minecraft.world.phys.EntityHitResult hit, InteractionHand hand) {
        if (!canInteract(mc) || entity == null || hit == null || hit.getEntity() != entity
                || !entity.isAlive() || !inEntityReach(mc.player, entity)) return net.minecraft.world.InteractionResult.FAIL;
        net.minecraft.world.InteractionResult result = mc.gameMode.interact(mc.player, entity, hit, hand);
        markInteraction();
        return result;
    }

    /** Inventory mutation overload; menu IDs are always taken from the current menu. */
    public static boolean swapSlot(Minecraft mc, int menuSlot, int button,
            net.minecraft.world.inventory.ContainerInput input) {
        if (mc == null || mc.player == null || mc.gameMode == null || swapBlocked()) return false;
        var menu = mc.player.containerMenu;
        if (menu == null || menuSlot < 0 || menuSlot >= menu.slots.size()) return false;
        if (input == net.minecraft.world.inventory.ContainerInput.SWAP && (button < 0 || (button > 8 && button != 40))) return false;
        mc.gameMode.handleContainerInput(menu.containerId, menuSlot, button, input, mc.player);
        markSwap();
        return true;
    }

    /** Queues a player-menu exchange. Non-hotbar clicks advance once per tick. */
    public static boolean swapSlot(Minecraft mc, int sourceMenu, int destinationMenu) {
        if (mc == null || mc.player == null || mc.gameMode == null || swapBlocked()
                || mc.player.containerMenu != mc.player.inventoryMenu
                || !mc.player.containerMenu.getCarried().isEmpty()
                || sourceMenu < 5 || sourceMenu > 45 || destinationMenu < 5 || destinationMenu > 45) return false;
        if (sourceMenu == destinationMenu) return true;
        if (destinationMenu == 45)
            return swapSlot(mc, sourceMenu, 40, net.minecraft.world.inventory.ContainerInput.SWAP);
        if (destinationMenu >= 36 && destinationMenu <= 44)
            return swapSlot(mc, sourceMenu, destinationMenu - 36, net.minecraft.world.inventory.ContainerInput.SWAP);
        var source = mc.player.inventoryMenu.getSlot(sourceMenu);
        var destination = mc.player.inventoryMenu.getSlot(destinationMenu);
        if (!source.mayPickup(mc.player) || !destination.mayPickup(mc.player)
                || (!source.getItem().isEmpty() && !destination.mayPlace(source.getItem()))
                || (!destination.getItem().isEmpty() && !source.mayPlace(destination.getItem()))) return false;
        exchange = new Exchange(mc.player, sourceMenu, destinationMenu);
        advanceExchange(mc);
        return true;
    }

    private static boolean exact(net.minecraft.world.item.ItemStack a, net.minecraft.world.item.ItemStack b) {
        return (a.isEmpty() && b.isEmpty()) || (!a.isEmpty() && !b.isEmpty()
                && a.getCount() == b.getCount()
                && net.minecraft.world.item.ItemStack.isSameItemSameComponents(a, b));
    }

    private static void advanceExchange(Minecraft mc) {
        Exchange job = exchange;
        if (job == null) return;
        if (mc.player != job.player || mc.gameMode == null) { exchange = null; return; }
        if (mc.player.containerMenu != mc.player.inventoryMenu || mc.isPaused()) return;
        if (++job.ticks > 120 || !exact(job.expectedSource, mc.player.inventoryMenu.getSlot(job.source).getItem())
                || !exact(job.expectedDestination, mc.player.inventoryMenu.getSlot(job.destination).getItem())
                || !exact(job.expectedCursor, mc.player.inventoryMenu.getCarried())) job.phase = 3;
        processingExchange = true;
        try {
            if (job.phase < 3) {
                int slot = job.phase == 1 ? job.destination : job.source;
                if (!swapSlot(mc, slot, 0, net.minecraft.world.inventory.ContainerInput.PICKUP)) return;
                job.phase++;
                job.capture();
            } else if (!mc.player.inventoryMenu.getCarried().isEmpty()) {
                // Cancelled exchanges retain their cursor; return it without dropping items.
                if (++job.recoverTicks > 20) {
                    // Nothing accepts the carried stack (full inventory). Never hold
                    // the whole arbiter hostage: the cursor item stays with the player
                    // and every other action resumes.
                    exchange = null;
                    return;
                }
                var carried = mc.player.inventoryMenu.getCarried();
                for (int slot = 9; slot <= 44; slot++) {
                    var destination = mc.player.inventoryMenu.getSlot(slot);
                    var item = destination.getItem();
                    if (destination.mayPlace(carried) && (item.isEmpty()
                            || (net.minecraft.world.item.ItemStack.isSameItemSameComponents(item, carried)
                            && item.getCount() + carried.getCount() <= destination.getMaxStackSize(carried)))) {
                        swapSlot(mc, slot, 0, net.minecraft.world.inventory.ContainerInput.PICKUP);
                        break;
                    }
                }
            }
            if (job.phase >= 3 && mc.player.inventoryMenu.getCarried().isEmpty()) exchange = null;
        } finally { processingExchange = false; }
    }

    /**
     * Convenience for the common "is this entity still a legal target" test used by
     * every combat module before it spends a tick on aiming.
     */
    public static boolean validTarget(LocalPlayer player, Entity target) {
        if (player == null || target == null) return false;
        if (target == player || !target.isAlive() || !target.isAttackable()
                || com.baggute.cheatclient.friends.FriendsManager.isFriend(target)) return false;
        return inEntityReach(player, target);
    }
}
