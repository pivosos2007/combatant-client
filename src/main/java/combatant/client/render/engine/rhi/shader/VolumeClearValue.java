/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.rhi.shader;

import com.mojang.renderpearl.api.GpuFormat;

/**
 * Four-component clear payload with an explicit interpretation of its 32-bit words.
 * Floating-point components are stored as raw IEEE 754 bits; integer components retain
 * their signed or unsigned bit patterns. The payload does not clamp values or validate
 * the destination format. Both backends use {@link #validateKind(GpuFormat)} to check
 * the payload interpretation before recording a clear.
 *
 * @param kind interpretation of all four component words
 * @param x first component word (red)
 * @param y second component word (green)
 * @param z third component word (blue)
 * @param w fourth component word (alpha)
 */
public record VolumeClearValue(Kind kind, int x, int y, int z, int w) {
    /** Component interpretation; does not describe the target's bit depth. */
    public enum Kind {
        /** Raw 32-bit floating-point bits. */
        FLOAT,
        /** Signed 32-bit integer values. */
        SIGNED_INT,
        /** Unsigned 32-bit values represented by Java int bit patterns. */
        UNSIGNED_INT
    }

    /**
     * Stores the words without conversion or range checks.
     * @throws IllegalArgumentException if kind is null
     */
    public VolumeClearValue {
        if (kind == null) throw new IllegalArgumentException("kind");
    }

    /**
     * Encodes floating-point components as raw bits without color-space conversion or clamping.
     * @param x red component
     * @param y green component
     * @param z blue component
     * @param w alpha component
     * @return the floating-point clear payload
     */
    public static VolumeClearValue floats(float x, float y, float z, float w) {
        return new VolumeClearValue(Kind.FLOAT,
                Float.floatToRawIntBits(x), Float.floatToRawIntBits(y),
                Float.floatToRawIntBits(z), Float.floatToRawIntBits(w));
    }

    /**
     * Creates a signed-integer payload without conversion.
     * @param x signed red component
     * @param y signed green component
     * @param z signed blue component
     * @param w signed alpha component
     * @return the signed-integer payload with unchanged words
     */
    public static VolumeClearValue signedInts(int x, int y, int z, int w) {
        return new VolumeClearValue(Kind.SIGNED_INT, x, y, z, w);
    }

    /**
     * Creates an unsigned-integer payload from the supplied 32-bit words.
     * @param x unsigned red component bits
     * @param y unsigned green component bits
     * @param z unsigned blue component bits
     * @param w unsigned alpha component bits
     * @return the unsigned-integer payload; negative Java ints encode values above 2^31 - 1
     */
    public static VolumeClearValue unsignedInts(int x, int y, int z, int w) {
        return new VolumeClearValue(Kind.UNSIGNED_INT, x, y, z, w);
    }

    /** @return floating-point zero in every component, including alpha */
    public static VolumeClearValue zeroFloat() {
        return floats(0.0f, 0.0f, 0.0f, 0.0f);
    }

    /**
     * Checks the clear kind required by the target format's numeric interpretation,
     * using the same classification for both native backends. Packed RGB10A2_UINT
     * requires unsigned components even though its component type describes opaque
     * 32-bit storage. Packed normalized and floating formats still require FLOAT.
     * This check does not establish format support, native external-format compatibility
     * or component range validity.
     *
     * @param format non-null destination format
     * @throws IllegalArgumentException if the payload kind differs from the required kind
     * @throws NullPointerException if the format is null
     */
    public void validateKind(GpuFormat format) {
        Kind expected = format == GpuFormat.RGB10A2_UINT ? Kind.UNSIGNED_INT : switch (format.componentType()) {
            case UINT_8, UINT_16, UINT_32 -> Kind.UNSIGNED_INT;
            case SINT_8, SINT_16, SINT_32 -> Kind.SIGNED_INT;
            default -> Kind.FLOAT;
        };
        if (kind != expected) {
            throw new IllegalArgumentException("Clear value kind " + kind + " is incompatible with "
                    + format + "; expected " + expected);
        }
    }

    /** @return the first word reinterpreted as a float, regardless of kind */
    public float floatX() { return Float.intBitsToFloat(x); }
    /** @return the second word reinterpreted as a float, regardless of kind */
    public float floatY() { return Float.intBitsToFloat(y); }
    /** @return the third word reinterpreted as a float, regardless of kind */
    public float floatZ() { return Float.intBitsToFloat(z); }
    /** @return the fourth word reinterpreted as a float, regardless of kind */
    public float floatW() { return Float.intBitsToFloat(w); }
}
