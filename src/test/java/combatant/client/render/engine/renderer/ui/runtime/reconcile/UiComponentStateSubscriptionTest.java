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

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class UiComponentStateSubscriptionTest {
    private static final String A = "@component:4:Test:1:a:";
    private static final String B = "@component:4:Test:1:b:";
    private static final UiComponentIdentity.StateKey<UiComponentIdentity.LongCell> VALUE =
            UiComponentIdentity.longState(2);
    private static final UiComponentIdentity.StateKey<UiComponentIdentity.BooleanCell> OTHER =
            UiComponentIdentity.booleanState(false);

    private static UiNodeSpec component(String key) {
        return UiNodeSpec.node(key, UiNodeType.ROW, UiStyle.DEFAULT);
    }

    private static UiComponentIdentity identity(UiNode node) {
        return node.componentIdentities().getFirst();
    }

    @Test void independentReceiptsCoalesceAndRejectStaleAcknowledgement() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(component(A));
            var instance = identity(runtime.root());
            var cell = instance.state(VALUE);
            var a = cell.subscribe(instance.owner());
            var b = cell.subscribe(instance.owner());
            assertTrue(a.hasChanges());
            assertTrue(b.hasChanges());
            assertTrue(a.acknowledge(a.revision()));
            assertFalse(a.hasChanges());
            assertTrue(b.hasChanges());
            assertTrue(b.acknowledge(b.revision()));
            assertFalse(cell.set(2));
            assertFalse(a.hasChanges());
            instance.state(OTHER).set(true);
            assertFalse(a.hasChanges());
            cell.set(3);
            long observed = a.revision();
            cell.set(4);
            cell.set(5);
            assertFalse(a.acknowledge(observed));
            assertTrue(a.hasChanges());
            assertTrue(a.acknowledge(a.revision()));
            assertEquals(5L, cell.get());
            assertFalse(a.hasChanges());
            assertTrue(b.hasChanges());
        } finally { runtime.releaseDocument(); }
    }

    @Test void derivedSubscriptionRefreshesOnlyOnObservationAndSuppressesEqualOutput() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(component(A));
            var instance = identity(runtime.root());
            var source = instance.state(VALUE);
            var calls = new AtomicInteger();
            var parity = UiComponentIdentity.derivedLongState(VALUE, v -> {
                calls.incrementAndGet();
                return v & 1;
            });
            var result = instance.state(parity);
            var receipt = result.subscribe(instance.owner());
            assertEquals(0, calls.get());
            assertTrue(receipt.acknowledge(receipt.revision()));
            assertEquals(1, calls.get());
            source.set(4);
            assertEquals(1, calls.get());
            assertFalse(receipt.hasChanges());
            assertEquals(2, calls.get());
            instance.state(OTHER).set(true);
            assertFalse(receipt.hasChanges());
            assertEquals(2, calls.get());
            source.set(5);
            assertTrue(receipt.hasChanges());
            assertEquals(1L, result.get());
            assertTrue(receipt.acknowledge(receipt.revision()));
            assertFalse(receipt.hasChanges());
            assertEquals(3, calls.get());
        } finally { runtime.releaseDocument(); }
    }

    @Test void receiptSurvivesKeyedReorderButEitherLifetimeRetiresIt() {
        var runtime = new UiRuntime();
        try {
            var a = component(A);
            var b = component(B);
            runtime.setTree(UiNodeSpec.root(a,b));
            var left = identity(runtime.root().children().getFirst());
            var right = identity(runtime.root().children().getLast());
            var source = left.state(VALUE);
            var receipt = source.subscribe(right.owner());
            assertTrue(receipt.acknowledge(receipt.revision()));
            runtime.setTree(UiNodeSpec.root(b,a));
            assertSame(left, identity(runtime.root().children().getLast()));
            assertTrue(receipt.isActive());
            source.set(10);
            assertTrue(receipt.hasChanges());
            runtime.setTree(UiNodeSpec.root(a));
            assertFalse(receipt.isActive());
            assertFalse(receipt.hasChanges());
            assertThrows(IllegalStateException.class,receipt::revision);
            receipt.close();
            var external = new OwnerScope(getClass(), OwnerScope.Lifetime.DOCUMENT, () -> true);
            try {
                var second = source.subscribe(external);
                runtime.setTree(UiNodeSpec.root());
                assertFalse(second.isActive());
                assertThrows(IllegalStateException.class,() -> second.acknowledge(0));
                second.close();
            } finally { external.close(); }
        } finally { runtime.releaseDocument(); }
    }

    @Test void consumerEffectFailureAndMutationDuringWorkDoNotLosePendingReceipt() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(component(A));
            var instance = identity(runtime.root());
            var source = instance.state(VALUE);
            var receipt = source.subscribe(instance.owner());
            var effect = instance.state(UiComponentIdentity.effectState());
            var installed = new AtomicInteger();
            long initial = receipt.revision();
            assertThrows(IllegalStateException.class, () -> effect.update(initial, scope -> {
                throw new IllegalStateException("setup failed");
            }));
            assertTrue(receipt.hasChanges());
            assertTrue(effect.update(initial, scope -> {
                installed.incrementAndGet();
                source.set(3);
            }));
            assertFalse(receipt.acknowledge(initial));
            assertTrue(receipt.hasChanges());
            long next = receipt.revision();
            assertTrue(effect.update(next, scope -> installed.incrementAndGet()));
            assertTrue(receipt.acknowledge(next));
            assertFalse(receipt.hasChanges());
            assertEquals(2,installed.get());
        } finally { runtime.releaseDocument(); }
    }

    @Test void boundedAdmissionCloseAndThreadAffinity() throws InterruptedException {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(component(A));
            var instance = identity(runtime.root());
            var cell = instance.state(VALUE);
            var scope = new OwnerScope(getClass(), OwnerScope.Lifetime.DOCUMENT, () -> true);
            try {
                var first = cell.subscribe(scope);
                for (int i=1;i<256;i++) cell.subscribe(scope);
                assertThrows(IllegalStateException.class,() -> instance.state(OTHER).subscribe(scope));
                var error = new AtomicReference<Throwable>();
                var thread = new Thread(() -> {
                    try {
                        assertThrows(IllegalStateException.class,first::hasChanges);
                        assertThrows(IllegalStateException.class,first::close);
                    } catch (Throwable ex) { error.set(ex); }
                });
                thread.start();
                thread.join();
                assertNull(error.get());
                first.close();
                first.close();
                assertTrue(instance.state(OTHER).subscribe(scope).isActive());
                assertThrows(IllegalArgumentException.class,
                        () -> instance.state(UiComponentIdentity.effectState()).subscribe(scope));
            } finally { scope.close(); }
            var fresh = cell.subscribe(instance.owner());
            assertTrue(fresh.isActive());
        } finally { runtime.releaseDocument(); }
    }
}
