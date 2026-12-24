package combatant.client.features.module.modules.combat;

import combatant.client.util.projectile.ProjectileTrajectory.Impact;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

final class PearlLanding {
    private PearlLanding() {}

    static boolean reaches(Impact hit, Vec3 destination) {
        return hit != null && !hit.worldBorder() && hit.block() != null
                && hit.position().distanceToSqr(destination) <= 4.0;
    }

    static boolean escape(Impact hit, Vec3 start) {
        if (hit == null || hit.worldBorder() || hit.face() != Direction.UP || hit.block() == null) return false;
        double dx = hit.position().x - start.x;
        double dz = hit.position().z - start.z;
        return dx * dx + dz * dz >= 36.0;
    }
}
