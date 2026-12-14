/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.core;

import combatant.client.render.engine.renderer.ui.runtime.error.UiErrorPolicy;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class UiComponentTypedStateTest {
    private static final String KEY = "@component:5:Outer:1:a:";
    private static UiRuntime runtime() {
        var runtime = new UiRuntime();
        runtime.setErrorPolicy(UiErrorPolicy.THROW);
        runtime.setTree(UiNodeSpec.fromDetachedSnapshot(KEY, UiNodeType.SHAPE,
                UiProps.fromDetachedSnapshot(Map.of("intrinsicWidth", 1f, "opacity", 0f)),
                UiStyle.DEFAULT, "", null, Map.of(), Map.of(), List.of()));
        return runtime;
    }

    @Test void doubleGraphPublishesOnlyChangedResults() {
        var a = UiComponentIdentity.doubleState(2.5);
        var b = UiComponentIdentity.doubleState(1.5);
        var unrelated = UiComponentIdentity.booleanState(false);
        var calls = new AtomicInteger();
        var sum = UiComponentIdentity.derivedDoubleState(a, b, (x, y) -> { calls.incrementAndGet(); return x + y; });
        var runtime = runtime();
        try {
            var c = runtime.root().componentIdentities().getFirst();
            var projections = new AtomicInteger();
            runtime.bindComponentDouble(c, sum, "intrinsicWidth", x -> { projections.incrementAndGet(); return x; });
            assertEquals(1, runtime.flushComponentStateBindings());
            c.state(unrelated).set(true);
            assertEquals(0, runtime.flushComponentStateBindings());
            c.state(a).set(3.5); c.state(b).set(.5);
            assertEquals(0, runtime.flushComponentStateBindings());
            assertEquals(2, calls.get()); assertEquals(1, projections.get());
            c.state(b).set(2.5);
            assertEquals(1, runtime.flushComponentStateBindings());
            assertEquals(6f, runtime.root().props().number("intrinsicWidth", -1));
        } finally { runtime.releaseDocument(); }
    }

    @Test void conditionalDoesNotEvaluateInactiveBranchAndRecoversAfterSwitchFailure() {
        var flag = UiComponentIdentity.booleanState(false);
        var input = UiComponentIdentity.doubleState(0);
        var safe = UiComponentIdentity.doubleState(.25);
        var calls = new AtomicInteger();
        var risky = UiComponentIdentity.derivedDoubleState(input, x -> {
            calls.incrementAndGet(); if (x == 0) throw new IllegalArgumentException("bad branch"); return x;
        });
        var selected = UiComponentIdentity.selectDoubleState(flag, risky, safe);
        var runtime = runtime();
        try {
            var c = runtime.root().componentIdentities().getFirst();
            runtime.bindComponentDouble(c, selected, "opacity", x -> x);
            assertEquals(1, runtime.flushComponentStateBindings());
            assertEquals(0, calls.get());
            c.state(input).set(-1); c.state(input).set(0);
            assertEquals(0, runtime.flushComponentStateBindings());
            assertEquals(0, calls.get());
            c.state(flag).set(true);
            assertThrows(IllegalArgumentException.class, runtime::flushComponentStateBindings);
            assertEquals(.25f, runtime.root().props().number("opacity", -1));
            c.state(input).set(.75);
            assertEquals(1, runtime.flushComponentStateBindings());
            assertEquals(.75f, runtime.root().props().number("opacity", -1));
            c.state(flag).set(false);
            assertEquals(1, runtime.flushComponentStateBindings());
            assertEquals(.25f, runtime.root().props().number("opacity", -1));
        } finally { runtime.releaseDocument(); }
    }

    @Test void signedZeroAndNaNPayloadRetainEffectiveStateRevision() {
        var input = UiComponentIdentity.doubleState(0.0);
        var derived = UiComponentIdentity.derivedDoubleState(input, x -> x);
        var runtime = runtime();
        try {
            var c = runtime.root().componentIdentities().getFirst();
            var d = c.state(derived);
            long rev = d.revision();
            c.state(input).set(-0.0);
            assertEquals(rev + 1, d.revision());
            assertEquals(Double.doubleToRawLongBits(-0.0), Double.doubleToRawLongBits(d.get()));
            c.state(input).set(Double.longBitsToDouble(0x7ff8000000000001L));
            assertEquals(rev + 2, d.revision());
            c.state(input).set(Double.longBitsToDouble(0x7ff8000000000002L));
            assertEquals(rev + 3, d.revision());
        } finally { runtime.releaseDocument(); }
    }

    @Test void floatOverflowRejectedAndBooleanMappingSharesPublicationQueue() {
        var input = UiComponentIdentity.doubleState(Double.MAX_VALUE);
        var flag = UiComponentIdentity.booleanState(false);
        var runtime = runtime();
        try {
            var c = runtime.root().componentIdentities().getFirst();
            runtime.bindComponentDouble(c, input, "intrinsicWidth", x -> x);
            runtime.bindComponentBoolean(c, flag, "opacity", .8f, .2f);
            assertThrows(IllegalArgumentException.class, runtime::flushComponentStateBindings);
            assertEquals(1f, runtime.root().props().number("intrinsicWidth", -1));
            assertEquals(1, runtime.flushComponentStateBindings());
            c.state(input).set(10.5); c.state(flag).set(true);
            assertEquals(2, runtime.flushComponentStateBindings());
            assertEquals(10.5f, runtime.root().props().number("intrinsicWidth", -1));
            assertEquals(.8f, runtime.root().props().number("opacity", -1));
        } finally { runtime.releaseDocument(); }
    }

    @Test void exactLongProjectionDoesNotRoundBeforeMapping() {
        var input = UiComponentIdentity.longState(Long.MAX_VALUE);
        var runtime = runtime();
        try {
            var c = runtime.root().componentIdentities().getFirst();
            runtime.bindComponentFloat(c, input, "opacity", x -> (x & 1L) == 1L ? 1 : 0);
            assertEquals(1, runtime.flushComponentStateBindings());
            c.state(input).set(Long.MAX_VALUE - 1);
            assertEquals(1, runtime.flushComponentStateBindings());
            assertEquals(0f, runtime.root().props().number("opacity", -1));
        } finally { runtime.releaseDocument(); }
    }
}
