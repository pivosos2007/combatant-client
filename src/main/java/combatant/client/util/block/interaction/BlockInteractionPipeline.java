/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.block.interaction;

import combatant.client.util.aiming.RestrictedSingleUseAction;
import combatant.client.util.aiming.RotationManager;
import combatant.client.util.aiming.RotationTarget;
import combatant.client.util.aiming.data.Rotation;
import combatant.client.util.aiming.features.MovementCorrection;
import combatant.client.util.aiming.features.processors.RotationProcessor;
import combatant.client.util.player.BreakSpeedUtil;
import combatant.client.util.player.inventory.InventorySwap;
import combatant.client.mixins.accessors.MinecraftAccessor;
import combatant.client.mixins.accessors.MultiPlayerGameModeAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Objects;
import combatant.client.util.combat.AttackUtil;

/**
 * Executes module-requested block actions through shared rotation, reach and visibility
 * validation, inventory selection, and Minecraft block-interaction state.
 * Modules are responsible for selecting targets.
 */
public final class BlockInteractionPipeline {

    public static final BlockInteractionPipeline INSTANCE = new BlockInteractionPipeline();

    private static final double CUBE_RAY_MARGIN = 2.0e-3;

    private final Minecraft mc = Minecraft.getInstance();

    private Object miningOwner;
    private BlockPos miningPos;
    private Direction miningFace;
    private Object aimingOwner;
    private BlockPos aimingPos;
    private BlockAimResolver.Aim aimingPoint;
    private Object inputOwner;

    private BlockInteractionPipeline() {
    }

    public Object inputOwner() {
        return inputOwner;
    }

    public void useBlockInput(Object owner, BlockHitResult hit) {
        if (owner == null || hit == null || inputOwner != null) return;
        HitResult previous = mc.hitResult;
        inputOwner = owner;
        try {
            mc.hitResult = hit;
            ((MinecraftAccessor) mc).combatant$startUseItem();
        } finally {
            mc.hitResult = previous;
            inputOwner = null;
        }
    }

    /**
     * Progress ONE block mining transaction. Target selection/locking belongs to the caller.
     *
     * A rotation request only expresses intent. It does not authorize a break by itself:
     * processing an AngleSmooth step is NOT equivalent to a server-aligned rotation.
     * The caller must submit the same target each tick until completion/cancellation.
     */
    public boolean mine(Object owner, BlockPos pos, Direction face, MiningPlan plan) {
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (owner == null || player == null || level == null || mc.gameMode == null || pos == null || plan == null) {
            stopMining(owner);
            return false;
        }
        if (!isMineable(level, pos, level.getBlockState(pos))) {
            if (Objects.equals(miningOwner, owner) && pos.equals(miningPos)) stopMining(owner);
            return false;
        }

        // Never start rotating to a target without a reachable, visible voxel-shape surface.
        // Keep the same aim point through every smooth step; re-solve only if occluded/out of reach.
        BlockAimResolver.Aim previous = Objects.equals(aimingOwner, owner) && pos.equals(aimingPos)
                ? aimingPoint : null;
        BlockAimResolver.Aim aim = BlockAimResolver.resolve(player, level, pos, face, plan.range(), previous);
        if (aim == null) {
            if (Objects.equals(aimingOwner, owner) || Objects.equals(miningOwner, owner)) stopMining(owner);
            return false;
        }
        if (!Objects.equals(aimingOwner, owner) || !pos.equals(aimingPos)) {
            if (miningOwner != null && !Objects.equals(miningOwner, owner)) return false;
            aimingOwner = owner;
            aimingPos = pos.immutable();
        }
        aimingPoint = aim;

        if (!plan.rotation().enabled()) {
            RotationManager.INSTANCE.release(owner, false);
            if (plan.strictNoRotation() && !canInteract(player, pos,
                    RotationManager.INSTANCE.getServerRotation(), plan.range(), 0.0)) return false;
            return executeMiningTick(owner, player, level, pos, aim.face(), plan);
        }

        Vec3 aimPoint = aim.point();
        Rotation desired = Rotation.lookingAt(aimPoint, player.getEyePosition());
        RotationPlan rotation = plan.rotation();
        RotationTarget target = new RotationTarget(
                desired.normalize(), null, aimPoint,
                rotation.processors(), rotation.resetTicks(), rotation.resetThreshold(),
                rotation.considerInventory(), rotation.movementCorrection(), null
        );
        RotationManager manager = RotationManager.INSTANCE;
        manager.setRotationTarget(target, rotation.priority(), owner);

        // No deferred mining callback: callbacks captured previous positions and could run
        // after a new target was selected. Check CURRENT ownership + packet rotation now.
        if (!manager.ownsActiveRotation(owner)) return false;
        Rotation serverRotation = manager.getServerRotation();
        if (serverRotation == null || serverRotation.angleTo(desired) > 2.5f) return false;
        if (!canInteract(player, pos, serverRotation, plan.range(), plan.wallRange())) return false;

        BlockHitResult hit = trace(player, serverRotation, plan.range());
        Direction hitFace = hit != null && hit.getType() == HitResult.Type.BLOCK
                && pos.equals(hit.getBlockPos()) ? hit.getDirection() : aim.face();
        return executeMiningTick(owner, player, level, pos, hitFace, plan);
    }

