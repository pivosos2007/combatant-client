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

class UiComponentPublicationQueueTest {
    private static final String A = "@component:5:Outer:1:a:";
    private static final String B = "@component:5:Outer:1:b:";
    private static final UiComponentIdentity.StateKey<UiComponentIdentity.LongCell> VALUE = UiComponentIdentity.longState(10);
    private static final UiComponentIdentity.StateKey<UiComponentIdentity.LongCell> OTHER = UiComponentIdentity.longState(0);
    private static final UiComponentIdentity.StateKey<UiComponentIdentity.DerivedLongCell> PARITY =
            UiComponentIdentity.derivedLongState(VALUE, v -> v & 1L);

    private static UiNodeSpec spec(String key, UiNodeType type) {
        return UiNodeSpec.fromDetachedSnapshot(key, type,
                UiProps.fromDetachedSnapshot(Map.of("intrinsicWidth", 1f, "opacity", 0f)),
                UiStyle.DEFAULT, "", null, Map.of(), Map.of(), List.of());
    }

    private static UiComponentIdentity identity(UiNode node) { return node.componentIdentities().getFirst(); }

    @Test void dirtyWorkIsCoalescedAndDoesNotTouchOtherInstances() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(UiNodeSpec.root(spec(A, UiNodeType.SHAPE), spec(B, UiNodeType.SHAPE)));
            var a = runtime.root().children().getFirst();
            var b = runtime.root().children().getLast();
            var ac = identity(a); var bc = identity(b);
            var aCalls = new AtomicInteger(); var bCalls = new AtomicInteger();
            runtime.bindComponentFloat(ac, VALUE, "intrinsicWidth", v -> { aCalls.incrementAndGet(); return v; });
            runtime.bindComponentFloat(bc, VALUE, "intrinsicWidth", v -> { bCalls.incrementAndGet(); return v; });
            assertEquals(2, runtime.flushComponentStateBindings());
            for (int i = 0; i < 10; i++) assertEquals(0, runtime.flushComponentStateBindings());
            ac.state(VALUE).set(20); ac.state(VALUE).set(30);
            assertEquals(1, aCalls.get()); // no callback inside setter
            assertEquals(1, runtime.flushComponentStateBindings());
            assertEquals(30f, a.props().number("intrinsicWidth", -1));
            assertEquals(10f, b.props().number("intrinsicWidth", -1));
            assertEquals(2, aCalls.get()); assertEquals(1, bCalls.get());
            ac.state(OTHER).set(1);
            assertEquals(0, runtime.flushComponentStateBindings());
            assertEquals(2, aCalls.get());
        } finally { runtime.releaseDocument(); }
    }

    @Test void derivedEqualOutputDoesNotInvalidatePaintOrMeasure() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(spec(A, UiNodeType.SHAPE));
            var root = runtime.root(); var component = identity(root);
            var calls = new AtomicInteger();
            runtime.bindComponentFloat(component, PARITY, "opacity", v -> { calls.incrementAndGet(); return v; });
            assertEquals(0, runtime.flushComponentStateBindings());
            root.finishMeasurement(); root.finishAssignment();
            component.state(VALUE).set(12);
            assertEquals(0, runtime.flushComponentStateBindings());
            assertEquals(1, calls.get());
            component.state(VALUE).set(13);
            assertEquals(1, runtime.flushComponentStateBindings());
            assertEquals(1f, root.props().number("opacity", -1));
            assertFalse(root.measureDirty()); assertFalse(root.assignmentDirty());
        } finally { runtime.releaseDocument(); }
    }

    @Test void committedReplacementSchedulesRebindAndRetirementDropsPendingWork() {
        var runtime = new UiRuntime();
        try {
            var a = spec(A, UiNodeType.SHAPE); var b = spec(B, UiNodeType.SHAPE);
            runtime.setTree(UiNodeSpec.root(a,b));
            var old = runtime.root().children().getFirst(); var component = identity(old);
            var calls = new AtomicInteger();
            var binding = runtime.bindComponentFloat(component, VALUE, "intrinsicWidth", v -> { calls.incrementAndGet(); return v; });
            assertEquals(1, runtime.flushComponentStateBindings());
            runtime.setTree(UiNodeSpec.root(b,a));
            assertEquals(0, runtime.flushComponentStateBindings()); assertEquals(1, calls.get());
            runtime.setTree(UiNodeSpec.root(b,spec(A, UiNodeType.PANEL)));
            assertEquals(1, runtime.flushComponentStateBindings()); assertEquals(2,calls.get());
            assertEquals(10f,runtime.root().children().getLast().props().number("intrinsicWidth",-1));
            component.state(VALUE).set(20);
            runtime.setTree(UiNodeSpec.root(b));
            assertEquals(0, runtime.flushComponentStateBindings());
            assertFalse(binding.isActive()); assertEquals(2,calls.get());
        } finally { runtime.releaseDocument(); }
    }

    @Test void mutationDuringProjectionDefersRatherThanRecursingOrLosingRevision() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(spec(A, UiNodeType.SHAPE));
            var component = identity(runtime.root()); var calls = new AtomicInteger();
            runtime.bindComponentFloat(component, VALUE, "intrinsicWidth", v -> {
                if (calls.getAndIncrement() == 0) {
                    component.state(VALUE).set(30);
                    assertEquals(0,runtime.flushComponentStateBindings());
                }
                return v;
            });
            assertEquals(0,runtime.flushComponentStateBindings());
            assertEquals(1,calls.get());
            assertEquals(1f,runtime.root().props().number("intrinsicWidth",-1));
            assertEquals(1,runtime.flushComponentStateBindings());
            assertEquals(30f,runtime.root().props().number("intrinsicWidth",-1));
            assertEquals(0,runtime.flushComponentStateBindings()); assertEquals(2,calls.get());
        } finally { runtime.releaseDocument(); }
    }

    @Test void strictFailurePreservesUnvisitedWorkAndRetriesOnlyOnNewInvalidation() {
        var runtime = new UiRuntime();
        try {
            runtime.setErrorPolicy(UiErrorPolicy.THROW);
            runtime.setTree(spec(A, UiNodeType.SHAPE));
            var component = identity(runtime.root()); var calls = new AtomicInteger();
            runtime.bindComponentFloat(component, VALUE, "opacity", v -> {
                calls.incrementAndGet(); return v == 10 ? Double.NaN : v / 100.0;
            });
            runtime.bindComponentFloat(component, VALUE, "intrinsicWidth", v -> v);
            assertThrows(IllegalArgumentException.class,runtime::flushComponentStateBindings);
            assertEquals(1,runtime.flushComponentStateBindings());
            assertEquals(0,runtime.flushComponentStateBindings()); assertEquals(1,calls.get());
            component.state(VALUE).set(20);
            assertEquals(2,runtime.flushComponentStateBindings()); assertEquals(2,calls.get());
        } finally { runtime.releaseDocument(); }
    }

    @Test void duplicateAdmissionDoesNotAllocateRetainedCellsOrDisplaceWriter() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(spec(A, UiNodeType.SHAPE));
            var component = identity(runtime.root());
            var first = runtime.bindComponentFloat(component, VALUE, "opacity", v -> v / 100.0);
            for (int i = 0; i < 300; i++) {
                var rejected = UiComponentIdentity.longState(i);
                assertThrows(IllegalArgumentException.class,
                        () -> runtime.bindComponentFloat(component, rejected, "opacity", v -> v));
            }
            assertTrue(first.isActive());
            var width = runtime.bindComponentFloat(component, OTHER, "intrinsicWidth", v -> v);
            assertEquals(2, runtime.flushComponentStateBindings());
            assertEquals(.1f, runtime.root().props().number("opacity", -1));
            first.close();
            runtime.bindComponentFloat(component, OTHER, "opacity", v -> v);
            component.state(OTHER).set(1);
            assertEquals(2, runtime.flushComponentStateBindings());
            assertTrue(width.isActive());
            assertEquals(1f, runtime.root().props().number("opacity", -1));
        } finally { runtime.releaseDocument(); }
    }

    @Test void sharedNativeRootConflictsAcrossSemanticIdentitiesEvenBeforeRebind() {
        var runtime = new UiRuntime();
        try {
            String key = A + "@component:5:Inner:1:x:";
            runtime.setTree(spec(key, UiNodeType.SHAPE));
            var outer = runtime.root().componentIdentities().getFirst();
            var inner = runtime.root().componentIdentities().getLast();
            assertNotSame(outer, inner);
            var opacity = runtime.bindComponentFloat(outer, VALUE, "opacity", v -> v / 100.0);
            assertThrows(IllegalArgumentException.class,
                    () -> runtime.bindComponentFloat(inner, OTHER, "opacity", v -> v));
            var width = runtime.bindComponentFloat(inner, VALUE, "intrinsicWidth", v -> v);
            assertEquals(2, runtime.flushComponentStateBindings());
            runtime.setTree(spec(key, UiNodeType.PANEL));
            assertSame(outer, runtime.root().componentIdentities().getFirst());
            assertSame(inner, runtime.root().componentIdentities().getLast());
            assertThrows(IllegalArgumentException.class,
                    () -> runtime.bindComponentFloat(inner, OTHER, "opacity", v -> v));
            assertTrue(opacity.isActive());
            assertTrue(width.isActive());
            assertEquals(2, runtime.flushComponentStateBindings());
            opacity.close();
            var successor = runtime.bindComponentFloat(inner, OTHER, "opacity", v -> v);
            inner.state(OTHER).set(1);
            assertEquals(1, runtime.flushComponentStateBindings());
            assertEquals(1f, runtime.root().props().number("opacity", -1));
            runtime.setTree(null);
            assertFalse(successor.isActive());
            assertFalse(width.isActive());
        } finally { runtime.releaseDocument(); }
    }

    @Test void identicalInnerLocalKeysOnDifferentRootsKeepIndependentClaimsAcrossReorder() {
        var runtime = new UiRuntime();
        try {
            String innerKey = "@component:5:Inner:1:x:";
            var a = spec(A + innerKey, UiNodeType.SHAPE);
            var b = spec(B + innerKey, UiNodeType.SHAPE);
            runtime.setTree(UiNodeSpec.root(a, b));
            var left = runtime.root().children().getFirst().componentIdentities().getLast();
            var right = runtime.root().children().getLast().componentIdentities().getLast();
            var first = runtime.bindComponentFloat(left, VALUE, "intrinsicWidth", v -> v);
            var second = runtime.bindComponentFloat(right, VALUE, "intrinsicWidth", v -> v);
            right.state(VALUE).set(30);
            assertEquals(2, runtime.flushComponentStateBindings());
            runtime.setTree(UiNodeSpec.root(b, a));
            assertSame(right, runtime.root().children().getFirst().componentIdentities().getLast());
            assertSame(left, runtime.root().children().getLast().componentIdentities().getLast());
            assertEquals(0, runtime.flushComponentStateBindings());
            left.state(VALUE).set(20);
            assertEquals(1, runtime.flushComponentStateBindings());
            assertEquals(30f, runtime.root().children().getFirst().props().number("intrinsicWidth", -1));
            assertEquals(20f, runtime.root().children().getLast().props().number("intrinsicWidth", -1));
            runtime.setTree(UiNodeSpec.root(a));
            assertTrue(first.isActive());
            assertFalse(second.isActive());
        } finally { runtime.releaseDocument(); }
    }

    @Test void explicitCloseBeforeDrainRemovesWorkAndRegistration() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(spec(A, UiNodeType.SHAPE));
            var component = identity(runtime.root()); var calls = new AtomicInteger();
            var binding = runtime.bindComponentFloat(component, VALUE, "opacity", v -> { calls.incrementAndGet(); return v; });
            binding.close();
            component.state(VALUE).set(20);
            assertEquals(0,runtime.flushComponentStateBindings()); assertEquals(0,calls.get());
            runtime.bindComponentFloat(component, VALUE, "opacity", v -> v / 100.0);
            assertEquals(1,runtime.flushComponentStateBindings());
        } finally { runtime.releaseDocument(); }
    }
}
