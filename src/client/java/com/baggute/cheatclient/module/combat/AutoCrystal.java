// language: Java, file: AutoCrystal.java, target: Fabric 26.2
package com.baggute.cheatclient.module.combat;

import com.baggute.cheatclient.util.Stealth;

import com.baggute.cheatclient.module.Category;
import com.baggute.cheatclient.module.Module;
import com.baggute.cheatclient.settings.BoolSetting;
import com.baggute.cheatclient.settings.DoubleSetting;
import com.baggute.cheatclient.settings.IntSetting;
import com.baggute.cheatclient.util.ModuleUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * Placed-base crystal cycle: obsidian under the target, a crystal on it, then a
 * detonation by attacking the crystal entity.
 *
 * <pre>
 *   BASE     useItemOn obsidian on the top face of the support block
 *   CRYSTAL  useItemOn end_crystal on the top face of the obsidian
 *   BOOM     gameMode.attack on the crystal entity
 * </pre>
 *
 * <p>One action per tick. The carried-item packet has to be acknowledged before the
 * use packet, and {@code Placement.Result.WAITING} is what buys that tick - the old
 * code collapsed "swapped the item" and "placed the block" into one boolean and
 * advanced the stage without a block ever existing.
 *
 * <p>Every stage re-validates the world before it sends anything. A stage that trusts
 * its predecessor is a stage that sends a use packet into a cell the server already
 * refused, which is the other half of why this module appeared to do nothing: the
 * packets went out, the server dropped them, and the state machine marched on.
 */
public class AutoCrystal extends Module {

    private static final String ITEM_OBSIDIAN = "obsidian";
    private static final String ITEM_CRYSTAL = "end_crystal";
    private static final String ENTITY_CRYSTAL = "end_crystal";

    /** Ticks a single stage may spend waiting before the cycle gives up. */
    private static final int STAGE_TIMEOUT = 40;
    /** Ticks to wait for the server to spawn the crystal entity after the placement. */
    private static final int SPAWN_TIMEOUT = 20;

    private final DoubleSetting range;
    private final IntSetting placeDelay;
    private final BoolSetting detonate;
    private final BoolSetting onlyWhileClicking;

    private Stage stage = Stage.IDLE;
    private int cooldown = 0;
    private int stageTicks = 0;
    private BlockPos basePos = null;
    private int originalSlot = -1;
    private int ownedSlot = -1;
    private Player trackedPlayer = null;
    private Level trackedLevel = null;

    private enum Stage { IDLE, BASE, CRYSTAL, BOOM }

    public AutoCrystal() {
        super("AutoCrystal", "Places obsidian, spawns a crystal and detonates it.", Category.COMBAT);

        this.range = new DoubleSetting("range", "Target range", 4.5, 2.0, 6.0);
        this.placeDelay = new IntSetting("placeDelay", "Ticks between cycles", 4, 1, 20);
        this.detonate = new BoolSetting("detonate", "Detonate the crystal", true);
        this.onlyWhileClicking = new BoolSetting("onlyWhileClicking", "Only run while left-click held", false);

        addSetting(range);
        addSetting(placeDelay);
        addSetting(detonate);
        addSetting(onlyWhileClicking);
    }

    @Override
    public void onTick() {
        Minecraft mc = Minecraft.getInstance();
        // The cycle belongs to one world and one local player. Drop it on disconnect
        // or world change before the null guard returns and leaves the stage armed.
        if (mc.player != trackedPlayer || mc.level != trackedLevel) {
            if (mc.player != trackedPlayer) {
                // The old selection died with the old player; never restore it into a new one.
                originalSlot = -1;
                ownedSlot = -1;
            }
            reset(mc);
            cooldown = 0;
            trackedPlayer = mc.player;
            trackedLevel = mc.level;
        }
        if (mc.player == null || mc.level == null || mc.gameMode == null) return;
        if (mc.gui.screen() != null || mc.isPaused()) return;
        if (ownedSlot >= 0 && mc.player.getInventory().getSelectedSlot() != ownedSlot) {
            // Manual scroll hands the selection back to the player.
            originalSlot = -1;
            ownedSlot = -1;
        }

        if (cooldown > 0) cooldown--;

        if (stage == Stage.IDLE) {
            begin(mc);
            return;
        }

        if (++stageTicks > STAGE_TIMEOUT) { reset(mc); return; }

        switch (stage) {
            case BASE -> tickBase(mc);
            case CRYSTAL -> tickCrystal(mc);
            case BOOM -> tickBoom(mc);
            default -> { }
        }
    }

