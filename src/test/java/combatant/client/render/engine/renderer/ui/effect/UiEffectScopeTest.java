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

import static combatant.client.render.engine.ui.effect.UiEffectScope.Inheritance.*;
import static combatant.client.render.engine.ui.effect.UiSurfaceRole.*;
import static org.junit.jupiter.api.Assertions.*;

final class UiEffectScopeTest {
    private static final UiCoverageProgram FIELD = UiCoverageProgram.of(
            UiCoverageField.linear(0, 0, 100, 0, 0, 1, UiCoverageField.Curve.LINEAR));
    private static final UiEffectChain.Color BLACK = new UiEffectChain.Color(0, 0, 0, 0.6f);
    private static final UiEffectChain.Color WHITE = new UiEffectChain.Color(1, 1, 1, 0.6f);

    private static UiEffectChain color(int rgb) {
        return UiEffectChain.of(new UiEffectChain.Step(FIELD, new UiSurfaceResponse.ColorMix(rgb, 1f)));
    }

    private static UiEffectScope.Declaration declare(UiEffectScope scope, UiEffectScope.Inheritance mode) {
        return new UiEffectScope.Declaration(scope, mode);
    }

    @Test void sharedFieldHasIndependentForegroundAndBackgroundResponses() {
        UiEffectScope scope = UiEffectScope.of(Map.of(BACKGROUND, color(0xFFFFFF), CONTENT, color(0)));
        var bg = scope.chain(BACKGROUND);
        var fg = scope.chain(CONTENT);
        assertSame(bg.steps().getFirst().field(), fg.steps().getFirst().field());
        assertEquals(BLACK, bg.sample(BLACK, 0, 15));
        assertEquals(WHITE, bg.sample(BLACK, 100, 15));
        assertEquals(BLACK, fg.sample(WHITE, 100, 15));
        assertEquals(new UiEffectChain.Color(.5f, .5f, .5f, .6f), fg.sample(WHITE, 50, 15));
    }

    @Test void nestedScopesKeepCapturedChainAndRestoreParent() {
        UiEffectStack stack = new UiEffectStack();
        UiEffectChain tint = color(0xFFFFFF);
        UiEffectChain alpha = UiEffectChain.of(new UiEffectChain.Step(FIELD, new UiSurfaceResponse.Opacity(.2f)));
        UiEffectChain captured;
        try (var outer = stack.push(declare(UiEffectScope.of(CONTENT, tint), APPEND))) {
            assertSame(tint, stack.snapshot());
            try (var inner = stack.push(declare(UiEffectScope.of(CONTENT, alpha), APPEND))) {
                captured = stack.snapshot();
                assertEquals(2, captured.steps().size());
                assertEquals(.12f, captured.sample(BLACK, 100, 0).a(), .00001f);
                try (var role = stack.role(BACKGROUND)) { assertSame(UiEffectChain.NONE, stack.snapshot()); }
            }
            assertSame(tint, stack.snapshot());
        }
        assertFalse(stack.active());
        assertEquals(2, captured.steps().size());
    }

    @Test void overrideAndIsolationDoNotAffectSiblingRoles() {
        var outer = UiEffectScope.of(Map.of(BACKGROUND, color(0), CONTENT, color(0xFFFFFF)));
        var local = UiEffectScope.of(CONTENT, UiEffectChain.NONE);
        var override = outer.resolve(declare(local, OVERRIDE));
        assertSame(outer.chain(BACKGROUND), override.chain(BACKGROUND));
        assertSame(UiEffectChain.NONE, override.chain(CONTENT));
        assertSame(UiEffectScope.NONE, outer.resolve(declare(local, ISOLATE)));
        assertSame(outer, outer.resolve(declare(local, APPEND)));
    }

    @Test void noopAndOutOfOrderClose() {
        var noop = UiEffectChain.of(new UiEffectChain.Step(FIELD, new UiSurfaceResponse.Opacity(1f)));
        assertSame(UiEffectChain.NONE, noop);
        var stack = new UiEffectStack();
        var outer = stack.push(declare(UiEffectScope.of(CONTENT, color(0)), APPEND));
        var inner = stack.role(BACKGROUND);
        assertThrows(IllegalStateException.class, outer::close);
        inner.close();
        outer.close();
        outer.close();
        assertFalse(stack.active());
    }

    @Test void recordsHaveExactVariableLengthAndKeepCoverageLayout() {
        UiCoverageProgram two = FIELD.then(UiCoverageProgram.Combine.MULTIPLY,
                UiCoverageField.radialWave(20, 20, 5, 2, UiCoverageField.Curve.SMOOTH));
        var chain = UiEffectChain.of(new UiEffectChain.Step(two, new UiSurfaceResponse.ColorMix(0xABCDEF, .5f)),
                new UiEffectChain.Step(FIELD, new UiSurfaceResponse.Opacity(.25f)));
        int bytes = UiEffectRecords.byteSize(chain);
        int second = 16 + 2 * UiCoverageRecords.BYTES;
        assertEquals(second + 16 + UiCoverageRecords.BYTES, bytes);
        ByteBuffer data = ByteBuffer.allocate(bytes + 8).order(ByteOrder.LITTLE_ENDIAN);
        data.position(4);
        UiEffectRecords.write(chain, data);
        assertEquals(bytes + 4, data.position());
        assertEquals(UiEffectRecords.COLOR_MIX, data.getInt(4));
        assertEquals(2, data.getInt(8));
        assertEquals(0xABCDEF, data.getInt(12));
        assertEquals(.5f, data.getFloat(16));
        assertEquals(UiEffectRecords.OPACITY, data.getInt(4 + second));
        assertEquals(1, data.getInt(8 + second));
        ByteBuffer shortBuffer = ByteBuffer.allocate(bytes - 1).order(ByteOrder.LITTLE_ENDIAN);
        assertThrows(IllegalArgumentException.class, () -> UiEffectRecords.write(chain, shortBuffer));
        assertEquals(0, shortBuffer.position());
    }
}
