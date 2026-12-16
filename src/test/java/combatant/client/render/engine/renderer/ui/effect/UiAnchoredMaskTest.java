/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.effect;

import combatant.client.render.engine.ui.effect.*;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Map;

import static combatant.client.render.engine.ui.effect.UiCoverageField.Curve.*;
import static combatant.client.render.engine.ui.effect.UiCoverageProgram.Combine.*;
import static combatant.client.render.engine.ui.effect.UiEffectScope.CoordinateSpace.*;
import static combatant.client.render.engine.ui.effect.UiEffectScope.Inheritance.*;
import static combatant.client.render.engine.ui.effect.UiSurfaceRole.*;
import static org.junit.jupiter.api.Assertions.*;

final class UiAnchoredMaskTest {
    private static final UiCoverageProgram RAMP = UiCoverageProgram.of(
            UiCoverageField.linear(0, 0, 1, 0, 0, 1, LINEAR));
    private static final UiEffectChain.Color SOURCE = new UiEffectChain.Color(.2f, .4f, .6f, .8f);

    private static UiEffectChain mask(UiCoverageProgram program, boolean inverted) {
        return UiEffectChain.of(new UiEffectChain.Step(program, new UiSurfaceResponse.Mask(inverted)));
    }

    @Test void maskConsumesFinalCompositionAndPreservesStraightRgb() {
        var program = RAMP.then(MULTIPLY, UiCoverageField.linear(0, 0, 0, 1, 0, 1, LINEAR));
        var normal = mask(program, false);
        var inverse = mask(program, true);
        assertEquals(.2f, normal.sample(SOURCE, .5f, .5f).a(), .00001f);
        assertEquals(.6f, inverse.sample(SOURCE, .5f, .5f).a(), .00001f);
        assertEquals(SOURCE.r(), normal.sample(SOURCE, 0, 0).r());
        assertEquals(0f, normal.sample(SOURCE, 0, 1).a());
        assertEquals(SOURCE, inverse.sample(SOURCE, 0, 1));
        assertEquals(SOURCE, normal.sample(SOURCE, 1, 1));
    }

    @Test void normalizedRootSharesResolvedFieldAcrossRolesAndCachesUnchangedBounds() {
        var tint = UiEffectChain.of(new UiEffectChain.Step(RAMP, new UiSurfaceResponse.ColorMix(0xffffff, 1f)));
        var declaration = new UiEffectScope.Declaration(UiEffectScope.of(Map.of(
                BACKGROUND, tint, CONTENT, mask(RAMP, false), BORDER, tint)), APPEND);
        var binding = declaration.bind(ROOT_NORMALIZED);
        var resolved = binding.resolve(20, 40, 100, 50);
        var background = resolved.scope().chain(BACKGROUND);
        var content = resolved.scope().chain(CONTENT);
        assertSame(background, resolved.scope().chain(BORDER));
        assertSame(background.steps().getFirst().field(), content.steps().getFirst().field());
        assertEquals(.4f, content.sample(SOURCE, 70, 45).a(), .00001f);
        assertEquals(.6f, background.sample(SOURCE, 70, 85).r(), .00001f);
        assertSame(resolved, binding.resolve(20, 40, 100, 50));
        var moved = binding.resolve(40, 40, 100, 50);
        assertNotSame(resolved, moved);
        assertEquals(.4f, moved.scope().chain(CONTENT).sample(SOURCE, 90, 45).a(), .00001f);
        assertEquals(.4f, content.sample(SOURCE, 70, 45).a(), .00001f);
    }

    @Test void rebasingKeepsAuthoredMetricsAndTermOrder() {
        var disk = UiCoverageField.radialWave(.5f, .5f, .25f, .2f, SMOOTH);
        var box = new UiCoverageField(UiCoverageField.Metric.BOX,
                new UiCoverageField.Transform(.2f, .3f, 1f, .3f, -.2f, 1f), .1f, .5f, 1f, 0f, LINEAR);
        var program = UiCoverageProgram.of(disk).then(UNION, box).then(DIFFERENCE,
                UiCoverageField.linear(0, 0, 1, 1, 0, 1, LINEAR));
        var mapped = program.rebase(30, 60, 200, 80);
        assertSame(program, program.rebase(0, 0, 1, 1));
        for (float x : new float[]{0f, .2f, .5f, .75f, 1f}) {
            for (float y : new float[]{0f, .3f, .5f, .8f, 1f}) {
                assertEquals(program.sample(x, y), mapped.sample(30 + x * 200, 60 + y * 80), .00001f);
            }
        }
    }

