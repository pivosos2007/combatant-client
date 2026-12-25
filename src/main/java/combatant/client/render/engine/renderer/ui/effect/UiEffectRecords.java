/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.effect;

import combatant.client.render.engine.rhi.CombatantRhi;
import combatant.client.render.engine.rhi.resource.ReadOnlyTableArena;
import combatant.client.render.engine.ui.effect.UiEffectChain;
import combatant.client.render.engine.ui.effect.UiSurfaceResponse;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Encodes immutable surface responses for both sampled and storage-table shader readers.
 * Each step starts with four 32-bit words (opcode, field count, operation parameter, scalar).
 * Duotone and Solarize append four parameter words before the coverage records. Other operations
 * retain the original four-word header. All reserved words are zero; see ui_surface_effect.glsl.
 * Ranges are little-endian and contain no GPU resource handles.
 */
public final class UiEffectRecords {
    /** Common header size in 32-bit words, excluding optional operation parameters. */
    public static final int HEADER_WORDS = 4;
    /** Additional words for the extended Duotone and Solarize headers. */
    public static final int EXTENDED_WORDS = 4;
    public static final int COLOR_MIX = 1;
    public static final int OPACITY = 2;
    public static final int SATURATION = 3;
    public static final int BRIGHTNESS = 4;
    public static final int CONTRAST = 5;
    public static final int MASK = 6;
    public static final int SOURCE_INVERT = 7;
    public static final int DUOTONE = 8;
    public static final int SOLARIZE = 9;
    private static final ReadOnlyTableArena.TableEncoder<UiEffectChain> ENCODER = UiEffectRecords::write;

    private UiEffectRecords() {}

    /** Returns the exact byte count for all headers and their coverage programs. */
    public static int byteSize(UiEffectChain chain) {
        int bytes = 0;
        for (var step : chain.steps()) {
            int words = HEADER_WORDS;
            if (step.response() instanceof UiSurfaceResponse.Duotone
                    || step.response() instanceof UiSurfaceResponse.Solarize) words += EXTENDED_WORDS;
            bytes = Math.addExact(bytes, Math.addExact(words * Integer.BYTES,
                    UiCoverageRecords.byteSize(step.field())));
        }
        return bytes;
    }

    /**
     * Writes the exact response range starting at the destination's current position.
     * @param chain nonempty resolved chain, in authoring order
     * @param out writable little-endian buffer; position advances by {@link #byteSize} bytes
     * @throws IllegalArgumentException if the range is empty or the buffer cannot contain it
     */
    public static void write(UiEffectChain chain, ByteBuffer out) {
        int bytes = byteSize(chain);
        if (bytes <= 0 || out == null || out.isReadOnly() || out.order() != ByteOrder.LITTLE_ENDIAN
                || out.remaining() < bytes) throw new IllegalArgumentException("Invalid effect record range");
        for (var step : chain.steps()) {
            int count = step.field().terms().size();
            switch (step.response()) {
                case UiSurfaceResponse.ColorMix mix -> out.putInt(COLOR_MIX).putInt(count)
                        .putInt(mix.rgb()).putFloat(mix.strength());
                case UiSurfaceResponse.Opacity opacity -> out.putInt(OPACITY).putInt(count)
                        .putInt(0).putFloat(opacity.multiplier());
                case UiSurfaceResponse.Mask mask -> out.putInt(MASK).putInt(count)
                        .putInt(0).putFloat(mask.inverted() ? 1f : 0f);
                case UiSurfaceResponse.Saturation saturation -> out.putInt(SATURATION).putInt(count)
                        .putInt(0).putFloat(saturation.factor());
                case UiSurfaceResponse.Brightness brightness -> out.putInt(BRIGHTNESS).putInt(count)
                        .putInt(0).putFloat(brightness.factor());
                case UiSurfaceResponse.Contrast contrast -> out.putInt(CONTRAST).putInt(count)
                        .putInt(0).putFloat(contrast.factor());
                case UiSurfaceResponse.SourceInvert invert -> out.putInt(SOURCE_INVERT).putInt(count)
                        .putInt(0).putFloat(invert.strength());
                case UiSurfaceResponse.Duotone tone -> out.putInt(DUOTONE).putInt(count)
                        .putInt(tone.shadowRgb()).putFloat(tone.strength())
                        .putInt(tone.highlightRgb()).putInt(0).putInt(0).putInt(0);
                case UiSurfaceResponse.Solarize solarize -> out.putInt(SOLARIZE).putInt(count)
                        .putFloat(solarize.threshold()).putFloat(solarize.strength())
                        .putFloat(solarize.softness()).putInt(0).putInt(0).putInt(0);
            }
            UiCoverageRecords.write(step.field(), out);
        }
    }

    public static ReadOnlyTableArena.Slice upload(CombatantRhi rhi, UiEffectChain chain) {
        return upload(rhi, chain, ReadOnlyTableArena.Preference.SAMPLED_TEXTURE);
    }

    /** Native callers may choose storage independently of the analytic clip range. */
    public static ReadOnlyTableArena.Slice upload(CombatantRhi rhi, UiEffectChain chain,
                                                 ReadOnlyTableArena.Preference preference) {
        return rhi.resources().readOnlyTables().uploadImmutable(rhi.advancedShaders(),
                preference, chain, byteSize(chain), ENCODER);
    }
}
