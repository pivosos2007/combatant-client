/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.block.scaffold;

import combatant.client.events.impl.MovementInputEvent;
import combatant.client.util.aiming.RotationManager;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Stateless prediction of grounded edge risk for Scaffold. Requests ordinary sneak input;
 * vanilla remains responsible for collision resolution. Prediction is approximate because
 * later input handlers, attributes and movement modifiers can change the eventual step.
 */
public final class ScaffoldEdgeGuard {
    private static final double EPSILON = 1.0E-7;
    private static final double EDGE_MARGIN = 0.05;
    private static final double BACK_OFF_STEP = 0.05;
    private static final int MAX_PREVIEW_STEPS = 64;

    private ScaffoldEdgeGuard() { }

    /**
     * Tests support along the projected movement, including residual momentum with no keys held.
     * Jumping, riding and flying are deliberately excluded.
     * @param player local player, or null
     * @param event input flags after Scaffold's own movement edits, or null
     * @return whether Scaffold should request Shift for this input tick
     */
    public static boolean shouldSneak(LocalPlayer player, MovementInputEvent event) {
        if (player == null || event == null || !player.onGround() || event.isJump()
                || player.getAbilities().flying || player.isPassenger()) return false;
        Vec3 velocity = player.getDeltaMovement();
        float yaw = RotationManager.INSTANCE.getMovementRotation().yaw();
        double speed = Math.max(player.getSpeed(), player.getAttributeValue(Attributes.MOVEMENT_SPEED));
        Vec3 step = projectedStep(velocity, yaw, speed,
                event.isForward(), event.isBackward(), event.isLeft(), event.isRight());
        SupportProbe support = supportProbe(player);
        // Input can be slowed or suppressed after this estimate. Check coasting as well.
        return needsSneak(step, support) || needsSneak(velocity, support);
    }

    /**
     * Estimates the horizontal step after vanilla-style edge clipping for target geometry only.
     * This does not mutate the player or replace actual movement. Extreme estimates are bounded
     * to avoid an unbounded collision loop; the vertical component is always retained.
     * @param player grounded local player with edge protection enabled
     * @param step proposed displacement in blocks
     * @return a conservative, collision-probed horizontal estimate
     */
    public static Vec3 previewSneakStep(LocalPlayer player, Vec3 step) {
        return clipStep(step, supportProbe(player));
    }

    /** Combines last tick's velocity with normalized vanilla input in movement-yaw space. */
    static Vec3 projectedStep(Vec3 velocity, float yaw, double speed,
                              boolean forward, boolean backward, boolean left, boolean right) {
        int f = (forward ? 1 : 0) - (backward ? 1 : 0);
        int s = (left ? 1 : 0) - (right ? 1 : 0);
        double length = Math.hypot(f, s);
        if (length == 0.0) return new Vec3(velocity.x, 0.0, velocity.z);
        double radians = Math.toRadians(yaw);
        double sin = Math.sin(radians);
        double cos = Math.cos(radians);
        return new Vec3(velocity.x + (s * cos - f * sin) * speed / length, 0.0,
                velocity.z + (f * cos + s * sin) * speed / length);
    }

    /** Checks both axial and diagonal support with a small movement-estimation margin. */
    static boolean needsSneak(Vec3 step, SupportProbe support) {
        if (!Double.isFinite(step.x) || !Double.isFinite(step.z)) return true;
        double x = withMargin(step.x);
        double z = withMargin(step.z);
        return (x != 0.0 && !support.supported(x, 0.0))
                || (z != 0.0 && !support.supported(0.0, z))
                || (x != 0.0 && z != 0.0 && !support.supported(x, z));
    }

    private static double withMargin(double component) {
        return Math.abs(component) < EPSILON ? 0.0 : component + Math.copySign(EDGE_MARGIN, component);
    }

    /** Mirrors the axial-then-diagonal reduction order of vanilla edge back-off, with a work bound. */
    static Vec3 clipStep(Vec3 step, SupportProbe support) {
        double x = step.x;
        double z = step.z;
        if (!Double.isFinite(x) || !Double.isFinite(z)) return new Vec3(0.0, step.y, 0.0);
        int remaining = MAX_PREVIEW_STEPS;
        while (x != 0.0 && !support.supported(x, 0.0)) {
            if (--remaining < 0) return new Vec3(0.0, step.y, 0.0);
            x = reduce(x);
        }
        while (z != 0.0 && !support.supported(0.0, z)) {
            if (--remaining < 0) return new Vec3(0.0, step.y, 0.0);
            z = reduce(z);
        }
        while (x != 0.0 && z != 0.0 && !support.supported(x, z)) {
            if (--remaining < 0) return new Vec3(0.0, step.y, 0.0);
            x = reduce(x);
            z = reduce(z);
        }
        return new Vec3(x, step.y, z);
    }

    private static double reduce(double value) {
        return Math.abs(value) <= BACK_OFF_STEP ? 0.0 : value - Math.copySign(BACK_OFF_STEP, value);
    }

    /** Captures the current foot box and step height using the vanilla support-volume convention. */
    private static SupportProbe supportProbe(LocalPlayer player) {
        AABB box = player.getBoundingBox();
        AABB feet = new AABB(box.minX + EPSILON, box.minY - player.maxUpStep() - EPSILON,
                box.minZ + EPSILON, box.maxX - EPSILON, box.minY, box.maxZ - EPSILON);
        return (x, z) -> !player.level().noCollision(player, feet.move(x, 0.0, z));
    }

    @FunctionalInterface
    interface SupportProbe {
        /** @return whether the shifted foot volume has a collision */
        boolean supported(double x, double z);
    }
}