    private boolean executeMiningTick(Object owner,
                                      LocalPlayer player,
                                      ClientLevel level,
                                      BlockPos pos,
                                      Direction face,
                                      MiningPlan plan) {
        if (mc.gameMode == null) return false;

        if (miningOwner != null && !Objects.equals(miningOwner, owner)) return false;
        if (miningOwner != null && !pos.equals(miningPos)) stopMiningInternal(owner, false);

        if (plan.autoTool()) {
            BlockState state = level.getBlockState(pos);
            int slot = BreakSpeedUtil.bestHotbarSlot(player, level, pos, state, plan.requireCorrectTool());
            if (plan.requireCorrectTool() && state.requiresCorrectToolForDrops() && slot < 0) return false;
            // Tool types with vanilla mineable tags should not be broken by an ineffective hand.
            if (plan.requireSuitableTool() && hasToolTag(state)
                    && (slot < 0 || player.getInventory().getItem(slot).getDestroySpeed(state) <= 1.0f)) return false;
            // Never progress the destroy state with a tool that could not be selected.
            if (slot >= 0 && !InventorySwap.INSTANCE.leaseHotbar(owner, slot, plan.toolLeaseTicks())) {
                return false;
            }
        } else {
            InventorySwap.INSTANCE.releaseHotbar(owner);
            if (plan.requireSuitableTool() && hasToolTag(level.getBlockState(pos))
                    && player.getMainHandItem().getDestroySpeed(level.getBlockState(pos)) <= 1.0f) return false;
        }

        boolean changedTarget = !Objects.equals(miningOwner, owner) || !pos.equals(miningPos);
        if (changedTarget) {
            // Vanilla continueDestroyBlock() waits out the five-tick destroyDelay after a finished
            // block before starting a new one. Calling startDestroyBlock() directly skipped it, so
            // the next START_DESTROY_BLOCK went out one tick after the previous STOP and Grim
            // FastBreak accumulated its START delay buffer (which is built around a ~300 ms gap).
            if (mc.gameMode instanceof MultiPlayerGameModeAccessor accessor) {
                int cooldown = accessor.combatant$getBlockBreakingCooldown();
                if (breakStartBlockedByCooldown(cooldown)) {
                    accessor.combatant$setBlockBreakingCooldown(advanceBreakStartCooldown(cooldown));
                    if (plan.swing()) AttackUtil.swingMainHand(player);
                    return true;
                }
            }
            boolean started = mc.gameMode.startDestroyBlock(pos, face);
            if (started) {
                miningOwner = owner;
                miningPos = pos.immutable();
                miningFace = face;
                // Dig packets must be accompanied by a main-hand swing (Vulcan BadPackets 9 / Grim NoSwing).
                AttackUtil.swingMainHand(player);
            }
            return started;
        }

        boolean continued = mc.gameMode.continueDestroyBlock(pos, miningFace != null ? miningFace : face);
        if (continued) AttackUtil.swingMainHand(player);
        return continued;
    }

