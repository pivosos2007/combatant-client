/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.reconcile;

import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetKind;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRef;
import combatant.client.render.engine.renderer.ui.runtime.core.UiComponentIdentity;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiLifecycle;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class UiComponentLifecycleTest {
    private static final String OUTER = "@component:5:Outer:1:a:";
    private static final String INNER = "@component:5:Inner:1:b:";
    private static final String OTHER = "@component:5:Other:1:b:";
    private static final UiComponentIdentity.StateKey<UiComponentIdentity.LongCell> LONG = UiComponentIdentity.longState(7L);
    private static final UiComponentIdentity.StateKey<UiComponentIdentity.DoubleCell> DOUBLE = UiComponentIdentity.doubleState(0.0);
    private static final UiComponentIdentity.StateKey<UiComponentIdentity.BooleanCell> BOOLEAN = UiComponentIdentity.booleanState(false);
    private static final UiComponentIdentity.StateKey<UiComponentIdentity.ReferenceCell<String>> TEXT =
            UiComponentIdentity.referenceState(String.class, "initial");

    private static UiNodeSpec node(String key, UiNodeType type, UiNodeSpec... children) {
        return UiNodeSpec.node(key, type, UiStyle.DEFAULT, children);
    }

    private static UiComponentIdentity component(UiNode node, int index) {
        return node.componentIdentities().get(index);
    }

    @Test void newInstanceIsPublishedOnlyAtCommitAndBeforeMountCallback() {
        var r = new UiReconciler();
        var mounts = new AtomicInteger();
        var context = new UiReconcileContext(new UiLifecycle() {
            @Override public void onMount(UiNode node) {
                var c = component(node, 0);
                assertTrue(c.isMounted());
                assertEquals(7L, c.state(LONG).get());
                mounts.incrementAndGet();
            }
        });
        try (var tx = r.begin(null, node(OUTER, UiNodeType.ROW), context)) {
            var c = component(tx.root(), 0);
            assertFalse(c.isMounted());
            assertThrows(IllegalStateException.class, c::owner);
            assertThrows(IllegalStateException.class, () -> c.state(LONG));
            tx.commit();
            assertTrue(c.isMounted());
            assertEquals(1, mounts.get());
        }
    }

    @Test void typedCellsAreIndependentAndSuppressUnchangedWrites() {
        var r = new UiReconciler();
        var root = r.reconcile(null, UiNodeSpec.root(node(OUTER, UiNodeType.ROW), node(OTHER, UiNodeType.ROW)));
        var a = component(root.children().get(0), 0);
        var b = component(root.children().get(1), 0);
        var cell = a.state(LONG);
        assertSame(cell, a.state(LONG));
        assertNotSame(cell, b.state(LONG));
        assertFalse(cell.set(7));
        assertEquals(0L, a.revision());
        assertTrue(cell.set(Long.MAX_VALUE));
        assertEquals(Long.MAX_VALUE, cell.get());
        assertEquals(7L, b.state(LONG).get());
        var d = a.state(DOUBLE);
        assertTrue(d.set(-0.0));
        assertFalse(d.set(-0.0));
        assertEquals(Double.doubleToRawLongBits(-0.0), Double.doubleToRawLongBits(d.get()));
        double nan = Double.longBitsToDouble(0x7ff8000000000001L);
        assertTrue(d.set(nan));
        assertFalse(d.set(nan));
        assertTrue(a.state(BOOLEAN).set(true));
        assertFalse(a.state(BOOLEAN).set(true));
        assertTrue(a.state(TEXT).set("changed"));
        assertEquals("initial", b.state(TEXT).get());
        assertEquals(5L, a.revision());
        assertEquals(0L, b.revision());
        r.reconcile(root, null);
    }

    @Test void replacementPreservesOnlyCompatibleOwnersAndCells() {
        var r = new UiReconciler();
        var old = r.reconcile(null, node(OUTER + INNER, UiNodeType.ROW));
        var outer = component(old, 0);
        var inner = component(old, 1);
        var outerOwner = outer.owner();
        var innerOwner = inner.owner();
        var closes = new ArrayList<String>();
        outerOwner.own(() -> closes.add("outer"));
        innerOwner.own(() -> closes.add("inner"));
        var state = outer.state(LONG);
        state.set(42L);
        var next = r.reconcile(old, node(OUTER + OTHER, UiNodeType.COLUMN));
        assertSame(outer, component(next, 0));
        assertSame(outerOwner, component(next, 0).owner());
        assertSame(state, component(next, 0).state(LONG));
        assertEquals(42L, state.get());
        assertTrue(outerOwner.isActive());
        assertTrue(innerOwner.isClosed());
        assertFalse(inner.isMounted());
        assertEquals(List.of("inner"), closes);
        assertThrows(IllegalStateException.class, inner::owner);
        assertEquals(7L, component(next, 1).state(LONG).get());
        r.reconcile(next, null);
        assertEquals(List.of("inner", "outer"), closes);
        assertThrows(IllegalStateException.class, () -> state.set(9L));
    }

    @Test void rollbackPreservesExistingScopeAndDiscardsNewSuffix() {
        var r = new UiReconciler();
        var old = r.reconcile(null, node(OUTER + INNER, UiNodeType.ROW));
        var outer = component(old, 0);
        var inner = component(old, 1);
        var innerOwner = inner.owner();
        var closed = new AtomicInteger();
        innerOwner.own(closed::incrementAndGet);
        var state = inner.state(LONG);
        state.set(9);
        UiComponentIdentity candidate;
        try (var tx = r.begin(old, node(OUTER + OTHER, UiNodeType.COLUMN))) {
            assertSame(outer, component(tx.root(), 0));
            candidate = component(tx.root(), 1);
            assertFalse(candidate.isMounted());
            assertThrows(IllegalStateException.class, candidate::owner);
        }
        assertTrue(inner.isMounted());
        assertTrue(innerOwner.isActive());
        assertEquals(9L, state.get());
        assertEquals(0, closed.get());
        assertThrows(IllegalStateException.class, () -> candidate.state(LONG));
        r.reconcile(old, null);
        assertEquals(1, closed.get());
    }

    @Test void allRemovedScopesAreInactiveBeforeChildFirstCleanup() {
        var r = new UiReconciler();
        var root = r.reconcile(null, node(OUTER + INNER, UiNodeType.COLUMN, node(OTHER, UiNodeType.ROW)));
        var outer = component(root, 0);
        var inner = component(root, 1);
        var child = component(root.children().get(0), 0);
        var order = new ArrayList<String>();
        var outerScope = outer.owner();
        var innerScope = inner.owner();
        var childScope = child.owner();
        outerScope.own(() -> order.add("outer"));
        innerScope.own(() -> order.add("inner"));
        childScope.own(() -> {
            assertFalse(outerScope.isActive());
            assertFalse(innerScope.isActive());
            assertFalse(childScope.isActive());
            order.add("child");
        });
        var removed = r.reconcile(root, null);
        assertNull(removed);
        assertEquals(List.of("child", "inner", "outer"), order);
        assertTrue(outerScope.isClosed());
        assertTrue(innerScope.isClosed());
        assertTrue(childScope.isClosed());
        r.reconcile(removed, null);
        assertEquals(3, order.size());
    }

    @Test void recoverableDisposalFailureDoesNotStrandOtherComponents() {
        var r = new UiReconciler();
        var root = r.reconcile(null, node(OUTER + INNER, UiNodeType.ROW));
        var outer = component(root, 0).owner();
        var inner = component(root, 1).owner();
        var cleanup = new AtomicInteger();
        outer.own(cleanup::incrementAndGet);
        inner.own(() -> { throw new IllegalStateException("expected cleanup failure"); });
        assertNull(r.reconcile(root, null));
        assertEquals(1, cleanup.get());
        assertTrue(inner.isClosed());
        assertTrue(outer.isClosed());
        var next = r.reconcile(null, node(OUTER, UiNodeType.ROW));
        assertTrue(component(next, 0).isMounted());
        r.reconcile(next, null);
    }

    @Test void keyedReorderPreservesStateAndScope() {
        var r = new UiReconciler();
        var a = node(OUTER, UiNodeType.ROW);
        var b = node(OTHER, UiNodeType.ROW);
        var root = r.reconcile(null, UiNodeSpec.root(a,b));
        var instance = component(root.children().get(0), 0);
        var owner = instance.owner();
        instance.state(BOOLEAN).set(true);
        root = r.reconcile(root, UiNodeSpec.root(b,a));
        assertSame(instance, component(root.children().get(1), 0));
        assertSame(owner, instance.owner());
        assertTrue(instance.state(BOOLEAN).get());
        r.reconcile(root, null);
    }

    @Test void retiredHandlesCannotMutateRemountedComponent() {
        var r = new UiReconciler();
        var old = r.reconcile(null, node(OUTER, UiNodeType.ROW));
        var c = component(old, 0);
        var stale = c.state(TEXT);
        stale.set("old");
        r.reconcile(old, null);
        var next = r.reconcile(null, node(OUTER, UiNodeType.ROW));
        assertNotEquals(c.instanceId(), component(next, 0).instanceId());
        assertThrows(IllegalStateException.class, () -> stale.set("late"));
        assertThrows(IllegalStateException.class, stale::get);
        assertEquals("initial", component(next, 0).state(TEXT).get());
        r.reconcile(next, null);
    }

    @Test void stateAndScopeAreThreadAffine() throws InterruptedException {
        var r = new UiReconciler();
        var root = r.reconcile(null, node(OUTER, UiNodeType.ROW));
        var instance = component(root, 0);
        var cell = instance.state(LONG);
        var result = new AtomicReference<Throwable>();
        var t = new Thread(() -> {
            try {
                assertThrows(IllegalStateException.class, instance::owner);
                assertThrows(IllegalStateException.class, () -> cell.set(10L));
                assertThrows(IllegalStateException.class, cell::get);
            } catch (Throwable failure) { result.set(failure); }
        });
        t.start();
        t.join();
        assertNull(result.get());
        assertEquals(7L, cell.get());
        r.reconcile(root, null);
    }

    @Test void stateCapacityIsBoundedPerInstance() {
        var r = new UiReconciler();
        var root = r.reconcile(null, node(OUTER, UiNodeType.ROW));
        var instance = component(root, 0);
        for (int i = 0; i < 256; i++) instance.state(UiComponentIdentity.longState(i));
        assertThrows(IllegalStateException.class, () -> instance.state(LONG));
        r.reconcile(root, null);
    }

    @Test void standaloneNodeAdoptionPublishesOnlyOnCommit() {
        var r = new UiReconciler();
        var spec = node(OUTER, UiNodeType.ROW);
        var standalone = UiNode.fromSpec(spec);
        var c = component(standalone, 0);
        try (var tx = r.begin(standalone, spec)) {
            assertSame(standalone, tx.root());
            assertFalse(c.isMounted());
        }
        assertSame(c, component(standalone, 0));
        assertFalse(c.isMounted());
        assertSame(standalone, r.reconcile(standalone, spec));
        assertTrue(c.isMounted());
        r.reconcile(standalone, null);
    }

    @Test void terminalDocumentTeardownDisposesWithoutRemounting() {
        var runtime = new UiRuntime();
        runtime.setTree(node(OUTER, UiNodeType.ROW));
        var c = component(runtime.root(), 0);
        var owner = c.owner();
        var cleaned = new AtomicInteger();
        owner.own(cleaned::incrementAndGet);
        runtime.releaseDocument();
        runtime.releaseDocument();
        assertNull(runtime.root());
        assertTrue(owner.isClosed());
        assertEquals(1, cleaned.get());
        assertThrows(IllegalStateException.class, () -> runtime.setTree(node(OUTER, UiNodeType.ROW)));
    }

    @Test void reentrantReleaseDuringRetirementDrainsAfterTransaction() {
        var runtime = new UiRuntime();
        runtime.setTree(node(OUTER + INNER, UiNodeType.ROW));
        var outer = component(runtime.root(), 0);
        var inner = component(runtime.root(), 1);
        var outerOwner = outer.owner();
        var closed = new AtomicInteger();
        outerOwner.own(closed::incrementAndGet);
        inner.owner().own(runtime::releaseDocument);
        runtime.setTree(node(OUTER + OTHER, UiNodeType.COLUMN));
        assertNull(runtime.root());
        assertTrue(outerOwner.isClosed());
        assertEquals(1, closed.get());
    }

    @Test void componentRemovalRetiresExistingActionAndAssetCapabilities() {
        var runtime = new UiRuntime();
        runtime.setTree(node(OUTER + INNER, UiNodeType.ROW));
        var outer = component(runtime.root(), 0);
        var inner = component(runtime.root(), 1);
        runtime.actions().scoped(outer.owner()).register("outer", ctx -> true);
        runtime.actions().scoped(inner.owner()).register("inner", ctx -> true);
        var captured = runtime.actions().capture("inner");
        assertTrue(runtime.actions().isCurrent(captured));
        runtime.assets().registerScoped("component-asset", UiAssetKind.TEXTURE, inner.owner(),
                (props, type, id, w, h) -> UiAssetRef.texture(id, w, h));
        assertTrue(runtime.assets().resolve(UiProps.EMPTY, "component-asset", "test:icon", 16, 16).isReady());
        runtime.setTree(node(OUTER + OTHER, UiNodeType.COLUMN));
        assertTrue(runtime.actions().contains("outer"));
        assertFalse(runtime.actions().contains("inner"));
        assertFalse(runtime.actions().isCurrent(captured));
        assertEquals(UiAssetRef.Availability.ABSENT,
                runtime.assets().resolve(UiProps.EMPTY, "component-asset", "test:icon", 16, 16).availability());
        runtime.releaseDocument();
        assertFalse(runtime.actions().contains("outer"));
    }

    @Test void foreignThreadCannotRetireCommittedDocument() throws InterruptedException {
        var runtime = new UiRuntime();
        runtime.setTree(node(OUTER, UiNodeType.ROW));
        var owner = component(runtime.root(), 0).owner();
        var result = new AtomicReference<Throwable>();
        var t = new Thread(() -> {
            try {
                assertThrows(IllegalStateException.class, runtime::releaseDocument);
            } catch (Throwable failure) { result.set(failure); }
        });
        t.start();
        t.join();
        assertNull(result.get());
        assertTrue(owner.isActive());
        runtime.releaseDocument();
        assertTrue(owner.isClosed());
    }
}
