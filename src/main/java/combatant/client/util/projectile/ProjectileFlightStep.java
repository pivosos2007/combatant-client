/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.projectile;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.ThrowableProjectile;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.arrow.ThrownTrident;
import net.minecraft.world.phys.Vec3;

/** Unobstructed discrete flight step; collision and medium observation belong to the caller. */
public final class ProjectileFlightStep {
    private ProjectileFlightStep() { }

    public record Step(Vec3 displacement, Vec3 nextVelocity) { }

    /** AbstractArrow.tick uses the entry velocity for its movement segment. */
    public static Step arrow(Vec3 velocity, double drag, double gravity) {
        return new Step(velocity, velocity.scale(drag).add(0.0, -gravity, 0.0));
    }

    /** ThrowableProjectile.tick applies gravity and then inertia before moving. */
    public static Step throwable(Vec3 velocity, double drag, double gravity) {
        Vec3 next = velocity.add(0.0, -gravity, 0.0).scale(drag);
        return new Step(next, next);
    }

    /**
     * Returns null for motion families not covered by the arrow/throwable step.
     * Water is the caller's observed medium for this step, not a simulated fluid transition.
     */
    public static Step observed(Entity entity, Vec3 velocity, boolean water) {
        double gravity = entity.getGravity();
        if (entity instanceof AbstractArrow) {
            double drag = water && !(entity instanceof ThrownTrident) ? 0.6f : 0.99f;
            return arrow(velocity, drag, gravity);
        }
        if (entity instanceof ThrowableProjectile) {
            return throwable(velocity, water ? 0.8f : 0.99f, gravity);
        }
        return null;
    }
}
