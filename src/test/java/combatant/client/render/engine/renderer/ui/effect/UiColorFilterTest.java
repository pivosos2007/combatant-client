/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.effect;

import combatant.client.render.engine.ui.effect.UiCoverageField;
import combatant.client.render.engine.ui.effect.UiCoverageProgram;
import combatant.client.render.engine.ui.effect.UiEffectChain;
import combatant.client.render.engine.ui.effect.UiSurfaceResponse;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import static org.junit.jupiter.api.Assertions.*;

final class UiColorFilterTest {
    private static final UiCoverageProgram FIELD = UiCoverageProgram.of(
            UiCoverageField.linear(0, 0, 100, 0, 0, 1, UiCoverageField.Curve.LINEAR));

    private static UiEffectChain.Step step(UiSurfaceResponse response) {
        return new UiEffectChain.Step(FIELD, response);
    }

    @Test void saturationPreservesAlphaAndUsesSharedField() {
        var red = new UiEffectChain.Color(1, 0, 0, .4f);
        var chain = UiEffectChain.of(step(new UiSurfaceResponse.Saturation(0f)));
        assertEquals(red, chain.sample(red, 0, 23));
        var half = chain.sample(red, 50, 23);
        assertEquals(.6063f, half.r(), .00001f);
        assertEquals(.1063f, half.g(), .00001f);
        assertEquals(.1063f, half.b(), .00001f);
        var gray = chain.sample(red, 100, 23);
        assertEquals(.2126f, gray.r(), .00001f);
        assertEquals(gray.r(), gray.g(), .00001f);
        assertEquals(gray.r(), gray.b(), .00001f);
        assertEquals(red.a(), gray.a());
    }

    @Test void filtersComposeInOrderAndClampAtEachStep() {
        var source = new UiEffectChain.Color(.8f, .25f, .1f, .6f);
        var bright = step(new UiSurfaceResponse.Brightness(2f));
        var contrast = step(new UiSurfaceResponse.Contrast(.5f));
        var chain = UiEffectChain.of(bright, contrast, step(new UiSurfaceResponse.Opacity(.5f)));
        var result = chain.sample(source, 100, 0);
        assertEquals(.75f, result.r(), .00001f);
        assertEquals(.5f, result.g(), .00001f);
        assertEquals(.35f, result.b(), .00001f);
        assertEquals(.3f, result.a(), .00001f);
        assertEquals(1f, UiEffectChain.of(contrast, bright).sample(source, 100, 0).r());
        assertEquals(source, chain.sample(source, 0, 0));
    }

    @Test void identitiesAndInvalidFactors() {
        assertSame(UiEffectChain.NONE, UiEffectChain.of(step(new UiSurfaceResponse.Saturation(1f)),
                step(new UiSurfaceResponse.Brightness(1f)), step(new UiSurfaceResponse.Contrast(1f))));
        assertThrows(IllegalArgumentException.class, () -> new UiSurfaceResponse.Saturation(Float.NaN));
        assertThrows(IllegalArgumentException.class, () -> new UiSurfaceResponse.Brightness(-.1f));
        assertThrows(IllegalArgumentException.class, () -> new UiSurfaceResponse.Contrast(2.1f));
        assertThrows(IllegalArgumentException.class, () -> new UiSurfaceResponse.Brightness(Float.POSITIVE_INFINITY));
    }

    @Test void recordsPreserveExistingHeaderAndCoverageStride() {
        var chain = UiEffectChain.of(step(new UiSurfaceResponse.Saturation(0f)),
                step(new UiSurfaceResponse.Brightness(2f)), step(new UiSurfaceResponse.Contrast(.5f)),
                step(new UiSurfaceResponse.Opacity(.25f)));
        int stride = UiEffectRecords.HEADER_WORDS * Integer.BYTES + UiCoverageRecords.BYTES;
        assertEquals(4 * stride, UiEffectRecords.byteSize(chain));
        ByteBuffer data = ByteBuffer.allocate(4 * stride + 4).order(ByteOrder.LITTLE_ENDIAN);
        data.position(4);
        UiEffectRecords.write(chain, data);
        assertEquals(4 * stride + 4, data.position());
        int[] ops = {UiEffectRecords.SATURATION, UiEffectRecords.BRIGHTNESS, UiEffectRecords.CONTRAST, UiEffectRecords.OPACITY};
        float[] factors = {0f, 2f, .5f, .25f};
        for (int i = 0; i < ops.length; i++) {
            int offset = 4 + i * stride;
            assertEquals(ops[i], data.getInt(offset));
            assertEquals(1, data.getInt(offset + 4));
            assertEquals(0, data.getInt(offset + 8));
            assertEquals(factors[i], data.getFloat(offset + 12));
        }
    }
}