    @Test void nestedScopesKeepRootAnchorsAndExplicitRoleSuppression() {
        var outer = new UiEffectScope.Declaration(UiEffectScope.of(Map.of(
                BACKGROUND, mask(RAMP, false), CONTENT, mask(RAMP, false))), APPEND).bind(ROOT_NORMALIZED);
        var inner = new UiEffectScope.Declaration(UiEffectScope.of(Map.of(
                BACKGROUND, UiEffectChain.NONE, CONTENT, mask(RAMP, true))), OVERRIDE).bind(ROOT_NORMALIZED);
        var stack = new UiEffectStack();
        UiEffectChain captured;
        try (var first = stack.push(outer.resolve(0, 0, 100, 100))) {
            captured = stack.snapshot();
            try (var second = stack.push(inner.resolve(25, 0, 50, 100))) {
                assertEquals(.6f, stack.snapshot().sample(SOURCE, 37.5f, 0).a(), .00001f);
                try (var role = stack.role(BACKGROUND)) { assertSame(UiEffectChain.NONE, stack.snapshot()); }
            }
            assertSame(captured, stack.snapshot());
        }
        assertFalse(stack.active());
        assertEquals(.4f, captured.sample(SOURCE, 50, 0).a(), .00001f);
    }

    @Test void targetPixelAndEmptyBindingsHaveExplicitSemantics() {
        var declaration = new UiEffectScope.Declaration(UiEffectScope.of(CONTENT, mask(RAMP, false)), APPEND);
        assertSame(declaration, declaration.bind(TARGET).resolve(10, 20, 0, 0));
        var pixels = declaration.bind(ROOT_PIXELS);
        var placed = pixels.resolve(10, 20, 100, 100);
        assertSame(placed, pixels.resolve(10, 20, 200, 300));
        assertEquals(.4f, placed.scope().chain(CONTENT).sample(SOURCE, 10.5f, 20).a(), .00001f);
        var normalized = declaration.bind(ROOT_NORMALIZED);
        assertThrows(IllegalArgumentException.class, () -> normalized.resolve(0, 0, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> normalized.resolve(0, Float.NaN, 1, 1));
        assertThrows(IllegalArgumentException.class, () -> RAMP.rebase(0, 0, -1, 1));
        var suppress = new UiEffectScope.Declaration(UiEffectScope.of(CONTENT, UiEffectChain.NONE), OVERRIDE);
        assertSame(suppress, suppress.bind(ROOT_NORMALIZED).resolve(0, 0, 0, 0));
    }

    @Test void maskRecordsKeepHeaderAndEncodeInversionAfterCoverageTerms() {
        var program = RAMP.then(DIFFERENCE, UiCoverageField.radialWave(.5f, .5f, .1f, 0f, LINEAR));
        var chain = mask(program, false).then(mask(program, true));
        int stride = UiEffectRecords.HEADER_WORDS * Integer.BYTES + 2 * UiCoverageRecords.BYTES;
        assertEquals(2 * stride, UiEffectRecords.byteSize(chain));
        ByteBuffer data = ByteBuffer.allocate(2 * stride).order(ByteOrder.LITTLE_ENDIAN);
        UiEffectRecords.write(chain, data);
        for (int i = 0; i < 2; i++) {
            int offset = i * stride;
            assertEquals(UiEffectRecords.MASK, data.getInt(offset));
            assertEquals(2, data.getInt(offset + 4));
            assertEquals(0, data.getInt(offset + 8));
            assertEquals((float) i, data.getFloat(offset + 12));
        }
    }
}
