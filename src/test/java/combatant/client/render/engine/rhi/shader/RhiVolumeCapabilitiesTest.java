/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.rhi.shader;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.GpuTexture;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class RhiVolumeCapabilitiesTest {
    private static final RhiFeatureSupport YES = RhiFeatureSupport.available();
    private static final int ALL_USAGE = RhiTextureUsage.STORAGE_IMAGE | GpuTexture.USAGE_TEXTURE_BINDING
            | GpuTexture.USAGE_COPY_SRC | GpuTexture.USAGE_COPY_DST;

    @Test
    void firstUnmetRequirementDeterminesFailureReason() {
        var descriptor = descriptor(ALL_USAGE);
        var allocation = no("allocation");
        var storage = no("storage");
        var sampling = no("sampling");
        var copy = no("copy");
        assertFailure(descriptor, new RhiVolumeCapabilities(allocation, storage, sampling, YES, copy, YES), "allocation");
        assertFailure(descriptor, new RhiVolumeCapabilities(YES, storage, sampling, YES, copy, YES), "storage");
        assertFailure(descriptor, new RhiVolumeCapabilities(YES, YES, sampling, YES, copy, YES), "sampling");
        assertFailure(descriptor, new RhiVolumeCapabilities(YES, YES, YES, YES, copy, YES), "copy");
    }

    @Test
    void optionalViewAndClearFailuresDoNotRejectAllocation() {
        var caps = new RhiVolumeCapabilities(YES, YES, YES, no("mip views"), YES, no("clear"));
        var descriptor = descriptor(ALL_USAGE);
        assertTrue(caps.supportsDescriptor(descriptor));
        assertDoesNotThrow(() -> caps.requireDescriptor(descriptor));
    }

    @Test
    void unrequestedUsageIsNotAnAllocationPrerequisite() {
        var caps = new RhiVolumeCapabilities(YES, no("storage"), YES, YES, no("copy"), YES);
        var descriptor = descriptor(GpuTexture.USAGE_TEXTURE_BINDING);
        assertTrue(caps.supportsDescriptor(descriptor));
        assertDoesNotThrow(() -> caps.requireDescriptor(descriptor));
    }

    @Test
    void eitherTransferUsageRequiresCopySupport() {
        var caps = new RhiVolumeCapabilities(YES, YES, YES, YES, no("copy"), YES);
        assertFailure(descriptor(GpuTexture.USAGE_COPY_SRC), caps, "copy");
        assertFailure(descriptor(GpuTexture.USAGE_COPY_DST), caps, "copy");
    }

    private static void assertFailure(StorageVolumeDescriptor descriptor, RhiVolumeCapabilities caps, String reason) {
        assertFalse(caps.supportsDescriptor(descriptor));
        var failure = assertThrows(UnsupportedOperationException.class, () -> caps.requireDescriptor(descriptor));
        assertEquals(reason, failure.getMessage());
    }

    private static RhiFeatureSupport no(String reason) {
        return RhiFeatureSupport.unsupported(reason, RhiFeatureSupport.Fallback.DISABLE_CONSUMER);
    }

    private static StorageVolumeDescriptor descriptor(int usage) {
        return new StorageVolumeDescriptor("test", 8, 4, 2, GpuFormat.RGBA8_UNORM,
                StorageAccess.READ_WRITE, usage, 2);
    }
}
