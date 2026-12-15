/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.shader;

import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import java.nio.ByteOrder;
import java.nio.ReadOnlyBufferException;

import static org.junit.jupiter.api.Assertions.*;

class Std430WriterTest {
    @Test
    void oversizedScalarWriteDoesNotTouchAdjacentMember() {
        var layout = Std430StructLayout.builder()
                .member("first", Std430Type.FLOAT).member("next", Std430Type.FLOAT).build();
        var writer = new Std430Writer(layout, 2)
                .putFloat(0, "first", 7f).putFloat(0, "next", 9f);
        assertThrows(IllegalArgumentException.class, () -> writer.putVec2(0, "first", 1f, 2f));
        assertEquals(7f, writer.buffer().getFloat(0));
        assertEquals(9f, writer.buffer().getFloat(4));
    }

    @Test
    void vec3StridePaddingIsNotWritableValueExtent() {
        var layout = Std430StructLayout.builder()
                .array("values", Std430Type.VEC3, 2).member("tail", Std430Type.UINT).build();
        var writer = new Std430Writer(layout, 1).putVec3(0, "values", 1f, 2f, 3f);
        assertThrows(IllegalArgumentException.class,
                () -> writer.putVec4(0, "values", 1, 4f, 5f, 6f, 7f));
        var bytes = writer.buffer();
        assertEquals(3f, bytes.getFloat(8));
        assertEquals(0, bytes.getInt(12));
        assertEquals(0, bytes.getInt(16));
        assertEquals(0, bytes.getInt(28));
    }

    @Test
    void matrixRejectionPrecedesAnyBufferMutation() {
        var layout = Std430StructLayout.builder()
                .member("vector", Std430Type.VEC4).member("matrix", Std430Type.MAT4).build();
        var writer = new Std430Writer(layout, 1).putVec4(0, "vector", 2f, 3f, 4f, 5f);
        var matrix = new Matrix4f().translation(6f, 7f, 8f);
        assertThrows(IllegalArgumentException.class, () -> writer.putMat4(0, "vector", matrix));
        assertEquals(2f, writer.buffer().getFloat(0));
        assertEquals(5f, writer.buffer().getFloat(12));
        assertEquals(0, writer.buffer().getInt(16));
        assertSame(writer, writer.putMat4(0, "matrix", matrix));
        assertEquals(6f, writer.buffer().getFloat(16 + 48));
        assertEquals(7f, writer.buffer().getFloat(16 + 52));
        assertEquals(8f, writer.buffer().getFloat(16 + 56));
    }

    @Test
    void indexedWritesPreserveOtherArrayAndStructElements() {
        var layout = Std430StructLayout.builder().array("values", Std430Type.VEC4, 2).build();
        var writer = new Std430Writer(layout, 2)
                .putVec4(1, "values", 1, 1f, 2f, 3f, 4f);
        assertThrows(IndexOutOfBoundsException.class, () -> writer.putInt(1, "values", 2, 42));
        assertThrows(IndexOutOfBoundsException.class, () -> writer.putInt(2, "values", 42));
        assertThrows(IllegalArgumentException.class, () -> writer.putInt(0, "unknown", 42));
        var bytes = writer.buffer();
        assertEquals(0, bytes.getInt(0));
        assertEquals(0, bytes.getInt(32));
        assertEquals(1f, bytes.getFloat(48));
        assertEquals(4f, bytes.getFloat(60));
    }

    @Test
    void rawLaneWritesAndLiveReadOnlyViewsRemainSupported() {
        var layout = Std430StructLayout.builder().member("bits", Std430Type.UINT).build();
        var writer = new Std430Writer(layout, 1);
        var view = writer.buffer();
        assertEquals(ByteOrder.nativeOrder(), view.order());
        assertTrue(view.isDirect());
        assertTrue(view.isReadOnly());
        view.position(4);
        assertSame(writer, writer.putFloat(0, "bits", 1f));
        assertEquals(Float.floatToRawIntBits(1f), view.getInt(0));
        assertEquals(0, writer.buffer().position());
        assertThrows(ReadOnlyBufferException.class, () -> view.putInt(0, 0));
    }

    @Test
    void emptyNestedStructCannotBeWrittenThrough() {
        var empty = Std430StructLayout.builder().build();
        var layout = Std430StructLayout.builder().struct("empty", empty)
                .member("next", Std430Type.UINT).build();
        var writer = new Std430Writer(layout, 1).putInt(0, "next", 42);
        assertThrows(IllegalArgumentException.class, () -> writer.putInt(0, "empty", 0));
        assertEquals(42, writer.buffer().getInt(0));
    }
}
