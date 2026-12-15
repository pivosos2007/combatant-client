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

class UiComponentPublicationInputsTest {
    private static final String KEY = "@component:5:Outer:1:a:";
    private static final UiComponentIdentity.StateKey<UiComponentIdentity.LongCell> A = UiComponentIdentity.longState(2);
    private static final UiComponentIdentity.StateKey<UiComponentIdentity.LongCell> B = UiComponentIdentity.longState(3);
    private static final UiComponentIdentity.StateKey<UiComponentIdentity.LongCell> OTHER = UiComponentIdentity.longState(0);
    private static final UiComponentIdentity.StateKey<UiComponentIdentity.DerivedLongCell> LEFT =
            UiComponentIdentity.derivedLongState(A, B, (a, b) -> a + b);
    private static final UiComponentIdentity.StateKey<UiComponentIdentity.DerivedLongCell> RIGHT =
            UiComponentIdentity.derivedLongState(A, a -> a * 2);
    private static final UiComponentIdentity.StateKey<UiComponentIdentity.DerivedLongCell> DIAMOND =
            UiComponentIdentity.derivedLongState(LEFT, RIGHT, (a, b) -> a + b);

    private static UiRuntime runtime() {
        var runtime = new UiRuntime();
        runtime.setErrorPolicy(UiErrorPolicy.THROW);
        runtime.setTree(UiNodeSpec.fromDetachedSnapshot(KEY, UiNodeType.SHAPE,
                UiProps.fromDetachedSnapshot(Map.of("intrinsicWidth", 1f, "opacity", 0f)),
                UiStyle.DEFAULT, "", null, Map.of(), Map.of(), List.of()));
        return runtime;
    }

    private static UiComponentIdentity identity(UiRuntime runtime) {
        return runtime.root().componentIdentities().getFirst();
    }

    @Test void unrelatedMutationDoesNotRescheduleFailedProjection() {
        var runtime = runtime();
        try {
            var component = identity(runtime); var calls = new AtomicInteger();
            runtime.bindComponentFloat(component, A, "opacity", a -> {
                calls.incrementAndGet(); return a == 2 ? Double.NaN : a;
            });
            assertThrows(IllegalArgumentException.class, runtime::flushComponentStateBindings);
            component.state(OTHER).set(1);
            assertEquals(0, runtime.flushComponentStateBindings());
            component.state(B).set(9);
            assertEquals(0, runtime.flushComponentStateBindings());
            assertEquals(1, calls.get());
            component.state(A).set(4);
            assertEquals(1, runtime.flushComponentStateBindings());
            assertEquals(2, calls.get());
        } finally { runtime.releaseDocument(); }
    }

    @Test void diamondRegistersDistinctLeavesAndCoalescesTheirMutations() {
        var runtime = runtime();
        try {
            var component = identity(runtime); var calls = new AtomicInteger();
            var inputs = component.state(DIAMOND).publicationInputs();
            assertArrayEquals(new UiComponentIdentity.Cell[]{component.state(A), component.state(B)}, inputs);
            runtime.bindComponentFloat(component, DIAMOND, "intrinsicWidth", v -> { calls.incrementAndGet(); return v; });
            assertEquals(1, runtime.flushComponentStateBindings());
            assertEquals(9f, runtime.root().props().number("intrinsicWidth", -1));
            component.state(A).set(4);
            component.state(B).set(5);
            component.state(A).set(6);
            assertEquals(1, runtime.flushComponentStateBindings());
            assertEquals(23f, runtime.root().props().number("intrinsicWidth", -1));
            assertEquals(2, calls.get());
            assertEquals(0, runtime.flushComponentStateBindings());
        } finally { runtime.releaseDocument(); }
    }

    @Test void onlyRelatedFailedDerivedBindingIsRetried() {
        var runtime = runtime();
        try {
            var component = identity(runtime); var calls = new AtomicInteger();
            runtime.bindComponentFloat(component, DIAMOND, "opacity", v -> {
                calls.incrementAndGet(); return v == 9 ? Double.NaN : v;
            });
            assertThrows(IllegalArgumentException.class, runtime::flushComponentStateBindings);
            component.state(OTHER).set(5);
            assertEquals(0, runtime.flushComponentStateBindings());
            assertEquals(1, calls.get());
            component.state(B).set(4);
            assertEquals(1, runtime.flushComponentStateBindings());
            assertEquals(2, calls.get());
        } finally { runtime.releaseDocument(); }
    }

    @Test void closingOneConsumerPreservesOtherConsumerOfSharedLeaf() {
        var runtime = runtime();
        try {
            var component = identity(runtime); var calls = new AtomicInteger();
            var a = runtime.bindComponentFloat(component, A, "opacity", v -> { calls.incrementAndGet(); return v; });
            var b = runtime.bindComponentFloat(component, DIAMOND, "intrinsicWidth", v -> v);
            assertEquals(2, runtime.flushComponentStateBindings());
            a.close();
            component.state(A).set(5);
            assertEquals(1, runtime.flushComponentStateBindings());
            assertEquals(1, calls.get());
            assertEquals(18f, runtime.root().props().number("intrinsicWidth", -1));
            b.close();
            component.state(B).set(8);
            assertEquals(0, runtime.flushComponentStateBindings());
            assertFalse(b.isActive());
        } finally { runtime.releaseDocument(); }
    }

    @Test void dirtyDuringBatchIsNotLostWhenLaterBindingAlreadyQueued() {
        var runtime = runtime();
        try {
            var component = identity(runtime);
            runtime.bindComponentFloat(component, A, "opacity", v -> {
                if (v == 2) component.state(B).set(7);
                return v;
            });
            var calls = new AtomicInteger();
            runtime.bindComponentFloat(component, B, "intrinsicWidth", v -> { calls.incrementAndGet(); return v; });
            assertEquals(1, runtime.flushComponentStateBindings());
            assertEquals(1f, runtime.root().props().number("intrinsicWidth", -1));
            assertEquals(0, calls.get());
            assertEquals(1, runtime.flushComponentStateBindings());
            assertEquals(7f, runtime.root().props().number("intrinsicWidth", -1));
            assertEquals(0, runtime.flushComponentStateBindings());
            assertEquals(1, calls.get());
            component.state(B).set(8);
            assertEquals(1, runtime.flushComponentStateBindings());
            assertEquals(2, calls.get());
        } finally { runtime.releaseDocument(); }
    }
}