    /** True while vanilla's post-break destroyDelay still holds back a new START_DESTROY_BLOCK. */
    public static boolean breakStartBlockedByCooldown(int cooldown) {
        return cooldown > 0;
    }

    /**
     * Advances the vanilla post-break destroyDelay while a new target waits to start.
     * Mirrors MultiPlayerGameMode.continueDestroyBlock(): a positive delay is decremented
     * and the tick is consumed; zero allows the new block to start.
     */
    public static int advanceBreakStartCooldown(int cooldown) {
        return cooldown > 0 ? cooldown - 1 : 0;
    }

    private static boolean hasToolTag(BlockState state) {
        return state.is(net.minecraft.tags.BlockTags.MINEABLE_WITH_PICKAXE)
                || state.is(net.minecraft.tags.BlockTags.MINEABLE_WITH_AXE)
                || state.is(net.minecraft.tags.BlockTags.MINEABLE_WITH_SHOVEL)
                || state.is(net.minecraft.tags.BlockTags.MINEABLE_WITH_HOE);
    }

    public void stopMining(Object owner) {
        if (owner == null) return;
        if (Objects.equals(miningOwner, owner)) {
            stopMiningInternal(owner, true);
        } else {
            InventorySwap.INSTANCE.releaseHotbar(owner);
            RotationManager.INSTANCE.release(owner);
        }
        if (Objects.equals(aimingOwner, owner)) {
            aimingOwner = null;
            aimingPos = null;
            aimingPoint = null;
        }
    }

    /** Preview feasibility before a planner commits to a block. */
    public BlockAimResolver.Aim resolveMiningAim(LocalPlayer player, ClientLevel level,
                                                 BlockPos pos, Direction face, double range) {
        return BlockAimResolver.resolve(player, level, pos, face, range, null);
    }

    /** Fast validity check for an already locked mining transaction. */
    public BlockAimResolver.Aim resolveMiningAim(Object owner, LocalPlayer player, ClientLevel level,
                                                 BlockPos pos, Direction face, double range) {
        BlockAimResolver.Aim previous = Objects.equals(aimingOwner, owner) && pos.equals(aimingPos)
                ? aimingPoint : null;
        return BlockAimResolver.resolve(player, level, pos, face, range, previous);
    }

    private void stopMiningInternal(Object owner, boolean releaseRotation) {
        if (mc.gameMode != null && miningPos != null) {
            mc.gameMode.stopDestroyBlock();
        }
        miningOwner = null;
        miningPos = null;
        miningFace = null;
        InventorySwap.INSTANCE.releaseHotbar(owner);
        if (releaseRotation) RotationManager.INSTANCE.release(owner);
    }

    public boolean isMining(Object owner, BlockPos pos) {
        return owner != null && pos != null && Objects.equals(miningOwner, owner) && pos.equals(miningPos);
    }

    public BlockPos miningPos(Object owner) {
        return Objects.equals(miningOwner, owner) ? miningPos : null;
    }

    /**
     * Ensures the hotbar slot for {@code hand} is leased before an interaction executes, avoiding
     * late post-action {@code PacketWindow.slotChangeAllowed()} lockouts.
     */
    public boolean ensureHotbarLeased(Object owner, InteractionHand hand, int hotbarSlot, int slotResetTicks) {
        if (owner == null || hand == null) return false;
        if (hand != InteractionHand.MAIN_HAND || hotbarSlot < 0) return true;
        return InventorySwap.INSTANCE.leaseHotbar(owner, hotbarSlot, Math.max(0, slotResetTicks));
    }

    /**
     * Final common path for block use/place actions. Rotation/target planning may happen before this
     * call, but slot leasing and the actual interaction are centralized here.
     */
    public InteractionResult useOnBlock(Object owner,
                                        LocalPlayer player,
                                        InteractionHand hand,
                                        int hotbarSlot,
                                        int slotResetTicks,
                                        BlockHitResult hitResult,
                                        boolean swing) {
        if (owner == null || player == null || hand == null || hitResult == null || mc.gameMode == null) {
            return InteractionResult.FAIL;
        }

        if (!ensureHotbarLeased(owner, hand, hotbarSlot, slotResetTicks)) {
            return InteractionResult.FAIL;
        }

        InteractionResult result = mc.gameMode.useItemOn(player, hand, hitResult);
        if (result != null && result.consumesAction() && swing) {
            player.swing(hand, player.getItemInHand(hand).getInteractAnimation(), false);
        }
        return result;
    }

