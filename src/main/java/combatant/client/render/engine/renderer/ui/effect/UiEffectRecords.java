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

/** Each response header is followed by the same variable-length coverage records from C8. */
public final class UiEffectRecords {
    public static final int HEADER_WORDS = 4;
    public static final int COLOR_MIX = 1;
    public static final int OPACITY = 2;
    public static final int SATURATION = 3;
    public static final int BRIGHTNESS = 4;
    public static final int CONTRAST = 5;
    public static final int MASK = 6;
    private static final ReadOnlyTableArena.TableEncoder<UiEffectChain> ENCODER = UiEffectRecords::write;

    private UiEffectRecords() {}

    public static int byteSize(UiEffectChain chain) {
        int bytes = 0;
        for (var step : chain.steps()) {
            bytes = Math.addExact(bytes, Math.addExact(HEADER_WORDS * Integer.BYTES,
                    UiCoverageRecords.byteSize(step.field())));
        }
        return bytes;
    }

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