    /** Places the obsidian the crystal will stand on. */
    private void tickBase(Minecraft mc) {
        if (onlyWhileClicking.get() && !mc.options.keyAttack.isDown()) { reset(mc); return; }
        if (basePos == null) { reset(mc); return; }

        // Strict: the cell must still be empty and the ground under it still solid, or
        // the use packet goes to a cell the server refuses and the stage lies about it.
        if (!mc.level.getBlockState(basePos).canBeReplaced()) { reset(mc); return; }
        if (!Placement.supportIsSolid(mc, basePos)) { reset(mc); return; }
        if (!Placement.has(mc, ITEM_OBSIDIAN)) { reset(mc); return; }

        Placement.Result result = place(mc, ITEM_OBSIDIAN, basePos.below());
        if (result == Placement.Result.WAITING) return;
        if (result != Placement.Result.USED) { reset(mc); return; }

        // The block has to exist before the crystal stage can click it.
        if (!mc.level.getBlockState(basePos).is(Blocks.OBSIDIAN)) { reset(mc); return; }
        advance(Stage.CRYSTAL);
    }

    /** Spawns the crystal on the obsidian. */
    private void tickCrystal(Minecraft mc) {
        if (onlyWhileClicking.get() && !mc.options.keyAttack.isDown()) { reset(mc); return; }
        if (basePos == null) { reset(mc); return; }

        // Strict: EndCrystalItem refuses anything that is not obsidian or bedrock, and
        // it refuses a volume that already holds an entity. Both are checked here so a
        // failed cycle does not keep clicking for forty ticks.
        if (!mc.level.getBlockState(basePos).is(Blocks.OBSIDIAN)) { reset(mc); return; }
        if (!mc.level.getBlockState(basePos.above()).canBeReplaced()) { reset(mc); return; }
        if (!Placement.has(mc, ITEM_CRYSTAL)) { reset(mc); return; }

        Placement.Result result = place(mc, ITEM_CRYSTAL, basePos);
        if (result == Placement.Result.WAITING) return;
        if (result != Placement.Result.USED) { reset(mc); return; }

        cooldown = placeDelay.get();
        if (!detonate.get()) { reset(mc); return; }
        advance(Stage.BOOM);
    }

    /** Detonates: the crystal entity is attacked, which is the vanilla trigger. */
    private void tickBoom(Minecraft mc) {
        if (onlyWhileClicking.get() && !mc.options.keyAttack.isDown()) { reset(mc); return; }
        Entity crystal = findCrystal(mc);
        if (crystal == null) {
            // The entity only exists after the server's add-entity packet. Wait for it,
            // but not forever: a placement the server refused never produces one.
            if (stageTicks > SPAWN_TIMEOUT) reset(mc);
            return;
        }
        // Eye-to-box against the arbiter's limit: the same measure the server resolves.
        if (!Stealth.inEntityReach(mc.player, crystal)) { reset(mc); return; }

        // Stage the crystal aim server-side: vanilla resolves an attack against the
        // player's current view, and the player was looking at the base, not the
        // crystal that popped above it. attackDirected rotates first (camera untouched)
        // and hits on a later tick.
        Vec3 aim = AimPipeline.closestPoint(crystal, mc.player.getEyePosition(1.0f), 0);
        Vec3 delta = aim.subtract(mc.player.getEyePosition(1.0f));
        float yaw = (float) (Math.toDegrees(Math.atan2(delta.z, delta.x)) - 90);
        float pitch = (float) -Math.toDegrees(Math.atan2(delta.y, Math.hypot(delta.x, delta.z)));
        if (!Stealth.attackDirected(this, mc, crystal, yaw, pitch, true, Stealth.MIN_ATTACK_STRENGTH)) return;
        reset(mc);
        cooldown = placeDelay.get();
    }

