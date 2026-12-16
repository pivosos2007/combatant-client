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
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class UiComponentDerivedStateTest {
    private static final String A = "@component:4:Test:1:a:";
    private static final String B = "@component:4:Test:1:b:";
    private static final UiComponentIdentity.StateKey<UiComponentIdentity.LongCell> X = UiComponentIdentity.longState(2);
    private static final UiComponentIdentity.StateKey<UiComponentIdentity.LongCell> Y = UiComponentIdentity.longState(3);
    private static final UiComponentIdentity.StateKey<UiComponentIdentity.BooleanCell> FLAG = UiComponentIdentity.booleanState(false);

    private static UiNodeSpec component(String key) {
        return UiNodeSpec.node(key, UiNodeType.ROW, UiStyle.DEFAULT);
    }

    private static UiComponentIdentity identity(UiNode node) {
        return node.componentIdentities().getFirst();
    }

    @Test void onlyDeclaredChangedDependenciesRecomputeAndEqualOutputsDoNotPropagate() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(component(A));
            var owner = identity(runtime.root());
            var evaluations = new AtomicInteger();
            var downstream = new AtomicInteger();
            var parity = UiComponentIdentity.derivedLongState(X, Y, (x, y) -> {
                evaluations.incrementAndGet();
                return (x + y) & 1;
            });
            var doubled = UiComponentIdentity.derivedLongState(parity, x -> {
                downstream.incrementAndGet();
                return x * 2;
            });
            var result = owner.state(doubled);
            assertEquals(2L, result.get());
            assertEquals(0L, result.revision());
            assertEquals(1, evaluations.get());
            assertEquals(1, downstream.get());
            owner.state(FLAG).set(true);
            assertEquals(2L, result.get());
            assertEquals(1, evaluations.get());
            owner.state(X).set(4);
            assertEquals(2L, result.get());
            assertEquals(2, evaluations.get());
            assertEquals(1, downstream.get());
            assertEquals(0L, result.revision());
            owner.state(Y).set(4);
            assertEquals(0L, result.get());
            assertEquals(1L, result.revision());
            assertEquals(2, downstream.get());
            assertEquals(3L, owner.revision());
        } finally { runtime.releaseDocument(); }
    }

    @Test void sameDeclarationRetainsIndependentInstancesThroughKeyedReorder() {
        var runtime = new UiRuntime();
        try {
            var a = component(A); var b = component(B);
            runtime.setTree(UiNodeSpec.root(a,b));
            var left = identity(runtime.root().children().getFirst());
            var right = identity(runtime.root().children().getLast());
            var sum = UiComponentIdentity.derivedLongState(X,Y,Long::sum);
            var l = left.state(sum); var r = right.state(sum);
            left.state(X).set(Long.MAX_VALUE - 3);
            assertEquals(Long.MAX_VALUE,l.get());
            assertEquals(5L,r.get());
            runtime.setTree(UiNodeSpec.root(b,a));
            assertSame(l,identity(runtime.root().children().getLast()).state(sum));
            assertSame(r,identity(runtime.root().children().getFirst()).state(sum));
            runtime.releaseDocument();
            assertThrows(IllegalStateException.class,l::get);
            assertThrows(IllegalStateException.class,r::revision);
        } finally { runtime.releaseDocument(); }
    }

    @Test void failingOrRecursiveExpressionsDoNotAcknowledgeInputsAndCanRetry() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(component(A));
            var owner = identity(runtime.root());
            var attempts = new AtomicInteger();
            var key = UiComponentIdentity.derivedLongState(X, x -> {
                if (attempts.getAndIncrement() == 0) throw new IllegalArgumentException("expected");
                return x;
            });
            var derived = owner.state(key);
            assertThrows(IllegalArgumentException.class,derived::get);
            assertEquals(2L,derived.get());
            assertEquals(2,attempts.get());
            var self = new AtomicReference<UiComponentIdentity.DerivedLongCell>();
            var cycle = UiComponentIdentity.derivedLongState(X,x -> self.get().get());
            self.set(owner.state(cycle));
            assertThrows(IllegalStateException.class,self.get()::get);
            assertEquals(2L,derived.get());
        } finally { runtime.releaseDocument(); }
    }

    @Test void evaluationCannotMutateLocalCellsOrInstallEffects() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(component(A));
            var owner = identity(runtime.root());
            var source = owner.state(X);
            var effect = owner.state(UiComponentIdentity.effectState());
            var bad = UiComponentIdentity.derivedLongState(X,x -> {
                source.set(9);
                return x;
            });
            assertThrows(IllegalStateException.class,owner.state(bad)::get);
            assertEquals(2L,source.get());
            assertEquals(0L,source.revision());
            var badEffect = UiComponentIdentity.derivedLongState(X,x -> {
                effect.update(0,scope -> fail());
                return x;
            });
            assertThrows(IllegalStateException.class,owner.state(badEffect)::get);
            assertTrue(source.set(9));
            assertEquals(1L,source.revision());
        } finally { runtime.releaseDocument(); }
    }

    @Test void recursiveStateAdmissionCannotExceedExistingCapacity() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(component(A));
            var owner = identity(runtime.root());
            for (int i=0;i<255;i++) owner.state(UiComponentIdentity.longState(i));
            var derived = UiComponentIdentity.derivedLongState(X,x -> x);
            assertThrows(IllegalStateException.class,() -> owner.state(derived));
            // Reservation rolled back, so the one remaining ordinary slot is still usable.
            assertEquals(2L,owner.state(X).get());
            assertThrows(IllegalStateException.class,() -> owner.state(derived));
        } finally { runtime.releaseDocument(); }
    }
}
