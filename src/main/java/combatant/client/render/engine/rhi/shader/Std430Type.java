/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.shader;

/**
 * Base alignment and occupied size, in bytes, of supported GLSL std430 types.
 * Three-component vectors occupy 12 bytes outside arrays; matrices use column-major
 * storage with each column aligned as an array element.
 */
public enum Std430Type {
    FLOAT(4, 4),
    INT(4, 4),
    UINT(4, 4),
    BOOL(4, 4),
    VEC2(8, 8),
    IVEC2(8, 8),
    UVEC2(8, 8),
    BVEC2(8, 8),
    VEC3(16, 12),
    IVEC3(16, 12),
    UVEC3(16, 12),
    BVEC3(16, 12),
    VEC4(16, 16),
    IVEC4(16, 16),
    UVEC4(16, 16),
    BVEC4(16, 16),
    MAT2(8, 16),
    MAT2X3(16, 32),
    MAT2X4(16, 32),
    MAT3X2(8, 24),
    MAT3(16, 48),
    MAT3X4(16, 48),
    MAT4X2(8, 32),
    MAT4X3(16, 64),
    MAT4(16, 64);

    private final int alignment;
    private final int size;

    Std430Type(int alignment, int size) {
        this.alignment = alignment;
        this.size = size;
    }

    public int alignment() {
        return alignment;
    }

    /** Returns the occupied byte size outside an enclosing array. */
    public int size() {
        return size;
    }

    /** Returns the byte distance between consecutive array elements, including padding. */
    public int arrayStride() {
        return align(size, alignment);
    }

    /**
     * Rounds a nonnegative byte count up to a positive alignment.
     *
     * @param value nonnegative byte count
     * @param alignment positive byte alignment
     * @return the aligned byte count
     * @throws ArithmeticException if the aligned result exceeds the signed int range
     */
    static int align(int value, int alignment) {
        int remainder = value % alignment;
        return remainder == 0 ? value : Math.addExact(value, alignment - remainder);
    }
}
