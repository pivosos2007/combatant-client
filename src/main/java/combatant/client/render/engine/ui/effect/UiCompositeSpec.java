/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.ui.effect;

import combatant.client.render.engine.renderer.ui.blend.UiBackdropBlendMode;

import java.util.Objects;

/**
 * Composites one already evaluated source surface against a destination in display RGB.
 * Unlike source-local responses, the operation applies once to the complete isolated source.
 *
 * @param operation destination-dependent operation
 * @param opacity multiplier of the source coverage, in [0, 1]
 */
public record UiCompositeSpec(Operation operation, float opacity) {
    public UiCompositeSpec {
        Objects.requireNonNull(operation, "operation");
        opacity = unit(opacity);
    }

    /** Standard source-over color blending or a coverage-masked destination transform. */
    public sealed interface Operation permits Blend, DestinationInvert {
        int shaderId();
        float strength();
    }

    /**
     * Blends straight source and destination colors before Porter-Duff source-over.
     * Strength zero uses normal source-over, rather than suppressing the source.
     * Optical material responses are not standard blend operators and are rejected.
     */
    public record Blend(UiBackdropBlendMode mode, float strength) implements Operation {
        public Blend {
            Objects.requireNonNull(mode, "mode");
            if (!mode.isStandardColorBlend()) throw new IllegalArgumentException("Not a standard color blend: " + mode);
            strength = unit(strength);
        }

        @Override public int shaderId() { return mode.shaderId(); }
    }

    /**
     * Inverts existing destination RGB by source coverage times strength, ignoring source RGB.
     * Does not add source color or increase destination alpha. A transparent destination has
     * no visible color to invert. This is neither SourceInvert nor Difference blending.
     */
    public record DestinationInvert(float strength) implements Operation {
        public DestinationInvert { strength = unit(strength); }
        @Override public int shaderId() { return -1; }
    }

    /** Storage encoding, independent of the color blend operation. All RGB is display-referred. */
    public enum AlphaEncoding {
        STRAIGHT(0), PREMULTIPLIED(1), OPAQUE(2);

        private final int shaderId;
        AlphaEncoding(int shaderId) { this.shaderId = shaderId; }

        /** Packs source and destination encoding into an exactly representable shader word. */
        public static int pack(AlphaEncoding source, AlphaEncoding destination) {
            return Objects.requireNonNull(source, "source encoding").shaderId
                    | (Objects.requireNonNull(destination, "destination encoding").shaderId << 2);
        }
    }

    /** Returns true only if the operation cannot change any destination pixel. */
    public boolean identity() {
        return opacity == 0f || operation instanceof DestinationInvert invert && invert.strength() == 0f;
    }

    private static float unit(float value) {
        if (!Float.isFinite(value)) throw new IllegalArgumentException("Nonfinite compositing parameter");
        return Math.max(0f, Math.min(1f, value));
    }
}
