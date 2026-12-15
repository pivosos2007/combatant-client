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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VolumeCopyCommandTest {
    @Test
    void wholeMipCopyRejectsMissingSelectorsBeforeReadingDimensions() {
        var mip = new TestVolume().mip(0);
        assertThrows(IllegalArgumentException.class, () -> new VolumeCopyCommand("copy", (RhiVolumeSubresource) null, mip));
        assertThrows(IllegalArgumentException.class, () -> new VolumeCopyCommand("copy", mip, null));
    }

    @Test
    void viewCopyRejectsMissingSelectorsBeforeDereferencingThem() {
        var view = new TestVolume().sampledMipView(0);
        assertThrows(IllegalArgumentException.class, () -> new VolumeCopyCommand("copy", (RhiVolumeView) null, view));
        assertThrows(IllegalArgumentException.class, () -> new VolumeCopyCommand("copy", view, null));
    }

    @Test
    void viewCopyStillSelectsTheOriginalMipAndItsExtent() {
        var source = new TestVolume();
        var destination = new TestVolume();
        var command = new VolumeCopyCommand("copy", source.sampledMipView(1), destination.sampledMipView(1));
        assertEquals(source.mip(1), command.source());
        assertEquals(destination.mip(1), command.destination());
        assertEquals(4, command.width());
        assertEquals(2, command.height());
        assertEquals(1, command.depth());
    }

    @Test
    void viewCopyRejectsMultipleMipLevels() {
        var source = new TestVolume();
        var destination = new TestVolume();
        assertThrows(IllegalArgumentException.class, () -> new VolumeCopyCommand("copy", source.sampledView(), destination.sampledMipView(0)));
        assertThrows(IllegalArgumentException.class, () -> new VolumeCopyCommand("copy", source.sampledMipView(0), destination.sampledView()));
    }

    @Test
    void closedSelectorsRemainInvalid() {
        var source = new TestVolume();
        var view = source.sampledMipView(0);
        var mip = source.mip(0);
        var destination = new TestVolume();
        source.close();
        assertThrows(IllegalStateException.class, () -> new VolumeCopyCommand("copy", view, destination.sampledMipView(0)));
        assertThrows(IllegalStateException.class, () -> new VolumeCopyCommand("copy", mip, destination.mip(0)));
    }

    @Test
    void invalidShaderViewRangeReportsAnUnwrappedExclusiveEnd() {
        var volume = new TestVolume();
        var failure = assertThrows(IllegalArgumentException.class,
                () -> volume.view(VolumeViewDescriptor.sampled(Integer.MAX_VALUE, Integer.MAX_VALUE)));
        assertTrue(failure.getMessage().contains("[2147483647, 4294967294)"));
    }

    @Test
    void invalidTransferRangeReportsAnUnwrappedExclusiveEnd() {
        var volume = new TestVolume();
        var failure = assertThrows(IllegalArgumentException.class,
                () -> volume.subresources(Integer.MAX_VALUE, Integer.MAX_VALUE));
        assertTrue(failure.getMessage().contains("[2147483647, 4294967294)"));
    }

    private static final class TestVolume implements RhiStorageVolume {
        private final StorageVolumeDescriptor descriptor = new StorageVolumeDescriptor("test", 8, 4, 2,
                GpuFormat.RGBA8_UNORM, StorageAccess.READ_WRITE,
                GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_COPY_SRC | GpuTexture.USAGE_COPY_DST, 4);
        private boolean closed;

        @Override public StorageVolumeDescriptor descriptor() { return descriptor; }
        @Override public boolean isClosed() { return closed; }
        @Override public String backendName() { return "test"; }
        @Override public void close() { closed = true; }
    }
}
