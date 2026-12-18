/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.reconcile;

import combatant.client.render.engine.renderer.ui.runtime.core.UiComponentIdentity;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import combatant.client.runtime.OwnerScope;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class UiComponentEffectLifecycleTest {
    private static final String A = "@component:4:Test:1:a:";
    private static final String B = "@component:4:Test:1:b:";
    private static final UiComponentIdentity.StateKey<UiComponentIdentity.EffectCell> EFFECT =
            UiComponentIdentity.effectState();

    private static UiNodeSpec component(String key) {
        return UiNodeSpec.node(key, UiNodeType.ROW, UiStyle.DEFAULT);
    }

    private static UiComponentIdentity identity(UiNode node) {
        return node.componentIdentities().getFirst();
    }

    @Test void keyedInstancesOwnIndependentEffectsAndReplaceOnlyChangedDependency() {
        var runtime = new UiRuntime();
        try {
            var a = component(A);
            var b = component(B);
            runtime.setTree(UiNodeSpec.root(a, b));
            var first = identity(runtime.root().children().getFirst());
            var second = identity(runtime.root().children().getLast());
            var effect = first.state(EFFECT);
            var other = second.state(EFFECT);
            var order = new ArrayList<String>();
            var stale = new AtomicReference<OwnerScope>();
            assertTrue(effect.update(0, scope -> {
                stale.set(scope);
                scope.own(() -> {
                    assertFalse(scope.isActive());
                    order.add("a0");
                });
            }));
            assertTrue(other.update(0, scope -> scope.own(() -> order.add("b0"))));
            assertFalse(effect.update(0, scope -> fail("unchanged effect restarted")));
            runtime.setTree(UiNodeSpec.root(b, a));
            assertSame(first, identity(runtime.root().children().getLast()));
            assertSame(effect, first.state(EFFECT));
            assertTrue(stale.get().isActive());
            assertTrue(effect.update(1, scope -> {
                assertFalse(stale.get().isActive());
                assertEquals(List.of("a0"), order);
                scope.own(() -> order.add("a1"));
            }));
            assertTrue(effect.clear());
            assertFalse(effect.clear());
            assertTrue(effect.update(1, scope -> scope.own(() -> order.add("a2"))));
            runtime.releaseDocument();
            assertEquals(4, order.size());
            assertEquals(List.of("a0", "a1"), order.subList(0, 2));
            assertTrue(order.containsAll(List.of("a2", "b0")));
            assertThrows(IllegalStateException.class, () -> effect.update(2, scope -> fail()));
        } finally { runtime.releaseDocument(); }
    }

    @Test void failedSetupClosesPartialResourcesAndCanRetrySameRevision() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(component(A));
            var effect = identity(runtime.root()).state(EFFECT);
            var closes = new AtomicInteger();
            var failure = new IllegalArgumentException("setup failed");
            var thrown = assertThrows(IllegalArgumentException.class, () -> effect.update(3, scope -> {
                scope.own(closes::incrementAndGet);
                scope.own(() -> { throw new IllegalStateException("cleanup failed"); });
                throw failure;
            }));
            assertSame(failure, thrown);
            assertEquals(1, thrown.getSuppressed().length);
            assertEquals(1, closes.get());
            assertTrue(effect.update(3, scope -> scope.own(closes::incrementAndGet)));
            assertFalse(effect.update(3, scope -> fail()));
            assertTrue(effect.clear());
            assertEquals(2, closes.get());
        } finally { runtime.releaseDocument(); }
    }

    @Test void cleanupFailureLeavesNoOldActivationAndDoesNotInstallNewEffect() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(component(A));
            var effect = identity(runtime.root()).state(EFFECT);
            var old = new AtomicReference<OwnerScope>();
            var closes = new AtomicInteger();
            effect.update(0, scope -> {
                old.set(scope);
                scope.own(closes::incrementAndGet);
                scope.own(() -> { throw new IllegalStateException("cleanup failed"); });
            });
            assertThrows(IllegalStateException.class, () -> effect.update(1, scope -> fail("replacement ran")));
            assertFalse(old.get().isActive());
            assertEquals(1, closes.get());
            assertTrue(effect.update(1, scope -> scope.own(closes::incrementAndGet)));
            runtime.releaseDocument();
            assertEquals(2, closes.get());
        } finally { runtime.releaseDocument(); }
    }

    @Test void reentrantChangeIsRejectedAndRetirementDuringSetupClosesTheNewScope() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(component(A));
            var effect = identity(runtime.root()).state(EFFECT);
            var closes = new AtomicInteger();
            assertTrue(effect.update(0, scope -> {
                assertThrows(IllegalStateException.class, effect::clear);
                assertThrows(IllegalStateException.class, () -> effect.update(1, nested -> fail()));
                scope.own(closes::incrementAndGet);
            }));
            assertThrows(IllegalStateException.class, () -> effect.update(1, scope -> {
                scope.own(closes::incrementAndGet);
                runtime.releaseDocument();
                assertFalse(scope.isActive());
            }));
            assertNull(runtime.root());
            assertEquals(2, closes.get());
        } finally { runtime.releaseDocument(); }
    }

    @Test void trackedEffectsCoalesceStoredWritesAndShareOwnerQueueAcrossReorder() {
        var runtime = new UiRuntime();
        try {
            var a = component(A);
            var b = component(B);
            runtime.setTree(UiNodeSpec.root(a, b));
            var owner = identity(runtime.root().children().getFirst());
            var countKey = UiComponentIdentity.intState(0);
            var flagKey = UiComponentIdentity.booleanState(false);
            var otherKey = UiComponentIdentity.effectState();
            var count = owner.state(countKey);
            var flag = owner.state(flagKey);
            var observed = new ArrayList<Integer>();
            var closes = new AtomicInteger();
            var otherRuns = new AtomicInteger();
            var effect = runtime.bindComponentEffect(owner, EFFECT, List.of(countKey), scope -> {
                observed.add(count.get());
                scope.own(closes::incrementAndGet);
            });
            var other = runtime.bindComponentEffect(owner, otherKey, List.of(flagKey), scope -> otherRuns.incrementAndGet());
            assertTrue(observed.isEmpty());
            assertThrows(IllegalStateException.class, () -> effect.update(1, scope -> fail()));
            assertThrows(IllegalStateException.class, () -> runtime.bindComponentEffect(owner, EFFECT,
                    List.of(countKey), scope -> fail()));
            count.set(1);
            count.set(2);
            runtime.layout(null, 0, 0, 100, 100);
            assertEquals(List.of(2), observed);
            assertEquals(1, otherRuns.get());
            runtime.setTree(UiNodeSpec.root(b, a));
            assertSame(owner, identity(runtime.root().children().getLast()));
            count.set(2);
            runtime.layout(null, 0, 0, 100, 100);
            assertEquals(List.of(2), observed);
            assertEquals(1, otherRuns.get());
            count.set(3);
            count.set(4);
            runtime.layout(null, 0, 0, 100, 100);
            assertEquals(List.of(2, 4), observed);
            assertEquals(1, closes.get());
            assertTrue(effect.clear());
            assertEquals(2, closes.get());
            count.set(5);
            flag.set(true);
            runtime.layout(null, 0, 0, 100, 100);
            assertEquals(List.of(2, 4), observed);
            assertEquals(2, otherRuns.get());
            assertTrue(other.clear());
            runtime.bindComponentEffect(owner, EFFECT, List.of(countKey), scope -> fail("retired queued effect"));
            runtime.setTree(component(B));
            runtime.layout(null, 0, 0, 100, 100);
            assertEquals(2, closes.get());
        } finally { runtime.releaseDocument(); }
    }

    @Test void trackedEffectRejectsInvalidDependenciesAndDefersWritesFromSetup() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(component(A));
            var owner = identity(runtime.root());
            var key = UiComponentIdentity.longState(0);
            var count = owner.state(key);
            assertThrows(IllegalArgumentException.class, () -> runtime.bindComponentEffect(owner, EFFECT,
                    List.of(key, key), scope -> fail()));
            assertThrows(IllegalArgumentException.class, () -> runtime.bindComponentEffect(owner, EFFECT,
                    List.of(UiComponentIdentity.layoutWidthState()), scope -> fail()));
            var host = UiComponentIdentity.derivedLongState(key, value -> value + 1);
            assertThrows(IllegalArgumentException.class, () -> runtime.bindComponentEffect(owner, EFFECT,
                    List.of(host), scope -> fail()));
            var observed = new ArrayList<Long>();
            var closes = new AtomicInteger();
            runtime.bindComponentEffect(owner, EFFECT, List.of(key), scope -> {
                long value = count.get();
                observed.add(value);
                scope.own(closes::incrementAndGet);
                if (value == 0) count.set(1);
            });
            runtime.layout(null, 0, 0, 100, 100);
            assertEquals(List.of(0L), observed);
            runtime.layout(null, 0, 0, 100, 100);
            assertEquals(List.of(0L, 1L), observed);
            assertEquals(1, closes.get());
            runtime.layout(null, 0, 0, 100, 100);
            assertEquals(List.of(0L, 1L), observed);
            runtime.releaseDocument();
            assertEquals(2, closes.get());
        } finally { runtime.releaseDocument(); }
    }

    @Test void typedSelectionsPreservePrimitiveValuesAndReindexEqualBranches() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(component(A));
            var owner = identity(runtime.root());
            var flag = UiComponentIdentity.booleanState(false);
            var intA = UiComponentIdentity.intState(Integer.MIN_VALUE);
            var intB = UiComponentIdentity.intState(Integer.MIN_VALUE);
            var longA = UiComponentIdentity.longState(9007199254740993L);
            var longB = UiComponentIdentity.longState(9007199254740993L);
            var floatA = UiComponentIdentity.floatState(-0.0f);
            var floatB = UiComponentIdentity.floatState(-0.0f);
            var boolA = UiComponentIdentity.booleanState(true);
            var boolB = UiComponentIdentity.booleanState(true);
            var i = UiComponentIdentity.selectIntState(flag, intA, intB);
            var l = UiComponentIdentity.selectLongState(flag, longA, longB);
            var f = UiComponentIdentity.selectFloatState(flag, floatA, floatB);
            var b = UiComponentIdentity.selectBooleanState(flag, boolA, boolB);
            var observed = new ArrayList<List<Object>>();
            runtime.bindComponentEffect(owner, EFFECT, List.of(i, l, f, b), scope -> observed.add(List.of(
                    owner.state(i).get(), owner.state(l).get(),
                    Float.floatToRawIntBits(owner.state(f).get()), owner.state(b).get())));
            runtime.layout(null, 0, 0, 100, 100);
            assertEquals(List.of(List.of(Integer.MIN_VALUE, 9007199254740993L, 0x80000000, true)), observed);
            long ir = owner.state(i).revision(), lr = owner.state(l).revision();
            long fr = owner.state(f).revision(), br = owner.state(b).revision();
            owner.state(flag).set(true);
            runtime.layout(null, 0, 0, 100, 100);
            assertEquals(1, observed.size());
            assertEquals(ir, owner.state(i).revision());
            assertEquals(lr, owner.state(l).revision());
            assertEquals(fr, owner.state(f).revision());
            assertEquals(br, owner.state(b).revision());
            owner.state(intB).set(1);
            owner.state(longB).set(2);
            owner.state(floatB).set(3f);
            owner.state(boolB).set(false);
            runtime.layout(null, 0, 0, 100, 100);
            assertEquals(1, observed.size());
            owner.state(intA).set(Integer.MAX_VALUE);
            owner.state(longA).set(Long.MAX_VALUE);
            owner.state(floatA).set(0.0f);
            owner.state(boolA).set(false);
            runtime.layout(null, 0, 0, 100, 100);
            assertEquals(List.of(Integer.MAX_VALUE, Long.MAX_VALUE, 0, false), observed.getLast());
            assertEquals(2, observed.size());
            owner.state(floatA).set(Float.intBitsToFloat(0x7fc01234));
            runtime.layout(null, 0, 0, 100, 100);
            assertEquals(0x7fc01234, observed.getLast().get(2));
            assertEquals(3, observed.size());
            owner.state(floatA).set(Float.intBitsToFloat(0x7fc01234));
            runtime.layout(null, 0, 0, 100, 100);
            assertEquals(3, observed.size());
        } finally { runtime.releaseDocument(); }
    }

    @Test void typedSelectionNestsWithoutEvaluatingInactiveHostBranch() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(component(A));
            var owner = identity(runtime.root());
            var outer = UiComponentIdentity.booleanState(false);
            var inner = UiComponentIdentity.booleanState(false);
            var exact = UiComponentIdentity.longState(Long.MAX_VALUE);
            var other = UiComponentIdentity.longState(Long.MIN_VALUE);
            var host = UiComponentIdentity.derivedLongState(exact, value -> {
                throw new IllegalArgumentException("inactive operator executed");
            });
            var nested = UiComponentIdentity.selectLongState(inner, host, exact);
            var selected = UiComponentIdentity.selectLongState(outer, nested, other);
            assertEquals(Long.MIN_VALUE, owner.state(selected).get());
            owner.state(outer).set(true);
            assertEquals(Long.MAX_VALUE, owner.state(selected).get());
            // Host traits are conservative across every branch; effect admission remains pure.
            assertThrows(IllegalArgumentException.class, () -> runtime.bindComponentEffect(owner, EFFECT,
                    List.of(selected), scope -> fail()));
            owner.state(inner).set(true);
            assertThrows(IllegalArgumentException.class, () -> owner.state(selected).get());
            owner.state(inner).set(false);
            assertEquals(Long.MAX_VALUE, owner.state(selected).get());
        } finally { runtime.releaseDocument(); }
    }

    @Test void computedEffectReindexesEqualSelectionAndIgnoresInactiveBranch() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(component(A));
            var owner = identity(runtime.root());
            var flag = UiComponentIdentity.booleanState(false);
            var left = UiComponentIdentity.doubleState(2);
            var right = UiComponentIdentity.doubleState(2);
            var selected = UiComponentIdentity.selectDoubleState(flag, left, right);
            var observed = new ArrayList<Double>();
            var closes = new AtomicInteger();
            runtime.bindComponentEffect(owner, EFFECT, List.of(selected), scope -> {
                observed.add(owner.state(selected).get());
                scope.own(closes::incrementAndGet);
            });
            runtime.layout(null, 0, 0, 100, 100);
            assertEquals(List.of(2d), observed);
            owner.state(flag).set(true); // Equal output, but changes the active dependency route.
            runtime.layout(null, 0, 0, 100, 100);
            assertEquals(List.of(2d), observed);
            assertEquals(0, closes.get());
            owner.state(right).set(9);
            runtime.layout(null, 0, 0, 100, 100);
            assertEquals(List.of(2d), observed);
            owner.state(left).set(4);
            runtime.layout(null, 0, 0, 100, 100);
            assertEquals(List.of(2d, 4d), observed);
            assertEquals(1, closes.get());
            runtime.releaseDocument();
            assertEquals(2, closes.get());
        } finally { runtime.releaseDocument(); }
    }

    @Test void invalidSelectedProgramPreservesEffectAndRecoversOnNewBranchInput() {
        var runtime = new UiRuntime();
        runtime.setErrorPolicy(combatant.client.render.engine.renderer.ui.runtime.error.UiErrorPolicy.THROW);
        try {
            runtime.setTree(component(A));
            var owner = identity(runtime.root());
            var flag = UiComponentIdentity.booleanState(false);
            var denominator = UiComponentIdentity.doubleState(0);
            var fallback = UiComponentIdentity.doubleState(2);
            var program = combatant.client.render.engine.renderer.ui.runtime.core.UiScalarExpression.compile(1,
                    combatant.client.render.engine.renderer.ui.runtime.core.UiScalarExpression.Instruction.constant(8),
                    combatant.client.render.engine.renderer.ui.runtime.core.UiScalarExpression.Instruction.input(0),
                    combatant.client.render.engine.renderer.ui.runtime.core.UiScalarExpression.Instruction.binary(
                            combatant.client.render.engine.renderer.ui.runtime.core.UiScalarExpression.DIVIDE, 0, 1));
            var quotient = UiComponentIdentity.scalarExpressionState(program, List.of(denominator));
            var selected = UiComponentIdentity.selectDoubleState(flag, quotient, fallback);
            var observed = new ArrayList<Double>();
            var active = new AtomicReference<OwnerScope>();
            var closes = new AtomicInteger();
            runtime.bindComponentEffect(owner, EFFECT, List.of(selected), scope -> {
                observed.add(owner.state(selected).get());
                active.set(scope);
                scope.own(closes::incrementAndGet);
            });
            runtime.layout(null, 0, 0, 100, 100);
            var previous = active.get();
            owner.state(flag).set(true);
            assertThrows(IllegalArgumentException.class, () -> runtime.layout(null, 0, 0, 100, 100));
            assertTrue(previous.isActive());
            assertEquals(0, closes.get());
            assertEquals(List.of(2d), observed);
            // No selector change: recovery depends on the route installed before the failure.
            owner.state(denominator).set(2);
            runtime.layout(null, 0, 0, 100, 100);
            assertEquals(List.of(2d, 4d), observed);
            assertFalse(previous.isActive());
            assertEquals(1, closes.get());
        } finally { runtime.releaseDocument(); }
    }

    @Test void trackedEffectAndScalarWriterKeepIndependentQueueMembership() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(UiNodeSpec.fromDetachedSnapshot(A, UiNodeType.SHAPE,
                    combatant.client.render.engine.renderer.ui.runtime.core.UiProps.fromDetachedSnapshot(
                            java.util.Map.of("runtimeOpacity", 1f)), UiStyle.DEFAULT, "", null,
                    java.util.Map.of(), java.util.Map.of(), List.of()));
            var owner = identity(runtime.root());
            var key = UiComponentIdentity.doubleState(.2);
            var value = owner.state(key);
            var runs = new AtomicInteger();
            var firstWriter = runtime.bindComponentScalar(owner, key,
                    combatant.client.render.engine.renderer.ui.runtime.core.UiScalarProperty.RUNTIME_OPACITY);
            var effect = runtime.bindComponentEffect(owner, EFFECT, List.of(key), scope -> runs.incrementAndGet());
            runtime.layout(null, 0, 0, 100, 100);
            assertEquals(1, runs.get());
            assertEquals(.2f, runtime.root().props().number("runtimeOpacity", -1));
            firstWriter.close();
            value.set(.4);
            runtime.layout(null, 0, 0, 100, 100);
            assertEquals(2, runs.get());
            var nextWriter = runtime.bindComponentScalar(owner, key,
                    combatant.client.render.engine.renderer.ui.runtime.core.UiScalarProperty.RUNTIME_OPACITY);
            effect.clear();
            value.set(.6);
            runtime.layout(null, 0, 0, 100, 100);
            assertEquals(2, runs.get());
            assertEquals(.6f, runtime.root().props().number("runtimeOpacity", -1));
            assertTrue(nextWriter.isActive());
        } finally { runtime.releaseDocument(); }
    }

    @Test void failedTrackedSetupClosesResourcesAndPreservesUnvisitedWork() {
        var runtime = new UiRuntime();
        runtime.setErrorPolicy(combatant.client.render.engine.renderer.ui.runtime.error.UiErrorPolicy.THROW);
        try {
            runtime.setTree(component(A));
            var owner = identity(runtime.root());
            var key = UiComponentIdentity.intState(0);
            var count = owner.state(key);
            var failed = new AtomicInteger();
            var closed = new AtomicInteger();
            var other = new AtomicInteger();
            runtime.bindComponentEffect(owner, EFFECT, List.of(key), scope -> {
                scope.own(closed::incrementAndGet);
                if (failed.incrementAndGet() == 1) throw new IllegalArgumentException("tracked setup failed");
            });
            runtime.bindComponentEffect(owner, UiComponentIdentity.effectState(), List.of(), scope -> other.incrementAndGet());
            assertThrows(IllegalArgumentException.class, () -> runtime.layout(null, 0, 0, 100, 100));
            assertEquals(1, closed.get());
            assertEquals(0, other.get());
            runtime.layout(null, 0, 0, 100, 100);
            assertEquals(1, failed.get());
            assertEquals(1, other.get());
            count.set(1);
            runtime.layout(null, 0, 0, 100, 100);
            assertEquals(2, failed.get());
            runtime.releaseDocument();
            assertEquals(2, closed.get());
        } finally { runtime.releaseDocument(); }
    }

    @Test void abortedReconciliationDoesNotDisposeExistingEffect() {
        var reconciler = new UiReconciler();
        var root = reconciler.reconcile(null, component(A));
        var effect = identity(root).state(EFFECT);
        var closes = new AtomicInteger();
        effect.update(5, scope -> scope.own(closes::incrementAndGet));
        try (var tx = reconciler.begin(root, component(B))) {
            var candidate = identity(tx.root());
            assertThrows(IllegalStateException.class, () -> candidate.state(EFFECT));
        }
        assertEquals(0, closes.get());
        assertFalse(effect.update(5, scope -> fail()));
        reconciler.reconcile(root, null);
        assertEquals(1, closes.get());
    }
}
