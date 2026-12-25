/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.player;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class AirPlacePlacementPolicyTest {
    @Test
    void placementRequiresACleanPreMoveWindow() {
        assertTrue(AirPlace.placementWindowAvailable(false, false, false, true));
        assertFalse(AirPlace.placementWindowAvailable(true, false, false, true));
        assertFalse(AirPlace.placementWindowAvailable(false, true, false, true));
        assertFalse(AirPlace.placementWindowAvailable(false, false, true, true));
        assertFalse(AirPlace.placementWindowAvailable(false, false, false, false));
    }

    @Test
    void placementRoutesThroughTheSharedPipelineInsteadOfARawPacket() throws Exception {
        String source = Files.readString(Path.of(
                "src/modules/features/module/src/main/java/combatant/client/features/module/modules/player/AirPlace.java"));
        assertFalse(source.contains("ServerboundUseItemOnPacket"),
                "AirPlace must not forge its own block-prediction sequence");
        assertTrue(source.contains("BlockInteractionPipeline.INSTANCE.useOnBlock("),
                "AirPlace must use the pipeline's vanilla game-mode placement path");
    }
}
