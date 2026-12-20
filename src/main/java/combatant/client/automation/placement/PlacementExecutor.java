/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.automation.placement;

import combatant.client.mixins.accessors.BlockItemInvoker;
import combatant.client.util.aiming.RotationManager;
import combatant.client.util.aiming.data.Rotation;
import combatant.client.util.block.interaction.BlockInteractionPipeline;
import combatant.client.util.block.interaction.FaceVisibility;
import combatant.client.util.block.scaffold.ScaffoldPlacementTarget;
import combatant.client.util.player.inventory.InventoryActionKind;
import combatant.client.util.player.inventory.PacketWindow;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.StandingAndWallBlockItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import java.util.function.BooleanSupplier;

/**
 * Validates the actual support hit and vanilla placement context just before use, then tracks the
 * server's verdict. A queued aim is never a substitute for a live raycast.
 */
public final class PlacementExecutor {

    public enum Status {
        /** Rotation does not hit the support yet, or no hit could be built; nothing was sent. */
        NOT_READY,
        /** The cell is no longer free; nothing was sent. */
        BLOCKED,
        /** The client refused the interaction; nothing reached the server. */
        FAILED,
        /** The click was sent; the ticket tells whether the server accepted it. */
        SENT
    }

    public record Attempt(Status status, PlacementConfirmation.Ticket ticket) {
        static final Attempt NOT_READY = new Attempt(Status.NOT_READY, null);
        static final Attempt BLOCKED = new Attempt(Status.BLOCKED, null);
        static final Attempt FAILED = new Attempt(Status.FAILED, null);
    }

    private PlacementExecutor() {
    }

    public static boolean readyToClick(LocalPlayer player, ScaffoldPlacementTarget support,
                                       PlacementConstraints constraints) {
        Rotation look = constraints.rotate() == PlacementRotationMode.NORMAL
                ? RotationManager.INSTANCE.getServerRotation() : support.getRotation();
        return tracedClick(player, support, constraints, look) != null;
    }

    public static Attempt place(Object owner, LocalPlayer player, PlacementTarget target,
                                PlacementConstraints constraints) {
        PlacementSlot slot = target.slot();
        BlockPos pos = target.pos();
        ScaffoldPlacementTarget support = target.support();
        if (!player.isAlive() || player.isSpectator() || !slot.stillHolds(player)
                || !pos.equals(support.getPlacedBlockPos())
                || PlacementPlanner.isBlocked(player, pos, constraints.ignoreEntityCollision())) {
            return Attempt.BLOCKED;
        }
        if (!PacketWindow.INSTANCE.actionAllowed(InventoryActionKind.BLOCK_INTERACT)) {
            return Attempt.NOT_READY;
        }

        Rotation look = constraints.rotate() == PlacementRotationMode.NORMAL
                ? RotationManager.INSTANCE.getServerRotation() : support.getRotation();
        BlockHitResult hit = tracedClick(player, support, constraints, look);
        if (hit == null) return Attempt.NOT_READY;
        if (target.check() != null && !target.check().accepts(player, look, hit)) return Attempt.NOT_READY;

        ItemStack stack = slot.hand() == InteractionHand.OFF_HAND
                ? player.getOffhandItem() : player.getInventory().getItem(slot.hotbarSlot());
        if (player.getCooldowns().isOnCooldown(stack)) return Attempt.NOT_READY;
        if (stack.getItem() instanceof BlockItem item) {
            BlockPlaceContext context = new BlockPlaceContext(player, slot.hand(), stack, hit);
            if (!pos.equals(context.getClickedPos()) || !context.canPlace()) return Attempt.BLOCKED;
            BlockState placed = ((BlockItemInvoker) item).combatant$getPlacementState(context);
            if (placed == null || !placed.canSurvive(player.level(), pos)
                    || !player.level().isUnobstructed(placed, pos, CollisionContext.placementContext(player))) {
                return Attempt.BLOCKED;
            }
        }

        int slotResetTicks = constraints.randomSlotResetTicks();
        if (!BlockInteractionPipeline.INSTANCE.ensureHotbarLeased(
                owner, slot.hand(), slot.hotbarSlot(), slotResetTicks)) {
            return Attempt.NOT_READY;
        }

        // Using the last item may empty the original stack before the ticket is registered.
        BooleanSupplier expected = expectation(slot, pos);
        PlacementTracker tracker = PlacementTracker.INSTANCE;
        tracker.beginCapture();
        InteractionResult result = BlockInteractionPipeline.INSTANCE.useOnBlock(
                owner, player, slot.hand(), slot.hotbarSlot(), slotResetTicks, hit,
                constraints.swing());
        if (result == null || !result.consumesAction()) return Attempt.FAILED;

        return new Attempt(Status.SENT, tracker.track(constraints.confirmTimeoutTicks(), expected));
    }

