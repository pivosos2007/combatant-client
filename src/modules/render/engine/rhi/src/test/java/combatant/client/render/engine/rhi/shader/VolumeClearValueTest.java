/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.rhi.shader;

import com.mojang.renderpearl.api.GpuFormat;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

final class VolumeClearValueTest {
    @Test
    void unsignedComponentFormatsRequireUnsignedPayloads() {
        for (GpuFormat format : new GpuFormat[]{GpuFormat.R8_UINT, GpuFormat.RG16_UINT, GpuFormat.RGBA32_UINT}) {
            assertDoesNotThrow(() -> VolumeClearValue.unsignedInts(-1, 0, 0, 0).validateKind(format));
            rejects(format, VolumeClearValue.zeroFloat(), VolumeClearValue.Kind.UNSIGNED_INT);
            rejects(format, VolumeClearValue.signedInts(0, 0, 0, 0), VolumeClearValue.Kind.UNSIGNED_INT);
        }
    }

    @Test
    void signedComponentFormatsRequireSignedPayloads() {
        for (GpuFormat format : new GpuFormat[]{GpuFormat.R8_SINT, GpuFormat.RG16_SINT, GpuFormat.RGBA32_SINT}) {
            assertDoesNotThrow(() -> VolumeClearValue.signedInts(-1, 0, 0, 0).validateKind(format));
            rejects(format, VolumeClearValue.zeroFloat(), VolumeClearValue.Kind.SIGNED_INT);
            rejects(format, VolumeClearValue.unsignedInts(0, 0, 0, 0), VolumeClearValue.Kind.SIGNED_INT);
        }
    }

    @Test
    void normalizedAndFloatingFormatsRequireFloatingPayloads() {
        for (GpuFormat format : new GpuFormat[]{GpuFormat.RGBA8_UNORM, GpuFormat.R16_SNORM,
                GpuFormat.RG16_FLOAT, GpuFormat.RGBA32_FLOAT}) {
            assertDoesNotThrow(() -> VolumeClearValue.floats(-0.25f, 0.5f, 1.0f, 0.0f).validateKind(format));
            rejects(format, VolumeClearValue.signedInts(0, 0, 0, 0), VolumeClearValue.Kind.FLOAT);
            rejects(format, VolumeClearValue.unsignedInts(0, 0, 0, 0), VolumeClearValue.Kind.FLOAT);
        }
    }

    @Test
    void packedUnsignedFormatRequiresSeparateUnsignedComponents() {
        var format = GpuFormat.RGB10A2_UINT;
        assertDoesNotThrow(() -> VolumeClearValue.unsignedInts(1023, 511, 1, 3).validateKind(format));
        rejects(format, VolumeClearValue.zeroFloat(), VolumeClearValue.Kind.UNSIGNED_INT);
        rejects(format, VolumeClearValue.signedInts(0, 0, 0, 0), VolumeClearValue.Kind.UNSIGNED_INT);
    }

    @Test
    void otherPackedColorFormatsRetainFloatingInterpretation() {
        for (GpuFormat format : new GpuFormat[]{GpuFormat.RGB10A2_UNORM, GpuFormat.RG11B10_FLOAT}) {
            assertDoesNotThrow(() -> VolumeClearValue.floats(0.25f, 0.5f, 1.0f, 0.0f).validateKind(format));
            rejects(format, VolumeClearValue.signedInts(0, 0, 0, 0), VolumeClearValue.Kind.FLOAT);
            rejects(format, VolumeClearValue.unsignedInts(0, 0, 0, 0), VolumeClearValue.Kind.FLOAT);
        }
    }

    private static void rejects(GpuFormat format, VolumeClearValue value, VolumeClearValue.Kind expected) {
        var failure = assertThrows(IllegalArgumentException.class, () -> value.validateKind(format));
        assertEquals("Clear value kind " + value.kind() + " is incompatible with " + format
                + "; expected " + expected, failure.getMessage());
    }
}
