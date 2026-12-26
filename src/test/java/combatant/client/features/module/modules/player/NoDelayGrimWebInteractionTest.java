/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.player;

import combatant.client.config.values.EnumValue;
import combatant.client.features.module.modules.movement.NoStun;
import combatant.client.runtime.ClientRuntime;
import combatant.client.runtime.ClientRuntimeTestSupport;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class NoDelayGrimWebInteractionTest {

    @AfterEach
    void tearDown() {
        ClientRuntimeTestSupport.resetFully();
    }

    @Test
    @SuppressWarnings("unchecked")
    void fastBreakAndBreakCooldownGuardsDeferToActiveGrimWebOnly() throws Exception {
        ClientRuntimeTestSupport.resetToBootingWithNoOpServices();
        ClientRuntime.markActive("NoDelayGrimWebInteractionTest");
        NoStun module = new NoStun();
        try {
            EnumValue<NoStun.Mode> mode = (EnumValue<NoStun.Mode>) module.getConfigValues().stream()
                    .filter(v -> v.getName().equals("noStunMode")).findFirst().orElseThrow();
            var targetField = NoStun.class.getDeclaredField("grimWebTarget");
            var finishedField = NoStun.class.getDeclaredField("grimWebBreakFinishedTick");
            targetField.setAccessible(true);
            finishedField.setAccessible(true);
            BlockPos web = new BlockPos(0, 64, 0);
            BlockPos other = new BlockPos(1, 64, 0);

            assertFalse(NoDelay.fastBreakOwnedByGrimWeb(null, web));
            assertFalse(NoDelay.breakCooldownProtectedFromGrimWeb(null, web, 10));
            assertFalse(NoDelay.fastBreakOwnedByGrimWeb(module, web), "Disabled NoStun must not guard NoDelay");

            mode.set(NoStun.Mode.GRIM);
            module.setEnabled(true);
            assertFalse(NoDelay.fastBreakOwnedByGrimWeb(module, web));
            assertFalse(NoDelay.breakCooldownProtectedFromGrimWeb(module, web, 10));

            targetField.set(module, web);
            assertTrue(NoDelay.fastBreakOwnedByGrimWeb(module, web),
                    "NoDelay must skip its early STOP for NoStun's active Grim web target");
            assertFalse(NoDelay.fastBreakOwnedByGrimWeb(module, other));
            assertFalse(NoDelay.fastBreakOwnedByGrimWeb(module, null));
            assertTrue(NoDelay.breakCooldownProtectedFromGrimWeb(module, web, 10));
            assertTrue(NoDelay.breakCooldownProtectedFromGrimWeb(module, other, 10),
                    "Active web protection keeps destroyDelay intact while the target starts");

            targetField.set(module, null);
            finishedField.setInt(module, 50);
            assertFalse(NoDelay.fastBreakOwnedByGrimWeb(module, web));
            assertTrue(NoDelay.breakCooldownProtectedFromGrimWeb(module, web, 51),
                    "Post-break protection window must keep vanilla destroyDelay");
            assertTrue(NoDelay.breakCooldownProtectedFromGrimWeb(module, web, 60));
            assertFalse(NoDelay.breakCooldownProtectedFromGrimWeb(module, web, 61));

            mode.set(NoStun.Mode.VULCAN_297);
            assertFalse(NoDelay.breakCooldownProtectedFromGrimWeb(module, web, 51));
            assertFalse(NoDelay.fastBreakOwnedByGrimWeb(module, web));
            mode.set(NoStun.Mode.NORMAL);
            assertFalse(NoDelay.breakCooldownProtectedFromGrimWeb(module, web, 51));
        } finally {
            module.setEnabled(false);
            module.toggleBind().detach();
        }
    }
}