    /** Schedules an arbitrary block action behind the same world-point rotation semantics. */
    public void rotateTo(Object owner, Vec3 targetPoint, RotationPlan plan, Runnable action) {
        LocalPlayer player = mc.player;
        if (player == null || targetPoint == null) return;
        rotateTo(owner, Rotation.lookingAt(targetPoint, player.getEyePosition()).normalize(), targetPoint, plan, action);
    }

    /**
     * Rotation entry point for callers which already solved an exact block-face rotation.
     * {@code targetPoint} is optional but should be supplied for block targets so smoothers have
     * stable identity and distance information without a fake Entity.
     */
    public void rotateTo(Object owner, Rotation desired, Vec3 targetPoint, RotationPlan plan, Runnable action) {
        if (owner == null || desired == null || plan == null) return;
        if (!plan.enabled()) {
            if (action != null) action.run();
            return;
        }

        RotationTarget target = new RotationTarget(
                desired.normalize(),
                null,
                targetPoint,
                plan.processors(),
                plan.resetTicks(),
                plan.resetThreshold(),
                plan.considerInventory(),
                plan.movementCorrection(),
                action != null ? new RestrictedSingleUseAction(action) : null
        );
        RotationManager.INSTANCE.setRotationTarget(target, plan.priority(), owner);
    }

