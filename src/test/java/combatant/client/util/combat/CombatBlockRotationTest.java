/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.combat;

import combatant.client.util.aiming.data.Rotation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CombatBlockRotationTest {
    private static final Vec3 EYES = new Vec3(0.5, 1.5, 0.5);
    private static final BlockHitResult HIT = new BlockHitResult(
            new Vec3(0.5, 1.5, 3.0), Direction.NORTH, new BlockPos(0, 1, 3), false);

    @Test
    void onlyRotatingModeRequiresAimedLook() {
        Rotation away = new Rotation(180, 0);
        assertTrue(CombatRotationModeUtil.canClickBlock(EYES, EYES, HIT, 4, false, null));
        assertTrue(CombatRotationModeUtil.canClickBlock(EYES, EYES, HIT, 4, false, away));
        assertFalse(CombatRotationModeUtil.canClickBlock(EYES, EYES, HIT, 4, true, away));
        assertFalse(CombatRotationModeUtil.canClickBlock(EYES, EYES, HIT, 4, true, null));
        assertTrue(CombatRotationModeUtil.canClickBlock(EYES, EYES, HIT, 4, true, new Rotation(0, 0)));
    }

    @Test
    void noRotationStillChecksBothEyePositionsRangeAndFace() {
        Vec3 far = EYES.add(0, 0, -5);
        assertFalse(CombatRotationModeUtil.canClickBlock(far, EYES, HIT, 4, false, null));
        assertFalse(CombatRotationModeUtil.canClickBlock(EYES, far, HIT, 4, false, null));
        assertFalse(CombatRotationModeUtil.canClickBlock(EYES, EYES.add(0, 0, 4), HIT, 4, false, null));
        assertFalse(CombatRotationModeUtil.canClickBlock(EYES, EYES, HIT, Double.NaN, false, null));
    }
}