    /** What the world shows once the server accepted the placement. */
    static BooleanSupplier expectation(PlacementSlot slot, BlockPos pos) {
        Block expected = slot.stack().getItem() instanceof BlockItem item && !(item instanceof StandingAndWallBlockItem)
                ? item.getBlock() : null;
        BlockPos fixed = pos.immutable();
        return () -> {
            var level = Minecraft.getInstance().level;
            if (level == null) return false;
            BlockState state = level.getBlockState(fixed);
            return expected != null ? state.is(expected) : !state.canBeReplaced();
        };
    }

    /**
     * Validates a planned support face using the same reach, eye, visibility, and wall-range
     * rules enforced at execution time by {@link #tracedClick}.
     */
    static boolean validateSupportForPlanning(LocalPlayer player,
                                              ScaffoldPlacementTarget support,
                                              PlacementConstraints constraints,
                                              boolean allowWallFallback) {
        if (player == null || player.level() == null || support == null || constraints == null) return false;
        if (!PlacementPlanner.usableCell(player, support.getInteractedBlockPos())) return false;
        boolean strict = constraints.strict();
        if (strict && !FaceVisibility.isVisible(player, support.getInteractedBlockPos(), support.getDirection())) {
            return false;
        }
        double interactionRange = player.blockInteractionRange();
        double effectiveLimit = strict ? interactionRange : Math.max(constraints.range(), interactionRange);
        double reach = Math.min(constraints.range(), effectiveLimit);
        if (!Double.isFinite(reach) || reach <= 0.0) return false;

        Vec3 eyes = player.getEyePosition();
        Vec3 sent = FaceVisibility.serverEyePosition(player);
        Vec3 checkSent = strict ? sent : eyes;
        BlockHitResult hit = BlockInteractionPipeline.trace(player, eyes, support.getRotation(), reach);
        if (validHit(support, hit, eyes, checkSent, constraints.range(), effectiveLimit)
                && clearRay(player, eyes, hit, support, constraints)) {
            if (strict && !eyes.equals(sent)) {
                Rotation fromSent = Rotation.lookingAt(hit.getLocation(), sent);
                BlockHitResult sentHit = BlockInteractionPipeline.trace(player, sent, fromSent, reach);
                if (!validHit(support, sentHit, eyes, sent, constraints.range(), interactionRange)
                        || !clearRay(player, sent, sentHit, support, constraints)) {
                    return false;
                }
            }
            return true;
        }
        if (allowWallFallback && !strict && constraints.wallRange() > 0.0) {
            double wallReach = Math.min(reach, constraints.wallRange());
            Vec3 hitVec = support.getHitVec();
            return hitVec != null && eyes.distanceToSqr(hitVec) <= wallReach * wallReach;
        }
        return false;
    }