    public static boolean canInteract(LocalPlayer player,
                                      BlockPos pos,
                                      Rotation rotation,
                                      double range,
                                      double wallRange) {
        if (player == null || player.level() == null || pos == null) return false;
        double distanceSq = player.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos));
        double safeRange = Math.max(0.0, range);

        if (rotation != null) {
            BlockHitResult hit = trace(player, rotation, safeRange);
            if (hit != null && hit.getType() == HitResult.Type.BLOCK && pos.equals(hit.getBlockPos())) {
                return true;
            }
        }

        double safeWallRange = Math.max(0.0, wallRange);
        return safeWallRange > 0.0 && distanceSq <= safeWallRange * safeWallRange;
    }

    public static BlockHitResult trace(LocalPlayer player, Rotation rotation, double range) {
        return player == null ? null : trace(player, player.getEyePosition(), rotation, range);
    }

    /** The block the ray from {@code eyes} along {@code rotation} hits first within {@code range}. */
    public static BlockHitResult trace(LocalPlayer player, Vec3 eyes, Rotation rotation, double range) {
        if (player == null || player.level() == null || eyes == null || rotation == null) return null;
        Vec3 end = eyes.add(rotation.directionVector().scale(Math.max(0.0, range)));
        HitResult hit = player.level().clip(new ClipContext(
                eyes,
                end,
                ClipContext.Block.OUTLINE,
                ClipContext.Fluid.NONE,
                player
        ));
        return hit instanceof BlockHitResult blockHit ? blockHit : null;
    }

    /**
     * Whether the look ray along {@code rotation} from {@code eyes} meets the full cube of {@code pos} within
     * {@code reach}, walls and the block's own outline ignored. This is GrimAC's RotationPlace test; it may run it
     * before the rotation of the click's own tick arrives (a slot change or a late movement packet settles queued
     * clicks first), with the last rotation and position it received. A slightly shrunk cube leaves room for float
     * differences against the server's look vector.
     */
    public static boolean rayMeetsCube(Vec3 eyes, Rotation rotation, BlockPos pos, double reach) {
        if (eyes == null || rotation == null || pos == null) return false;
        AABB cube = new AABB(pos).deflate(CUBE_RAY_MARGIN);
        if (cube.contains(eyes)) return true;
        return cube.clip(eyes, eyes.add(rotation.directionVector().scale(Math.max(0.0, reach)))).isPresent();
    }

    /**
     * {@link #rayMeetsCube} with the look the server already has: the rotation and eyes of the last movement packet.
     * A click backed by it passes RotationPlace whenever GrimAC settles it, before or after the rotation of the
     * click's own tick arrives.
     */
    public static boolean serverLookMeetsCube(LocalPlayer player, BlockPos pos, double reach) {
        return player != null && rayMeetsCube(FaceVisibility.serverEyePosition(player),
                RotationManager.INSTANCE.getServerRotation(), pos, reach);
    }

    /**
     * Whether the unit cube of {@code pos} is within {@code range} of the current eyes and of the eyes the server
     * last received: a click sent before this tick's movement packet is measured from the latter (vanilla's
     * interaction range, GrimAC FarPlace).
     */
    public static boolean cubeWithinReach(LocalPlayer player, BlockPos pos, double range) {
        if (player == null || pos == null) return false;
        AABB cube = new AABB(pos);
        double rangeSq = range * range;
        return cube.distanceToSqr(player.getEyePosition()) <= rangeSq
                && cube.distanceToSqr(FaceVisibility.serverEyePosition(player)) <= rangeSq;
    }

    /** Like {@link #cubeWithinReach} for a single point, e.g. the cursor of a planned click. */
    public static boolean pointWithinReach(LocalPlayer player, Vec3 point, double range) {
        if (player == null || point == null) return false;
        double rangeSq = range * range;
        return player.getEyePosition().distanceToSqr(point) <= rangeSq
                && FaceVisibility.serverEyePosition(player).distanceToSqr(point) <= rangeSq;
    }

    public static Direction faceFor(LocalPlayer player, BlockPos pos) {
        if (player == null || pos == null) return Direction.UP;
        Vec3 eye = player.getEyePosition();
        Vec3 center = Vec3.atCenterOf(pos);
        double dx = eye.x - center.x;
        double dy = eye.y - center.y;
        double dz = eye.z - center.z;
        double ax = Math.abs(dx);
        double ay = Math.abs(dy);
        double az = Math.abs(dz);
        if (ay >= ax && ay >= az) return dy >= 0.0 ? Direction.UP : Direction.DOWN;
        if (ax >= az) return dx >= 0.0 ? Direction.EAST : Direction.WEST;
        return dz >= 0.0 ? Direction.SOUTH : Direction.NORTH;
    }

    public static Vec3 faceCenter(BlockPos pos, Direction face) {
        Direction resolved = face != null ? face : Direction.UP;
        return Vec3.atCenterOf(pos).add(
                resolved.getStepX() * 0.499,
                resolved.getStepY() * 0.499,
                resolved.getStepZ() * 0.499
        );
    }

    public static boolean isMineable(ClientLevel level, BlockPos pos, BlockState state) {
        if (level == null || pos == null || state == null || state.isAir() || state.canBeReplaced()) return false;
        return state.getDestroySpeed(level, pos) >= 0.0f;
    }

    public record RotationPlan(boolean enabled,
                               List<RotationProcessor> processors,
                               int resetTicks,
                               float resetThreshold,
                               boolean considerInventory,
                               MovementCorrection movementCorrection,
                               int priority) {
        public RotationPlan {
            processors = processors != null ? List.copyOf(processors) : List.of();
            resetTicks = Math.max(1, resetTicks);
            resetThreshold = Math.max(0.05f, resetThreshold);
            movementCorrection = movementCorrection != null ? movementCorrection : MovementCorrection.SILENT;
        }

        public static RotationPlan disabled() {
            return new RotationPlan(false, List.of(), 1, 1.0f, false, MovementCorrection.OFF, 0);
        }
    }

    public record MiningPlan(double range,
                             double wallRange,
                             boolean swing,
                             boolean autoTool,
                             int toolLeaseTicks,
                             RotationPlan rotation,
                             boolean strictNoRotation,
                             boolean requireCorrectTool,
                             boolean requireSuitableTool) {
        public MiningPlan {
            range = Math.max(0.0, range);
            wallRange = Math.max(0.0, wallRange);
            toolLeaseTicks = Math.max(1, toolLeaseTicks);
            rotation = rotation != null ? rotation : RotationPlan.disabled();
        }
    }
}
