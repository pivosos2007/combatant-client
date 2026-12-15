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

class UiComponentConditionalRoutingTest {
    private static final String KEY = "@component:5:Outer:1:a:";
    private static UiRuntime runtime() {
        var runtime = new UiRuntime();
        runtime.setErrorPolicy(UiErrorPolicy.THROW);
        runtime.setTree(UiNodeSpec.fromDetachedSnapshot(KEY, UiNodeType.SHAPE,
                UiProps.fromDetachedSnapshot(Map.of("intrinsicWidth", 1f, "opacity", 0f)),
                UiStyle.DEFAULT, "", null, Map.of(), Map.of(), List.of()));
        return runtime;
    }

    @Test void inactiveBranchCannotRetryFailedProjection() {
        var flag = UiComponentIdentity.booleanState(false);
        var a = UiComponentIdentity.doubleState(2);
        var b = UiComponentIdentity.doubleState(3);
        var selected = UiComponentIdentity.selectDoubleState(flag, a, b);
        var runtime = runtime();
        try {
            var c = runtime.root().componentIdentities().getFirst();
            var calls = new AtomicInteger();
            runtime.bindComponentDouble(c, selected, "opacity", v -> {
                calls.incrementAndGet(); return v == 3 ? Double.NaN : v;
            });
            assertThrows(IllegalArgumentException.class, runtime::flushComponentStateBindings);
            c.state(a).set(5);
            assertEquals(0, runtime.flushComponentStateBindings());
            assertEquals(1, calls.get());
            c.state(flag).set(true);
            c.state(a).set(7);
            assertEquals(1, runtime.flushComponentStateBindings());
            assertEquals(7f, runtime.root().props().number("opacity", -1));
            assertEquals(2, calls.get());
        } finally { runtime.releaseDocument(); }
    }

    @Test void equalOutputSwitchStillMovesDependencies() {
        var flag = UiComponentIdentity.booleanState(false);
        var a = UiComponentIdentity.doubleState(2);
        var b = UiComponentIdentity.doubleState(2);
        var selected = UiComponentIdentity.selectDoubleState(flag, a, b);
        var runtime = runtime();
        try {
            var c = runtime.root().componentIdentities().getFirst();
            var calls = new AtomicInteger();
            runtime.bindComponentDouble(c, selected, "opacity", v -> { calls.incrementAndGet(); return v; });
            assertEquals(1, runtime.flushComponentStateBindings());
            c.state(flag).set(true);
            assertEquals(0, runtime.flushComponentStateBindings());
            assertEquals(1, calls.get());
            c.state(b).set(9);
            assertEquals(0, runtime.flushComponentStateBindings());
            c.state(a).set(4);
            assertEquals(1, runtime.flushComponentStateBindings());
            assertEquals(4f, runtime.root().props().number("opacity", -1));
            assertEquals(2, calls.get());
        } finally { runtime.releaseDocument(); }
    }

    @Test void failedNewBranchRemainsIndexedAndOldBranchCannotRetry() {
        var flag = UiComponentIdentity.booleanState(false);
        var a = UiComponentIdentity.doubleState(0);
        var b = UiComponentIdentity.doubleState(2);
        var attempts = new AtomicInteger();
        var risky = UiComponentIdentity.derivedDoubleState(a, v -> {
            attempts.incrementAndGet(); if (v == 0) throw new IllegalArgumentException("bad branch"); return v;
        });
        var selected = UiComponentIdentity.selectDoubleState(flag, risky, b);
        var runtime = runtime();
        try {
            var c = runtime.root().componentIdentities().getFirst();
            runtime.bindComponentDouble(c, selected, "opacity", v -> v);
            assertEquals(1, runtime.flushComponentStateBindings());
            c.state(flag).set(true);
            assertThrows(IllegalArgumentException.class, runtime::flushComponentStateBindings);
            c.state(b).set(3);
            assertEquals(0, runtime.flushComponentStateBindings());
            assertEquals(1, attempts.get());
            c.state(a).set(4);
            assertEquals(1, runtime.flushComponentStateBindings());
            assertEquals(4f, runtime.root().props().number("opacity", -1));
            assertEquals(2, attempts.get());
        } finally { runtime.releaseDocument(); }
    }

    @Test void nestedConditionalAndSharedLeafUseOnlyActiveDistinctInputs() {
        var outer = UiComponentIdentity.booleanState(false);
        var inner = UiComponentIdentity.booleanState(false);
        var a = UiComponentIdentity.doubleState(2);
        var b = UiComponentIdentity.doubleState(3);
        var nested = UiComponentIdentity.selectDoubleState(inner, a, b);
        var selected = UiComponentIdentity.selectDoubleState(outer, nested, a);
        var sum = UiComponentIdentity.derivedDoubleState(selected, a, (x, y) -> x + y);
        var runtime = runtime();
        try {
            var c = runtime.root().componentIdentities().getFirst();
            assertArrayEquals(new UiComponentIdentity.Cell[]{c.state(outer), c.state(a)}, c.state(sum).publicationInputs());
            runtime.bindComponentDouble(c, sum, "intrinsicWidth", v -> v);
            assertEquals(1, runtime.flushComponentStateBindings());
            c.state(inner).set(true); c.state(b).set(9);
            assertEquals(0, runtime.flushComponentStateBindings());
            c.state(outer).set(true);
            assertEquals(0, runtime.flushComponentStateBindings());
            assertArrayEquals(new UiComponentIdentity.Cell[]{c.state(outer), c.state(inner), c.state(a)}, c.state(sum).publicationInputs());
            c.state(inner).set(false);
            assertEquals(1, runtime.flushComponentStateBindings());
            assertEquals(11f, runtime.root().props().number("intrinsicWidth", -1));
            c.state(a).set(4); c.state(b).set(6);
            assertEquals(1, runtime.flushComponentStateBindings());
            assertEquals(10f, runtime.root().props().number("intrinsicWidth", -1));
        } finally { runtime.releaseDocument(); }
    }

    @Test void manualPublicationSwitchesRouteAndClosingPreservesSharedConsumer() {
        var flag = UiComponentIdentity.booleanState(false);
        var a = UiComponentIdentity.doubleState(2);
        var b = UiComponentIdentity.doubleState(3);
        var selected = UiComponentIdentity.selectDoubleState(flag, a, b);
        var runtime = runtime();
        try {
            var c = runtime.root().componentIdentities().getFirst();
            var binding = runtime.bindComponentDouble(c, selected, "opacity", v -> v);
            var other = runtime.bindComponentDouble(c, b, "intrinsicWidth", v -> v);
            assertEquals(2, runtime.flushComponentStateBindings());
            c.state(flag).set(true);
            assertTrue(binding.publish());
            assertEquals(0, runtime.flushComponentStateBindings());
            binding.close();
            c.state(a).set(5); c.state(b).set(8);
            assertEquals(1, runtime.flushComponentStateBindings());
            assertEquals(2f, runtime.root().props().number("opacity", -1));
            assertEquals(8f, runtime.root().props().number("intrinsicWidth", -1));
            assertTrue(other.isActive());
        } finally { runtime.releaseDocument(); }
    }
}
