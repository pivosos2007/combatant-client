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
