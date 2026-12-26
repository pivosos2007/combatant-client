/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.player;

import combatant.client.util.aiming.data.Rotation;
import combatant.client.util.aiming.features.MovementCorrection;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class MovementUtilRotationTest {
    @Test
    void activeMovementCorrectionUsesCurrentRotationForSimulation() {
        Rotation current = new Rotation(90.0f, -20.0f, true);

        Rotation strict = MovementUtil.resolveMovementRotation(
                current, MovementCorrection.STRICT, 10.0f, 5.0f);
        Rotation silent = MovementUtil.resolveMovementRotation(
                current, MovementCorrection.SILENT, 10.0f, 5.0f);

        assertEquals(90.0f, strict.yaw());
        assertEquals(-20.0f, strict.pitch());
        assertEquals(90.0f, silent.yaw());
        assertEquals(-20.0f, silent.pitch());
    }

    @Test
    void offOrMissingRotationKeepsSanitizedCameraFallback() {
        Rotation current = new Rotation(90.0f, -20.0f, true);

        Rotation off = MovementUtil.resolveMovementRotation(
                current, MovementCorrection.OFF, 10.0f, 5.0f);
        Rotation missing = MovementUtil.resolveMovementRotation(
                null, MovementCorrection.SILENT, 12.0f, 95.0f);
        Rotation nonFinite = MovementUtil.resolveMovementRotation(
                null, null, Float.NaN, Float.NaN);

        assertEquals(10.0f, off.yaw());
        assertEquals(5.0f, off.pitch());
        assertEquals(12.0f, missing.yaw());
        assertEquals(90.0f, missing.pitch());
        assertEquals(0.0f, nonFinite.yaw());
        assertEquals(0.0f, nonFinite.pitch());
    }
}
