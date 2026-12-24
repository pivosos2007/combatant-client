/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.backend.vulkan;

import org.junit.jupiter.api.Test;

import static combatant.client.render.engine.rhi.backend.vulkan.VulkanAdvancedShaderBackend.descriptorLimit;
import static org.junit.jupiter.api.Assertions.assertEquals;

class VulkanDescriptorLimitTest {
    @Test
    void unsignedLimitsDoNotRejectASingleClipTableOrCombinedSampler() {
        assertEquals(0xffff_ffffL, descriptorLimit(-1, -1));
        assertEquals(0x8000_0000L, descriptorLimit(Integer.MIN_VALUE, -1));
        assertEquals(8, descriptorLimit(8, -1));
        assertEquals(16, descriptorLimit(-1, 16));
    }

    @Test
    void smallerLimitStillWinsIncludingZero() {
        assertEquals(0, descriptorLimit(0, -1));
        assertEquals(0, descriptorLimit(-1, 0));
        assertEquals(4, descriptorLimit(4, 12));
        assertEquals(4, descriptorLimit(12, 4));
    }
}
