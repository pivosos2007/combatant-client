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

    @Test void sourceInvertUsesCoverageAndNeverChangesAlpha() {
        var source = new UiEffectChain.Color(.8f, .25f, .1f, .6f);
        var invert = new UiSurfaceResponse.SourceInvert(1f);
        var fieldChain = UiEffectChain.of(step(invert));
        assertEquals(source, fieldChain.sample(source, 0, 0));
        var half = fieldChain.sample(source, 50, 0);
        assertEquals(.5f, half.r(), 1e-6f);
        assertEquals(.5f, half.g(), 1e-6f);
        assertEquals(.5f, half.b(), 1e-6f);
        assertEquals(source.a(), half.a());
        var fullStep = new UiEffectChain.Step(invert);
        assertSame(UiCoverageProgram.FULL, fullStep.field());
        var full = UiEffectChain.of(fullStep).sample(source, -500, 300);
        assertEquals(.2f, full.r(), 1e-6f);
        assertEquals(.75f, full.g(), 1e-6f);
        assertEquals(.9f, full.b(), 1e-6f);
        assertEquals(source.a(), full.a());
        assertEquals(1f, UiCoverageProgram.FULL.rebase(100, 40, 2, 3).sample(-500, 300));
        var twice = UiEffectChain.of(fullStep, fullStep).sample(source, 0, 0);
        assertEquals(source.r(), twice.r(), 1e-6f);
        assertEquals(source.g(), twice.g(), 1e-6f);
        assertEquals(source.b(), twice.b(), 1e-6f);
        assertEquals(source.a(), twice.a());
    }

    @Test void duotoneUsesSourceGrayAndIsOrderDependent() {
        var source = new UiEffectChain.Color(1, 0, 0, .3f);
        var tone = new UiEffectChain.Step(new UiSurfaceResponse.Duotone(0x0000FF, 0xFF0000, 1f));
        var invert = new UiEffectChain.Step(new UiSurfaceResponse.SourceInvert(1f));
        var result = UiEffectChain.of(tone).sample(source, 0, 0);
        assertEquals(.2126f, result.r(), 1e-6f);
        assertEquals(0f, result.g(), 1e-6f);
        assertEquals(.7874f, result.b(), 1e-6f);
        assertEquals(source.a(), result.a());
        assertNotEquals(UiEffectChain.of(tone, invert).sample(source, 0, 0),
                UiEffectChain.of(invert, tone).sample(source, 0, 0));
    }

    @Test void solarizeHardAndSoftThresholdsAndValidation() {
        var source = new UiEffectChain.Color(.25f, .625f, .9f, 0f);
        var hard = UiEffectChain.of(new UiEffectChain.Step(new UiSurfaceResponse.Solarize(.625f, 0f, 1f)));
        var result = hard.sample(source, 0, 0);
        assertEquals(.25f, result.r(), 1e-6f);
        assertEquals(.375f, result.g(), 1e-6f);
        assertEquals(.1f, result.b(), 1e-6f);
        assertEquals(0f, result.a());
        var soft = UiEffectChain.of(new UiEffectChain.Step(new UiSurfaceResponse.Solarize(.625f, .125f, 1f)));
        assertEquals(.5f, soft.sample(source, 0, 0).g(), 1e-6f);
        assertSame(UiEffectChain.NONE, UiEffectChain.of(step(new UiSurfaceResponse.SourceInvert(0f)),
                step(new UiSurfaceResponse.Duotone(0, 0xFFFFFF, 0f)),
                step(new UiSurfaceResponse.Solarize(.5f, 0f, 0f))));
        assertThrows(IllegalArgumentException.class, () -> new UiSurfaceResponse.SourceInvert(Float.NaN));
        assertThrows(IllegalArgumentException.class, () -> new UiSurfaceResponse.Duotone(0xFF000000, 0, 1f));
        assertThrows(IllegalArgumentException.class, () -> new UiSurfaceResponse.Duotone(0, 0xFF000000, 1f));
        assertThrows(IllegalArgumentException.class, () -> new UiSurfaceResponse.Solarize(-.1f, 0f, 1f));
        assertThrows(IllegalArgumentException.class, () -> new UiSurfaceResponse.Solarize(.5f, Float.NaN, 1f));
        assertThrows(IllegalArgumentException.class, () -> new UiSurfaceResponse.Solarize(.5f, .1f, 2f));
    }

    @Test void mixedExtendedHeadersPreserveCoverageOffsetsAndReservedWords() {
        var chain = UiEffectChain.of(step(new UiSurfaceResponse.SourceInvert(.25f)),
                step(new UiSurfaceResponse.Duotone(0x123456, 0xFEDCBA, .75f)),
                step(new UiSurfaceResponse.Solarize(.625f, .125f, 1f)),
                step(new UiSurfaceResponse.Opacity(.4f)));
        int basic = UiEffectRecords.HEADER_WORDS * Integer.BYTES;
        int extra = UiEffectRecords.EXTENDED_WORDS * Integer.BYTES;
        int stride = basic + UiCoverageRecords.BYTES;
        int bytes = 4 * stride + 2 * extra;
        assertEquals(bytes, UiEffectRecords.byteSize(chain));
        ByteBuffer data = ByteBuffer.allocate(bytes + 8).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < data.capacity(); i++) data.put(i, (byte) 0x7f);
        data.position(4).limit(4 + bytes);
        UiEffectRecords.write(chain, data);
        assertEquals(4 + bytes, data.position());
        int tone = 4 + stride;
        int solar = tone + stride + extra;
        int opacity = solar + stride + extra;
        assertEquals(UiEffectRecords.SOURCE_INVERT, data.getInt(4));
        assertEquals(.25f, data.getFloat(16));
        assertEquals(UiEffectRecords.DUOTONE, data.getInt(tone));
        assertEquals(0x123456, data.getInt(tone + 8));
        assertEquals(.75f, data.getFloat(tone + 12));
        assertEquals(0xFEDCBA, data.getInt(tone + 16));
        assertEquals(UiEffectRecords.SOLARIZE, data.getInt(solar));
        assertEquals(.625f, data.getFloat(solar + 8));
        assertEquals(1f, data.getFloat(solar + 12));
        assertEquals(.125f, data.getFloat(solar + 16));
        for (int start : new int[]{tone, solar}) {
            for (int reserved = 20; reserved <= 28; reserved += 4) assertEquals(0, data.getInt(start + reserved));
            assertEquals(1, data.getInt(start + 4));
        }
        assertEquals(UiEffectRecords.OPACITY, data.getInt(opacity));
        assertEquals(.4f, data.getFloat(opacity + 12));
        ByteBuffer field = ByteBuffer.allocate(UiCoverageRecords.BYTES).order(ByteOrder.LITTLE_ENDIAN);
        UiCoverageRecords.write(FIELD, field);
        for (int start : new int[]{4 + basic, tone + basic + extra, solar + basic + extra, opacity + basic})
            for (int i = 0; i < field.capacity(); i++) assertEquals(field.get(i), data.get(start + i));
        data.clear();
        assertEquals((byte) 0x7f, data.get(3));
        assertEquals((byte) 0x7f, data.get(4 + bytes));
        ByteBuffer tooShort = ByteBuffer.allocate(bytes - 1).order(ByteOrder.LITTLE_ENDIAN);
        assertThrows(IllegalArgumentException.class, () -> UiEffectRecords.write(chain, tooShort));
        assertEquals(0, tooShort.position());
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
