/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.entity.simulation;

import combatant.client.mixins.accessors.AbstractBoatAccessor;
import combatant.client.util.world.observation.ClientWorldView;
import combatant.client.util.world.observation.WorldEntitySnapshot.EntityIdentity;
import combatant.client.util.world.observation.WorldObservationStamp;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Passive boat forecast inputs. Remote interpolation is an observation, not an authoritative velocity. */
public record BoatActorState(WorldObservationStamp observation, EntityIdentity identity, int actorAge,
                             Motion motion, Profile profile) {
    public record Motion(Vec3 position, Vec3 velocity, AABB bounds, float yaw, float yawVelocity,
                         double lastVerticalVelocity, AbstractBoat.Status medium) { }

    public record Profile(float height, double gravity, double defaultGravity, boolean localAuthority,
                          boolean playerControlled, boolean hasPassengers) { }

    static BoatActorState capture(AbstractBoat boat, ClientWorldView view) {
        var profile = captureProfile(boat);
        return new BoatActorState(view.observation(), view.identity(boat), boat.tickCount,
                captureMotion(boat, profile), profile);
    }

    boolean matches(AbstractBoat boat) {
        var current = captureProfile(boat);
        return profile.equals(current) && motion.equals(captureMotion(boat, current));
    }

    private static Profile captureProfile(AbstractBoat boat) {
        return new Profile(boat.getBbHeight(), boat.getGravity(),
                ((AbstractBoatAccessor) boat).combatant$getDefaultGravity(),
                boat.isLocalInstanceAuthoritative(), boat.getControllingPassenger() instanceof Player,
                boat.isVehicle());
    }

    private static Motion captureMotion(AbstractBoat boat, Profile profile) {
        var access = (AbstractBoatAccessor) boat;
        Vec3 velocity = profile.localAuthority() ? boat.getDeltaMovement()
                : boat.position().subtract(boat.xo, boat.yo, boat.zo);
        float yaw = boat.getYRot();
        float yawVelocity = profile.localAuthority() ? access.combatant$getDeltaRotation()
                : Mth.wrapDegrees(yaw - boat.yRotO);
        double lastYd = profile.localAuthority() ? access.combatant$getLastYd() : velocity.y;
        return new Motion(boat.position(), velocity, boat.getBoundingBox(), yaw, yawVelocity,
                lastYd, access.combatant$getStatus());
    }
}
