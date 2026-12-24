/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.rhi.shader;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

final class ShaderResourceBindingValidationTest {
    private static final Std430StructLayout WORD = Std430StructLayout.builder()
            .member("word", Std430Type.UINT).build();

    @Test
    void sparseBindingsMayArriveInDifferentOrder() {
        var layout = new ShaderResourceLayout(List.of(bufferSlot(Integer.MAX_VALUE), bufferSlot(0)));
        assertDoesNotThrow(() -> validate(layout, List.of(buffer(0), buffer(Integer.MAX_VALUE)), List.of()));
        assertDoesNotThrow(() -> validate(ShaderResourceLayout.EMPTY, List.of(), List.of()));
    }

    @Test
    void duplicateNumbersAreRejectedBeforeSlotKindChecks() {
        var layout = new ShaderResourceLayout(List.of(bufferSlot(7)));
        assertFailure("Duplicate shader resource binding 7", layout, List.of(buffer(7), buffer(7)), List.of());
        assertFailure("Duplicate shader resource binding 7", layout, List.of(buffer(7)), List.of(image(7)));
    }

    @Test
    void missingAndWrongKindBindingsRemainDistinct() {
        var layout = new ShaderResourceLayout(List.of(bufferSlot(9), bufferSlot(2)));
        assertFailure("Missing STORAGE_BUFFER binding 9", layout, List.of(), List.of());
        assertFailure("No STORAGE_IMAGE slot declared at binding 9", layout, List.of(), List.of(image(9)));
        assertFailure("No STORAGE_BUFFER slot declared at binding 3", layout, List.of(buffer(3)), List.of());
    }

    @Test
    void slotAccessAndExpectedImageFormatAreValidatedSeparately() {
        var buffer = buffer(5);
        var readWrite = new StorageBinding(5, buffer.buffer(), 0, 0, StorageAccess.READ_WRITE);
        assertFailure("Binding 5 access READ_WRITE exceeds declared access READ_ONLY",
                new ShaderResourceLayout(List.of(bufferSlot(5))), List.of(readWrite), List.of());
        var image = image(5);
        var matching = new ShaderResourceLayout(List.of(new ShaderResourceSlot(5,
                ShaderResourceKind.STORAGE_IMAGE, StorageAccess.READ_ONLY, GpuFormat.RGBA8_UNORM)));
        assertDoesNotThrow(() -> validate(matching, List.of(), List.of(image)));
        var incompatible = new ShaderResourceLayout(List.of(new ShaderResourceSlot(5,
                ShaderResourceKind.STORAGE_IMAGE, StorageAccess.READ_ONLY, GpuFormat.RGBA16_FLOAT)));
        assertFailure("Binding 5 format " + GpuFormat.RGBA8_UNORM
                        + " does not match declared shader image format " + GpuFormat.RGBA16_FLOAT,
                incompatible, List.of(), List.of(image));
    }

    private static void validate(ShaderResourceLayout layout, List<StorageBinding> buffers,
                                 List<StorageImageBinding> images) {
        layout.validateBindings(buffers, List.of(), images, List.of(), List.of(), List.of());
    }

    private static void assertFailure(String message, ShaderResourceLayout layout,
                                      List<StorageBinding> buffers, List<StorageImageBinding> images) {
        assertEquals(message, assertThrows(IllegalArgumentException.class,
                () -> validate(layout, buffers, images)).getMessage());
    }

    private static ShaderResourceSlot bufferSlot(int binding) {
        return new ShaderResourceSlot(binding, ShaderResourceKind.STORAGE_BUFFER, StorageAccess.READ_ONLY);
    }

    /** The fixtures expose descriptors only; command validation must not resolve native resources. */
    private static StorageBinding buffer(int binding) {
        var descriptor = new StorageBufferDescriptor("test", WORD, 1, StorageAccess.READ_WRITE, false);
        return new StorageBinding(binding, new RhiStorageBuffer() {
            @Override public StorageBufferDescriptor descriptor() { return descriptor; }
            @Override public void upload(ByteBuffer source, long destinationOffset) {
                throw new AssertionError("Unexpected upload");
            }
            @Override public void close() { throw new AssertionError("Unexpected close"); }
        }, 0, 0, StorageAccess.READ_ONLY);
    }

    private static StorageImageBinding image(int binding) {
        var descriptor = new StorageImageDescriptor("test", 1, 1, GpuFormat.RGBA8_UNORM,
                StorageAccess.READ_ONLY, false, false);
        return new StorageImageBinding(binding, new RhiStorageImage() {
            @Override public StorageImageDescriptor descriptor() { return descriptor; }
            @Override public GpuTextureView view() { throw new AssertionError("Unexpected native view"); }
            @Override public void close() { throw new AssertionError("Unexpected close"); }
        }, null);
    }
}
