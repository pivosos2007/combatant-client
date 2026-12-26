/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.backend.vulkan;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class VulkanPatchLimitTest {
    @Test
    void uiMeshDoesNotReadTessellationLimits() {
        VulkanAdvancedShaderBackend.validatePatchSize(0, () -> fail("Mesh queried tessellation limit"));
    }

    @Test
    void patchAcceptsDeviceLimitButRejectsLargerSizes() {
        VulkanAdvancedShaderBackend.validatePatchSize(16, () -> 16);
        assertThrows(IllegalArgumentException.class,
                () -> VulkanAdvancedShaderBackend.validatePatchSize(17, () -> 16));
    }
}
