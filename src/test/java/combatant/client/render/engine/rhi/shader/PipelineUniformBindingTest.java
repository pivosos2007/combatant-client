/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.shader;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class PipelineUniformBindingTest {
    @Test
    void acceptsAlignedSubranges() {
        assertDoesNotThrow(() -> PipelineUniformBinding.validateRange(256, 96, 352, 256, 128));
        assertDoesNotThrow(() -> PipelineUniformBinding.validateRange(Long.MAX_VALUE - 63, 63,
                Long.MAX_VALUE, 1, 128));
    }

    @Test
    void rejectsMisalignmentOverflowAndOversizedRanges() {
        assertThrows(IllegalArgumentException.class,
                () -> PipelineUniformBinding.validateRange(1, 16, 1024, 256, 1024));
        assertThrows(IllegalArgumentException.class,
                () -> PipelineUniformBinding.validateRange(0, 0, 1024, 256, 1024));
        assertThrows(IllegalArgumentException.class,
                () -> PipelineUniformBinding.validateRange(Long.MAX_VALUE - 3, 4, Long.MAX_VALUE, 1, 1024));
        assertThrows(IllegalArgumentException.class,
                () -> PipelineUniformBinding.validateRange(0, 1025, 2048, 256, 1024));
    }

    @Test
    void uniformSlotsAreReadOnly() {
        assertEquals(StorageAccess.READ_ONLY,
                new ShaderResourceSlot(0, ShaderResourceKind.UNIFORM_BUFFER, StorageAccess.READ_ONLY).access());
        assertThrows(IllegalArgumentException.class,
                () -> new ShaderResourceSlot(0, ShaderResourceKind.UNIFORM_BUFFER, StorageAccess.READ_WRITE));
    }
}