    /** Placement picks the item slot through the arbiter; track what it changed. */
    private Placement.Result place(Minecraft mc, String item, BlockPos support) {
        int before = mc.player.getInventory().getSelectedSlot();
        Placement.Result result = Placement.useOn(mc, item, support);
        int after = mc.player.getInventory().getSelectedSlot();
        if (after != before) {
            if (originalSlot < 0) originalSlot = before;
            ownedSlot = after;
        }
        return result;
    }

    /** Runs from IDLE: picks the base spot and starts the cycle. */
    private void begin(Minecraft mc) {
        if (cooldown > 0 || stage != Stage.IDLE) return;
        if (onlyWhileClicking.get() && !mc.options.keyAttack.isDown()) return;

        // Item validation first: no cycle is armed without both halves of the kit.
        if (!Placement.has(mc, ITEM_OBSIDIAN)) return;
        if (!Placement.has(mc, ITEM_CRYSTAL)) return;

        // The cycle ends by attacking the crystal, so only start inside entity reach.
        double reach = Math.min(range.get(), Stealth.reachLimit(mc.player));
        Player target = ModuleUtils.nearestPlayer(mc, reach);
        if (target == null || !Stealth.validTarget(mc.player, target)
                || Stealth.eyeToHitbox(mc.player.getEyePosition(), target.getBoundingBox()) > reach) return;

        // The block the target stands in is not usable: the crystal volume above the
        // obsidian would contain the target and EndCrystalItem refuses to spawn.
        BlockPos base = Placement.findCrystalBase(mc, target.blockPosition(), 2.0);
        if (base == null) return;

        originalSlot = -1;
        ownedSlot = -1;
        basePos = base;
        advance(Stage.BASE);
    }

    /**
     * The crystal standing on {@code basePos}, or null.
     *
     * <p>Matched by entity type and by distance to the cell the crystal was placed in,
     * not by display name: a dead crystal stays in the render list for a tick and an
     * attack against it is dropped, which used to stall the cycle on a ghost.
     */
    private Entity findCrystal(Minecraft mc) {
        if (basePos == null || mc.level == null) return null;
        Vec3 centre = new Vec3(basePos.getX() + 0.5, basePos.getY() + 1.0, basePos.getZ() + 0.5);

        Entity best = null;
        double bestDistance = 4.0;
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!entity.isAlive()) continue;
            if (!entity.getType().getDescriptionId().toLowerCase().contains(ENTITY_CRYSTAL)) continue;
            double distance = entity.position().distanceToSqr(centre);
            if (distance > bestDistance) continue;
            bestDistance = distance;
            best = entity;
        }
        return best;
    }

    private void advance(Stage next) {
        stage = next;
        stageTicks = 0;
        com.baggute.cheatclient.module.misc.Debug.stage("AutoCrystal", next.name());
    }

    private void reset(Minecraft mc) {
        if (mc != null) Stealth.cancelDirected(mc, this);
        if (mc != null && mc.player != null && originalSlot >= 0 && ownedSlot >= 0
                && mc.player.getInventory().getSelectedSlot() == ownedSlot
                && ownedSlot != originalSlot) {
            Stealth.restoreSlot(mc, originalSlot);
        }
        originalSlot = -1;
        ownedSlot = -1;
        stage = Stage.IDLE;
        stageTicks = 0;
        basePos = null;
        com.baggute.cheatclient.module.misc.Debug.stage("AutoCrystal", "IDLE");
    }

    @Override
    protected void onEnable() { reset(Minecraft.getInstance()); cooldown = 0; }

    @Override
    protected void onDisable() { reset(Minecraft.getInstance()); cooldown = 0; }

    @Override
    public void onInputSuspended() { reset(Minecraft.getInstance()); }
}