    private static BlockHitResult tracedClick(LocalPlayer player, ScaffoldPlacementTarget support,
                                              PlacementConstraints constraints, Rotation look) {
        if (player == null || player.level() == null || support == null || constraints == null || look == null) {
            return null;
        }
        if (!PlacementPlanner.usableCell(player, support.getInteractedBlockPos())) return null;
        boolean strict = constraints.strict();
        boolean normal = constraints.rotate() == PlacementRotationMode.NORMAL;
        if (strict && !FaceVisibility.isVisible(player, support.getInteractedBlockPos(), support.getDirection())) {
            return null;
        }
        Vec3 eyes = player.getEyePosition();
        Vec3 sent = FaceVisibility.serverEyePosition(player);
        double interactionRange = player.blockInteractionRange();
        double effectiveLimit = strict ? interactionRange : Math.max(constraints.range(), interactionRange);
        double reach = Math.min(constraints.range(), effectiveLimit);
        if (!Double.isFinite(reach) || reach <= 0.0) return null;

        Vec3 checkSent = strict ? sent : eyes;
        Vec3 origin = normal ? sent : eyes;
        BlockHitResult hit = BlockInteractionPipeline.trace(player, origin, look, reach);
        if (validHit(support, hit, eyes, checkSent, constraints.range(), effectiveLimit)
                && clearRay(player, origin, hit, support, constraints)) {
            if (strict && !eyes.equals(sent)) {
                Vec3 other = normal ? eyes : sent;
                Rotation towardHit = Rotation.lookingAt(hit.getLocation(), other);
                BlockHitResult otherHit = BlockInteractionPipeline.trace(player, other, towardHit, reach);
                if (!validHit(support, otherHit, eyes, sent, constraints.range(), interactionRange)
                        || !clearRay(player, other, otherHit, support, constraints)) {
                    return null;
                }
            }
            return hit;
        }
        if (!strict) {
            if (normal && !eyes.equals(sent)) {
                BlockHitResult eyeHit = BlockInteractionPipeline.trace(player, eyes, look, reach);
                if (validHit(support, eyeHit, eyes, eyes, constraints.range(), effectiveLimit)
                        && clearRay(player, eyes, eyeHit, support, constraints)) {
                    return eyeHit;
                }
            }
            if (constraints.wallRange() > 0.0) {
                double wallReach = Math.min(reach, constraints.wallRange());
                Vec3 hitVec = support.getHitVec();
                if (hitVec != null && eyes.distanceToSqr(hitVec) <= wallReach * wallReach) {
                    boolean aimed = !normal
                            || BlockInteractionPipeline.rayMeetsCube(sent, look, support.getInteractedBlockPos(), wallReach + 0.87)
                            || look.angleTo(Rotation.lookingAt(hitVec, sent)) <= 5.0f;
                    if (aimed) {
                        return new BlockHitResult(hitVec, support.getDirection(), support.getInteractedBlockPos(), false);
                    }
                }
            }
        }
        return null;
    }

    static boolean clearRay(LocalPlayer player, Vec3 eyes, BlockHitResult hit, ScaffoldPlacementTarget support,
                            PlacementConstraints constraints) {
        Vec3 end = hit.getLocation();
        // AutoWeb validates the occupant separately. Entities between the eyes and that cell still block use.
        AABB overlap = constraints.ignoreEntityCollision() ? new AABB(support.getPlacedBlockPos()) : null;
        return ProjectileUtil.getEntityHitResult(player, eyes, end, new AABB(eyes, end).inflate(1),
                entity -> EntitySelector.CAN_BE_PICKED.test(entity)
                        && (overlap == null || !overlap.intersects(entity.getBoundingBox())),
                eyes.distanceToSqr(end)) == null;
    }

    public static boolean validHit(ScaffoldPlacementTarget support, BlockHitResult hit, Vec3 eyes, Vec3 sent,
                            double range, double interactionRange) {
        double reach = Math.min(range, interactionRange);
        return reach > 0 && Double.isFinite(reach) && support.matches(hit)
                && !hit.isWorldBorderHit() && !hit.isInside()
                && eyes.distanceToSqr(hit.getLocation()) <= reach * reach
                && sent.distanceToSqr(hit.getLocation()) <= reach * reach;
    }
}
