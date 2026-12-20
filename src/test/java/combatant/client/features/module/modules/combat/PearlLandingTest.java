package combatant.client.features.module.modules.combat;

import combatant.client.util.projectile.ProjectileTrajectory.Impact;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PearlLandingTest {
    private static final Vec3 GOAL = new Vec3(14, 64, 7);

    private static Impact hit(Vec3 position, Direction face, boolean border) {
        return new Impact(10, position, face, BlockPos.containing(position), null, border);
    }

    @Test void refusesUnknownBorderAndObstructedFollowPaths() {
        assertFalse(PearlLanding.reaches(null, GOAL));
        assertFalse(PearlLanding.reaches(hit(GOAL, Direction.UP, true), GOAL));
        assertFalse(PearlLanding.reaches(hit(GOAL.add(-7, 0, 0), Direction.WEST, false), GOAL));
        assertTrue(PearlLanding.reaches(hit(GOAL.add(0.5, 0, 0), Direction.UP, false), GOAL));
    }

    @Test void escapeRequiresDistantFloorNotWallOrFeet() {
        assertFalse(PearlLanding.escape(null, Vec3.ZERO));
        assertFalse(PearlLanding.escape(hit(GOAL, Direction.NORTH, false), Vec3.ZERO));
        assertFalse(PearlLanding.escape(hit(GOAL, Direction.UP, false), GOAL.add(0, 12, 0)));
        assertTrue(PearlLanding.escape(hit(GOAL, Direction.UP, false), GOAL.add(12, 0, 0)));
    }
}
