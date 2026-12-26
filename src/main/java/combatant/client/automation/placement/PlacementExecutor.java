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
import combatant.client.util.aiming.RotationUtil;
import combatant.client.util.block.interaction.BlockInteractionPipeline;
import combatant.client.util.block.interaction.FaceVisibility;
import combatant.client.util.block.scaffold.ScaffoldPlacementTarget;
import combatant.client.util.combat.CombatBlockUseUtil;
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

import java.util.ArrayList;
import java.util.List;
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

        Minecraft mc = Minecraft.getInstance();
        if (!CombatBlockUseUtil.canAdmitBlockInteraction(mc)) {
            return Attempt.NOT_READY;
        }

        int slotResetTicks = constraints.randomSlotResetTicks();
        if (!BlockInteractionPipeline.INSTANCE.ensureHotbarLeased(
                owner, slot.hand(), slot.hotbarSlot(), slotResetTicks)) {
            return Attempt.NOT_READY;
        }

        if (!CombatBlockUseUtil.admitBlockInteraction(mc)) {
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

    /**
     * Maximum yaw change of a nudge rotation. Grim's DuplicateRotPlace compares yaw deltas only when
     * they exceed 2 degrees, so a step at or below this limit always takes the rewarded branch.
     */
    private static final float MAX_NUDGE_YAW = 1.9f;
    /** Smallest yaw change a candidate may use; the preferred pitch-only step keeps the yaw identical. */
    private static final float MIN_NUDGE_YAW = 0.05f;
    /** A rotation packet must actually carry a rotation change, otherwise the previous delta stays stored. */
    private static final float MIN_PITCH_CHANGE = 0.02f;
    private static final float MAX_NUDGE_PITCH = 2.0f;
    private static final int MAX_NUDGE_CANDIDATES = 16;

    /**
     * Live aim at the support hit point from the eye position the click is judged from. Falls back
     * to the planned rotation when the hit point does not resolve to the support right now.
     */
    public static Rotation aimRotation(LocalPlayer player, ScaffoldPlacementTarget support,
                                       PlacementConstraints constraints) {
        if (support == null) return null;
        if (player == null || player.level() == null || support.getHitVec() == null) return support.getRotation();
        Vec3 origin = constraints != null && constraints.rotate() == PlacementRotationMode.NORMAL
                ? FaceVisibility.serverEyePosition(player) : player.getEyePosition();
        Rotation aimed = Rotation.lookingAt(support.getHitVec(), origin);
        if (rotationHits(player, support, constraints, aimed)) return aimed;
        Rotation fallback = support.getRotation();
        if (fallback != null && rotationHits(player, support, constraints, fallback)) return fallback;
        return aimed;
    }

    /** Whether {@code look} is a legal click aim for {@code support} right now. */
    public static boolean rotationHits(LocalPlayer player, ScaffoldPlacementTarget support,
                                       PlacementConstraints constraints, Rotation look) {
        return tracedClick(player, support, constraints, look) != null;
    }

    /**
     * Full pre-click validation for an alternative aim rotation: the same raycast, strict dual-eye,
     * visibility, clear-ray, module click check and vanilla placement context as {@link #place}.
     */
    public static boolean aimValidFor(LocalPlayer player, PlacementTarget target,
                                      PlacementConstraints constraints, Rotation look) {
        if (player == null || player.level() == null || target == null || look == null) return false;
        ScaffoldPlacementTarget support = target.support();
        BlockHitResult hit = tracedClick(player, support, constraints, look);
        if (hit == null) return false;
        if (target.check() != null && !target.check().accepts(player, look, hit)) return false;
        PlacementSlot slot = target.slot();
        if (slot == null || !slot.stillHolds(player)) return false;
        ItemStack stack = slot.hand() == InteractionHand.OFF_HAND
                ? player.getOffhandItem() : player.getInventory().getItem(slot.hotbarSlot());
        if (stack.isEmpty()) return false;
        if (stack.getItem() instanceof BlockItem item) {
            BlockPlaceContext context = new BlockPlaceContext(player, slot.hand(), stack, hit);
            if (!target.pos().equals(context.getClickedPos()) || !context.canPlace()) return false;
            BlockState placed = ((BlockItemInvoker) item).combatant$getPlacementState(context);
            if (placed == null || !placed.canSurvive(player.level(), target.pos())
                    || !player.level().isUnobstructed(placed, target.pos(), CollisionContext.placementContext(player))) {
                return false;
            }
        }
        return true;
    }

    /**
     * Finds a legal rotation for the cell that changes the yaw the server already holds by at most
     * {@link #MAX_NUDGE_YAW} degrees, or not at all by nudging only the pitch. The move packet that
     * carries it therefore never reaches Grim's DuplicateRotPlace comparison for the placement it
     * delivers. Returns null when no nudged rotation resolves to the support right now.
     */
    public static Rotation nudgeRotation(LocalPlayer player, PlacementTarget target,
                                         PlacementConstraints constraints, Rotation serverRotation) {
        if (player == null || target == null || constraints == null || serverRotation == null) return null;
        if (constraints.rotate() != PlacementRotationMode.NORMAL) return null;
        if (!Float.isFinite(serverRotation.yaw()) || !Float.isFinite(serverRotation.pitch())) return null;
        ScaffoldPlacementTarget support = target.support();
        if (support == null) return null;
        Rotation base = aimRotation(player, support, constraints);
        if (base == null || !Float.isFinite(base.yaw()) || !Float.isFinite(base.pitch())) return null;

        // 1) Pitch-only change: yaw stays exactly what the server holds, so the delivered yaw delta is 0.
        for (float pitch : candidatePitches(serverRotation.pitch(), base.pitch(), RotationUtil.gcd())) {
            if (Math.abs(pitch - serverRotation.pitch()) < MIN_PITCH_CHANGE) continue;
            Rotation candidate = new Rotation(serverRotation.yaw(), pitch, true);
            if (aimValidFor(player, target, constraints, candidate)) return candidate;
        }

        // 2) Small yaw step (<= MAX_NUDGE_YAW) towards the live aim, with the live base pitch.
        float clampedPitch = Math.clamp(base.pitch(), -90.0f, 90.0f);
        for (float delta : candidateYawDeltas(serverRotation.yaw(), base.yaw(), RotationUtil.gcd())) {
            Rotation candidate = new Rotation(serverRotation.yaw() + delta, clampedPitch, true);
            if (aimValidFor(player, target, constraints, candidate)) return candidate;
        }
        return null;
    }

    /** Pitch values near {@code serverPitch} (grid aligned when a mouse quantum exists), closest to base first. */
    static List<Float> candidatePitches(float serverPitch, float basePitch, double gcd) {
        List<Float> out = new ArrayList<>();
        if (!Float.isFinite(serverPitch) || !Float.isFinite(basePitch)) return out;
        if (Double.isFinite(gcd) && gcd > 1.0E-3) {
            float g = (float) gcd;
            int maxK = Math.max(1, Math.min(10, (int) Math.floor(MAX_NUDGE_PITCH / g)));
            List<Integer> steps = new ArrayList<>();
            for (int k = -maxK; k <= maxK; k++) if (k != 0) steps.add(k);
            steps.sort((a, b) -> Float.compare(
                    Math.abs(serverPitch + a * g - basePitch),
                    Math.abs(serverPitch + b * g - basePitch)));
            for (int k : steps) addPitchCandidate(out, serverPitch + k * g, serverPitch);
        }
        addPitchCandidate(out, basePitch, serverPitch);
        float[] fallbacks = {0.25f, -0.25f, 0.5f, -0.5f, 0.1f, -0.1f, 1.0f, -1.0f};
        for (float offset : fallbacks) addPitchCandidate(out, serverPitch + offset, serverPitch);
        return out;
    }

    private static void addPitchCandidate(List<Float> out, float pitch, float serverPitch) {
        if (!Float.isFinite(pitch)) return;
        float clamped = Math.clamp(pitch, -90.0f, 90.0f);
        if (Math.abs(clamped - serverPitch) < MIN_PITCH_CHANGE) return;
        for (float existing : out) {
            if (Math.abs(existing - clamped) < 1.0E-3f) return;
        }
        if (out.size() < MAX_NUDGE_CANDIDATES) out.add(clamped);
    }

    /**
     * Yaw changes from the server's current yaw towards {@code baseYaw}, all strictly inside
     * (0, MAX_NUDGE_YAW]. Values on the mouse quantum grid are preferred, ordered by closeness to the
     * live aim, and exact half-degree steps are only used as a last resort.
     */
    static List<Float> candidateYawDeltas(float serverYaw, float baseYaw, double gcd) {
        List<Float> out = new ArrayList<>();
        if (!Float.isFinite(serverYaw) || !Float.isFinite(baseYaw)) return out;
        float desired = RotationUtil.angleDifference(baseYaw, serverYaw);
        boolean grid = Double.isFinite(gcd) && gcd > 1.0E-3;
        int maxK = grid ? Math.min(64, (int) Math.floor(MAX_NUDGE_YAW / (float) gcd)) : 0;
        if (grid && maxK > 0) {
            float g = (float) gcd;
            List<Integer> steps = new ArrayList<>();
            for (int k = -maxK; k <= maxK; k++) {
                if (k == 0) continue;
                float delta = k * g;
                if (Math.abs(delta) < MIN_NUDGE_YAW || Math.abs(delta) > MAX_NUDGE_YAW) continue;
                steps.add(k);
            }
            steps.sort((a, b) -> Float.compare(
                    Math.abs(a * g - desired), Math.abs(b * g - desired)));
            for (int pass = 0; pass < 2; pass++) {
                for (int k : steps) {
                    float delta = k * g;
                    boolean halfDegree = isHalfDegreeStep(delta);
                    if (pass == 0 ? halfDegree : !halfDegree) continue;
                    addDeltaCandidate(out, delta);
                }
            }
        }
        if (out.isEmpty()) {
            float[] options = {desired, 0.25f, -0.25f, 0.5f, -0.5f, 0.75f, -0.75f, 1.0f, -1.0f, 1.5f, -1.5f};
            for (float delta : options) addDeltaCandidate(out, delta);
        }
        return out;
    }

    private static boolean isHalfDegreeStep(float delta) {
        float abs = Math.abs(delta);
        return Math.abs(abs - Math.round(abs * 2.0f) / 2.0f) < 1.0E-3f;
    }

    private static void addDeltaCandidate(List<Float> out, float delta) {
        if (!Float.isFinite(delta)) return;
        if (Math.abs(delta) < MIN_NUDGE_YAW || Math.abs(delta) > MAX_NUDGE_YAW) return;
        for (float existing : out) {
            if (Math.abs(existing - delta) < 1.0E-3f) return;
        }
        if (out.size() < MAX_NUDGE_CANDIDATES) out.add(delta);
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
