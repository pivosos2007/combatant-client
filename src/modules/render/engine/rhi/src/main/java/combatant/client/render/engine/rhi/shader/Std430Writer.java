/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.shader;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.joml.Matrix4fc;

/**
 * Mutable native-order byte writer for a fixed-size array of std430 structs.
 *
 * <p>Each write starts at the selected field element and must fit within its declared
 * value extent, excluding array-stride padding. The writer validates the extent rather
 * than GLSL type identity: callers must choose the appropriate scalar encoding and
 * respect any internal padding of matrices or nested structs. A rejected field or index
 * does not modify the backing buffer. Unwritten bytes retain their previous contents.
 * Struct and field-array indices are zero-based; overloads without an array index select
 * the first field element. Writes return this writer. Unknown field names and excessive
 * write extents cause {@link IllegalArgumentException}; invalid indices cause
 * {@link IndexOutOfBoundsException}.
 * Instances and their shared read-only views require external synchronization if used
 * across threads.
 */
public final class Std430Writer {
    private final Std430StructLayout layout;
    private final int elements;
    private final int stride;
    private final ByteBuffer buffer;
    private final ByteBuffer readView;

    /**
     * Allocates zero-initialized direct storage for the declared elements.
     *
     * @param layout fixed-size layout shared by all elements
     * @param elements positive element count
     * @throws IllegalArgumentException if the layout is null or the count is not positive
     * @throws IllegalStateException if the layout is runtime-sized
     * @throws ArithmeticException if the total byte capacity exceeds the int range
     */
    public Std430Writer(Std430StructLayout layout, int elements) {
        if (layout == null) throw new IllegalArgumentException("layout");
        if (elements < 1) throw new IllegalArgumentException("elements");
        this.layout = layout;
        this.elements = elements;
        this.stride = layout.arrayStride();
        this.buffer = ByteBuffer.allocateDirect(Math.multiplyExact(stride, elements))
                .order(ByteOrder.nativeOrder());
        this.readView = this.buffer.asReadOnlyBuffer().order(this.buffer.order());
    }

    public Std430StructLayout layout() {
        return layout;
    }

    public int elements() {
        return elements;
    }

    public int byteSize() {
        return buffer.capacity();
    }

    public Std430Writer putFloat(int element, String member, float value) {
        return putFloat(element, member, 0, value);
    }

    public Std430Writer putInt(int element, String member, int value) {
        return putInt(element, member, 0, value);
    }

    public Std430Writer putFloat(int element, String member, int arrayIndex, float value) {
        buffer.putFloat(offset(element, member, arrayIndex, Float.BYTES), value);
        return this;
    }

    public Std430Writer putInt(int element, String member, int arrayIndex, int value) {
        buffer.putInt(offset(element, member, arrayIndex, Integer.BYTES), value);
        return this;
    }

    public Std430Writer putVec2(int element, String member, float x, float y) {
        int offset = offset(element, member, 0, 2 * Float.BYTES);
        buffer.putFloat(offset, x).putFloat(offset + 4, y);
        return this;
    }

    public Std430Writer putVec3(int element, String member, float x, float y, float z) {
        int offset = offset(element, member, 0, 3 * Float.BYTES);
        buffer.putFloat(offset, x).putFloat(offset + 4, y).putFloat(offset + 8, z);
        return this;
    }

    public Std430Writer putVec4(int element, String member, float x, float y, float z, float w) {
        return putVec4(element, member, 0, x, y, z, w);
    }

    public Std430Writer putVec4(int element, String member, int arrayIndex,
                                float x, float y, float z, float w) {
        int offset = offset(element, member, arrayIndex, 4 * Float.BYTES);
        buffer.putFloat(offset, x).putFloat(offset + 4, y).putFloat(offset + 8, z).putFloat(offset + 12, w);
        return this;
    }

    /**
     * Writes sixteen consecutive floats in column-major order, as required by a GLSL mat4.
     *
     * @param element zero-based struct index
     * @param member destination field name; selects its first array element if applicable
     * @param value nonnull matrix to read
     * @return this writer
     * @throws IllegalArgumentException if the value is null, the field is unknown or its extent is less than 64 bytes
     * @throws IndexOutOfBoundsException if the struct index is out of range
     */
    public Std430Writer putMat4(int element, String member, Matrix4fc value) {
        if (value == null) throw new IllegalArgumentException("value");
        int offset = offset(element, member, 0, 16 * Float.BYTES);
        buffer.putFloat(offset, value.m00());
        buffer.putFloat(offset + 4, value.m01());
        buffer.putFloat(offset + 8, value.m02());
        buffer.putFloat(offset + 12, value.m03());
        buffer.putFloat(offset + 16, value.m10());
        buffer.putFloat(offset + 20, value.m11());
        buffer.putFloat(offset + 24, value.m12());
        buffer.putFloat(offset + 28, value.m13());
        buffer.putFloat(offset + 32, value.m20());
        buffer.putFloat(offset + 36, value.m21());
        buffer.putFloat(offset + 40, value.m22());
        buffer.putFloat(offset + 44, value.m23());
        buffer.putFloat(offset + 48, value.m30());
        buffer.putFloat(offset + 52, value.m31());
        buffer.putFloat(offset + 56, value.m32());
        buffer.putFloat(offset + 60, value.m33());
        return this;
    }

    /**
     * Returns a read-only native-order view of the entire allocation, positioned at zero.
     * The view has independent cursor state but shares bytes with subsequent writes.
     *
     * @return a fresh view, not a snapshot
     */
    public ByteBuffer buffer() {
        return buffer.asReadOnlyBuffer().order(buffer.order()).position(0).limit(buffer.capacity());
    }

    /**
     * Returns the reused read-only native-order view of the entire allocation, reset to
     * position zero and full capacity. Intended for immediate synchronous upload callers
     * that do not retain the view across subsequent writes.
     */
    public ByteBuffer readView() {
        readView.position(0).limit(readView.capacity());
        return readView;
    }

    /** Resolves and validates the whole write before the first byte is changed. */
    private int offset(int element, String memberName, int arrayIndex, int bytes) {
        if (element < 0 || element >= elements) {
            throw new IndexOutOfBoundsException("element=" + element + " count=" + elements);
        }
        Std430StructLayout.Member member = layout.member(memberName);
        int memberOffset = member.elementOffset(arrayIndex);
        int valueBytes = member.type() != null ? member.type().size() : member.structLayout().size();
        if (bytes > valueBytes) {
            throw new IllegalArgumentException("Write of " + bytes + " bytes exceeds std430 member "
                    + memberName + " element extent of " + valueBytes + " bytes");
        }
        // The layout is immutable and the constructor checked stride * elements.
        return element * stride + memberOffset;
    }
}
