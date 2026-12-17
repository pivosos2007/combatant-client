/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.rhi.shader;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SampledVolumeBindingTest {
    @Test
    void volumeOverloadRejectsMissingVolumeBeforeResolvingView() {
        var failure = assertThrows(IllegalArgumentException.class,
                () -> new SampledVolumeBinding(0, (RhiStorageVolume) null, null));
        assertEquals("volume", failure.getMessage());
    }

    @Test
    void viewOverloadStillRejectsMissingReferences() {
        var failure = assertThrows(IllegalArgumentException.class,
                () -> new SampledVolumeBinding(0, (RhiVolumeView) null, null));
        assertEquals("view/sampler", failure.getMessage());
    }
}
