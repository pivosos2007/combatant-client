/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.core;

import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import combatant.client.runtime.animation.easing.Easing;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class UiComponentFloatBindingTest {
    private static final String A = "@component:5:Outer:1:a:";
    private static final String B = "@component:5:Outer:1:b:";
    private static final UiComponentIdentity.StateKey<UiComponentIdentity.LongCell> VALUE = UiComponentIdentity.longState(10);
    private static final UiComponentIdentity.StateKey<UiComponentIdentity.LongCell> OTHER = UiComponentIdentity.longState(0);
    private static final UiComponentIdentity.StateKey<UiComponentIdentity.DerivedLongCell> PARITY =
            UiComponentIdentity.derivedLongState(VALUE, v -> v & 1L);

    private static UiNodeSpec component(String key, UiNodeType type) {
        return UiNodeSpec.fromDetachedSnapshot(key, type,
                UiProps.fromDetachedSnapshot(Map.of("intrinsicWidth", 1f, "opacity", 0f)),
                UiStyle.DEFAULT, "", null, Map.of(), Map.of(), List.of());
    }

    private static UiComponentIdentity identity(UiNode node) { return node.componentIdentities().getFirst(); }
    private static void clean(UiNode node) { node.finishMeasurement(); node.finishAssignment(); }

    @Test void onlyPendingStatePublishesAndUsesExistingLayoutClassifier() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(component(A, UiNodeType.SHAPE));
            var root = runtime.root();
            var instance = identity(root);
            var mapped = new AtomicInteger();
            var width = runtime.bindComponentFloat(instance, VALUE, "intrinsicWidth", v -> {
                mapped.incrementAndGet(); return v;
            });
            clean(root);
            assertTrue(width.publish());
            assertEquals(10f, root.props().number("intrinsicWidth", -1));
            assertTrue(root.measureDirty());
            clean(root);
            assertFalse(width.publish());
            instance.state(OTHER).set(1);
            assertFalse(width.publish());
            assertEquals(1, mapped.get());
            assertFalse(root.assignmentDirty());
            instance.state(VALUE).set(20);
            assertTrue(width.publish());
            assertTrue(root.measureDirty());
            var opacity = runtime.bindComponentFloat(instance, VALUE, "opacity", v -> v / 100.0);
            clean(root);
            assertTrue(opacity.publish());
            assertEquals(.2f, root.props().number("opacity", -1));
            assertFalse(root.measureDirty());
            assertFalse(root.assignmentDirty());
        } finally { runtime.releaseDocument(); }
    }

    @Test void compatibleReorderAndRootReplacementRetainStateButRebindStorage() {
        var runtime = new UiRuntime();
        try {
            var a = component(A, UiNodeType.SHAPE);
            var b = component(B, UiNodeType.SHAPE);
            runtime.setTree(UiNodeSpec.root(a,b));
            var old = runtime.root().children().getFirst();
            var instance = identity(old);
            var binding = runtime.bindComponentFloat(instance, VALUE, "intrinsicWidth", v -> v);
            assertTrue(binding.publish());
            runtime.setTree(UiNodeSpec.root(b,a));
            assertSame(old, runtime.root().children().getLast());
            assertFalse(binding.publish());
            runtime.setTree(UiNodeSpec.root(b,component(A, UiNodeType.PANEL)));
            var replacement = runtime.root().children().getLast();
            assertNotSame(old,replacement);
            assertSame(instance,identity(replacement));
            assertTrue(binding.publish());
            assertEquals(10f,replacement.props().number("intrinsicWidth",-1));
            replacement.setProps(new UiProps(Map.of("opacity",.5f,"intrinsicWidth",2f)));
            replacement.bindDynamicProperty("opacity");
            assertTrue(binding.publish());
            assertEquals(10f,replacement.props().number("intrinsicWidth",-1));
            assertEquals(.5f,replacement.props().number("opacity",-1));
            runtime.setTree(UiNodeSpec.root(b));
            assertFalse(binding.isActive());
            assertFalse(binding.publish());
            runtime.setTree(UiNodeSpec.root(b,a));
            assertFalse(binding.publish());
            assertEquals(1f,runtime.root().children().getLast().props().number("intrinsicWidth",-1));
        } finally { runtime.releaseDocument(); }
    }

    @Test void derivedEqualityAndFailedProjectionDoNotLosePendingState() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(component(A,UiNodeType.SHAPE));
            var instance = identity(runtime.root());
            var calls = new AtomicInteger();
            var binding = runtime.bindComponentFloat(instance, PARITY, "opacity", v -> {
                if (calls.getAndIncrement() == 0) return Double.POSITIVE_INFINITY;
                return v;
            });
            assertThrows(IllegalArgumentException.class,binding::publish);
            assertFalse(binding.publish()); // successful retry, same property value
            assertEquals(2,calls.get());
            instance.state(VALUE).set(12);
            assertFalse(binding.publish());
            assertEquals(2,calls.get());
            instance.state(VALUE).set(13);
            assertTrue(binding.publish());
            assertEquals(1f,runtime.root().props().number("opacity",-1));
        } finally { runtime.releaseDocument(); }
    }

    @Test void sourceOrTreeChangeDuringProjectionRejectsStaleOutputAndAllowsRetry() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(component(A,UiNodeType.SHAPE));
            var instance = identity(runtime.root());
            var calls = new AtomicInteger();
            var binding = runtime.bindComponentFloat(instance, VALUE, "intrinsicWidth", v -> {
                int call = calls.getAndIncrement();
                if (call == 0) instance.state(VALUE).set(30);
                if (call == 1) runtime.setTree(component(A,UiNodeType.PANEL));
                return v;
            });
            assertFalse(binding.publish());
            assertEquals(1f,runtime.root().props().number("intrinsicWidth",-1));
            assertFalse(binding.publish());
            assertEquals(1f,runtime.root().props().number("intrinsicWidth",-1));
            assertTrue(binding.publish());
            assertEquals(30f,runtime.root().props().number("intrinsicWidth",-1));
        } finally { runtime.releaseDocument(); }
    }

    @Test void queuedPublicationStopsAtReentrantTreeCommitAndRetriesRetainedWriters() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(component(A, UiNodeType.SHAPE));
            var instance = identity(runtime.root());
            var widthCalls = new AtomicInteger();
            var opacityCalls = new AtomicInteger();
            runtime.bindComponentFloat(instance, VALUE, "intrinsicWidth", value -> {
                if (widthCalls.getAndIncrement() == 0)
                    runtime.setTree(component(A, UiNodeType.PANEL));
                return value;
            });
            runtime.bindComponentFloat(instance, VALUE, "opacity", value -> {
                opacityCalls.incrementAndGet();
                return value / 100.0;
            });
            long tree = runtime.treeRevision();
            assertEquals(0, runtime.flushComponentStateBindings());
            assertNotEquals(tree, runtime.treeRevision());
            assertSame(instance, identity(runtime.root()));
            assertEquals(1, widthCalls.get());
            assertEquals(0, opacityCalls.get());
            assertEquals(1f, runtime.root().props().number("intrinsicWidth", -1));
            assertEquals(0f, runtime.root().props().number("opacity", -1));
            assertEquals(2, runtime.flushComponentStateBindings());
            assertEquals(10f, runtime.root().props().number("intrinsicWidth", -1));
            assertEquals(.1f, runtime.root().props().number("opacity", -1));
            assertEquals(2, widthCalls.get());
            assertEquals(1, opacityCalls.get());
            assertEquals(0, runtime.flushComponentStateBindings());
        } finally { runtime.releaseDocument(); }
    }

    @Test void queuedPublicationDoesNotRetryWriterRetiredByReentrantTreeCommit() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(UiNodeSpec.root(component(A, UiNodeType.SHAPE), component(B, UiNodeType.SHAPE)));
            var a = runtime.root().children().getFirst();
            var b = runtime.root().children().getLast();
            var callsA = new AtomicInteger();
            var callsB = new AtomicInteger();
            runtime.bindComponentFloat(identity(a), VALUE, "intrinsicWidth", value -> {
                if (callsA.getAndIncrement() == 0)
                    runtime.setTree(UiNodeSpec.root(component(A, UiNodeType.SHAPE)));
                return value;
            });
            var retired = runtime.bindComponentFloat(identity(b), VALUE, "intrinsicWidth", value -> {
                callsB.incrementAndGet();
                return value;
            });
            assertEquals(0, runtime.flushComponentStateBindings());
            assertFalse(retired.isActive());
            assertEquals(0, callsB.get());
            assertEquals(1, runtime.flushComponentStateBindings());
            assertEquals(10f, runtime.root().children().getFirst().props().number("intrinsicWidth", -1));
            assertEquals(2, callsA.get());
            assertEquals(0, callsB.get());
            assertEquals(0, runtime.flushComponentStateBindings());
        } finally { runtime.releaseDocument(); }
    }

    @Test void invalidationOfUnvisitedWriterDefersOnlyThatWriter() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(UiNodeSpec.root(component(A, UiNodeType.SHAPE), component(B, UiNodeType.SHAPE)));
            var a = runtime.root().children().getFirst();
            var b = runtime.root().children().getLast();
            var source = identity(b).state(VALUE);
            var calls = new AtomicInteger();
            runtime.bindComponentFloat(identity(a), VALUE, "intrinsicWidth", value -> {
                source.set(20);
                source.set(30);
                return value;
            });
            runtime.bindComponentFloat(identity(b), VALUE, "intrinsicWidth", value -> {
                calls.incrementAndGet(); return value;
            });
            runtime.bindComponentFloat(identity(a), OTHER, "opacity", value -> .5);
            assertEquals(2, runtime.flushComponentStateBindings());
            assertEquals(10f, a.props().number("intrinsicWidth", -1));
            assertEquals(.5f, a.props().number("opacity", -1));
            assertEquals(1f, b.props().number("intrinsicWidth", -1));
            assertEquals(0, calls.get());
            assertEquals(1, runtime.flushComponentStateBindings());
            assertEquals(30f, b.props().number("intrinsicWidth", -1));
            assertEquals(1, calls.get());
            assertEquals(0, runtime.flushComponentStateBindings());
            assertEquals(1, calls.get());
        } finally { runtime.releaseDocument(); }
    }

    @Test void storageInvalidationDefersUnvisitedWriterOnSameRoot() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(component(A, UiNodeType.SHAPE));
            var node = runtime.root();
            var instance = identity(node);
            var firstCalls = new AtomicInteger();
            var secondCalls = new AtomicInteger();
            runtime.bindComponentFloat(instance, VALUE, "intrinsicWidth", value -> {
                if (firstCalls.getAndIncrement() == 0)
                    node.setProps(new UiProps(Map.of("intrinsicWidth", 3f, "opacity", .5f)));
                return value;
            });
            runtime.bindComponentFloat(instance, OTHER, "opacity", value -> {
                secondCalls.incrementAndGet(); return .25;
            });
            assertEquals(0, runtime.flushComponentStateBindings());
            assertEquals(3f, node.props().number("intrinsicWidth", -1));
            assertEquals(.5f, node.props().number("opacity", -1));
            assertEquals(0, secondCalls.get());
            assertEquals(2, runtime.flushComponentStateBindings());
            assertEquals(10f, node.props().number("intrinsicWidth", -1));
            assertEquals(.25f, node.props().number("opacity", -1));
            assertEquals(2, firstCalls.get());
            assertEquals(1, secondCalls.get());
            assertEquals(0, runtime.flushComponentStateBindings());
        } finally { runtime.releaseDocument(); }
    }

    @Test void queuedPublicationRetriesStorageChangedDuringProjectionWithoutSourceChange() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(component(A, UiNodeType.SHAPE));
            var node = runtime.root();
            var instance = identity(node);
            long tree = runtime.treeRevision();
            var calls = new AtomicInteger();
            runtime.bindComponentFloat(instance, VALUE, "intrinsicWidth", value -> {
                if (calls.getAndIncrement() == 0)
                    node.setProps(new UiProps(Map.of("intrinsicWidth", 3f, "opacity", 0f)));
                return value;
            });
            assertEquals(0, runtime.flushComponentStateBindings());
            assertEquals(3f, node.props().number("intrinsicWidth", -1));
            assertEquals(tree, runtime.treeRevision());
            assertEquals(1, calls.get());
            assertEquals(1, runtime.flushComponentStateBindings());
            assertEquals(10f, node.props().number("intrinsicWidth", -1));
            assertEquals(2, calls.get());
            assertEquals(0, runtime.flushComponentStateBindings());
            assertEquals(2, calls.get());
        } finally { runtime.releaseDocument(); }
    }

    @Test void settledBindingsRebindOnlyTheRootWhoseStorageChanged() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(UiNodeSpec.root(component(A, UiNodeType.SHAPE), component(B, UiNodeType.SHAPE)));
            var a = runtime.root().children().getFirst();
            var b = runtime.root().children().getLast();
            var callsA = new AtomicInteger();
            var callsB = new AtomicInteger();
            runtime.bindComponentFloat(identity(a), VALUE, "intrinsicWidth", value -> {
                callsA.incrementAndGet(); return value;
            });
            runtime.bindComponentFloat(identity(a), VALUE, "opacity", value -> {
                callsA.incrementAndGet(); return value / 100.0;
            });
            runtime.bindComponentFloat(identity(b), VALUE, "intrinsicWidth", value -> {
                callsB.incrementAndGet(); return value;
            });
            assertEquals(3, runtime.flushComponentStateBindings());
            assertEquals(0, runtime.flushComponentStateBindings());
            long tree = runtime.treeRevision();
            a.setProps(new UiProps(Map.of("intrinsicWidth", 3f, "opacity", .5f)));
            assertEquals(tree, runtime.treeRevision());
            assertEquals(2, runtime.flushComponentStateBindings());
            assertEquals(10f, a.props().number("intrinsicWidth", -1));
            assertEquals(.1f, a.props().number("opacity", -1));
            assertEquals(10f, b.props().number("intrinsicWidth", -1));
            assertEquals(4, callsA.get());
            assertEquals(1, callsB.get());
            assertEquals(0, runtime.flushComponentStateBindings());
            assertEquals(4, callsA.get());
        } finally { runtime.releaseDocument(); }
    }

    @Test void replacedStorageDoesNotResurrectClosedBinding() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(component(A, UiNodeType.SHAPE));
            var node = runtime.root();
            var calls = new AtomicInteger();
            var binding = runtime.bindComponentFloat(identity(node), VALUE, "intrinsicWidth", value -> {
                calls.incrementAndGet(); return value;
            });
            assertEquals(1, runtime.flushComponentStateBindings());
            node.setProps(new UiProps(Map.of("intrinsicWidth", 3f, "opacity", 0f)));
            binding.close();
            assertEquals(0, runtime.flushComponentStateBindings());
            assertEquals(1, calls.get());
            assertEquals(3f, node.props().number("intrinsicWidth", -1));
        } finally { runtime.releaseDocument(); }
    }

    @Test void queuedStorageRetryIsCancelledWhenBindingCloses() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(component(A, UiNodeType.SHAPE));
            var node = runtime.root();
            var calls = new AtomicInteger();
            var binding = runtime.bindComponentFloat(identity(node), VALUE, "intrinsicWidth", value -> {
                calls.incrementAndGet();
                node.setProps(new UiProps(Map.of("intrinsicWidth", 3f, "opacity", 0f)));
                return value;
            });
            assertEquals(0, runtime.flushComponentStateBindings());
            binding.close();
            assertEquals(0, runtime.flushComponentStateBindings());
            assertEquals(1, calls.get());
            assertEquals(3f, node.props().number("intrinsicWidth", -1));
        } finally { runtime.releaseDocument(); }
    }

    @Test void ordinaryPublicationRevokesEqualValueAnimationAndRejectsWrongDocument() {
        var runtime = new UiRuntime();
        var other = new UiRuntime();
        try {
            runtime.setTree(component(A,UiNodeType.SHAPE));
            other.setTree(component(A,UiNodeType.SHAPE));
            var root = runtime.root();
            var instance = identity(root);
            assertThrows(IllegalArgumentException.class,
                    () -> other.bindComponentFloat(instance, VALUE,"opacity",v -> v));
            assertThrows(IllegalArgumentException.class,
                    () -> runtime.bindComponentFloat(instance, VALUE,"missing",v -> v));
            var binding = runtime.bindComponentFloat(instance,VALUE,"opacity",v -> 0);
            runtime.animateFloatProperty(root,"opacity",1f,1000,Easing.LINEAR,0);
            assertNotNull(root.props().animationOwner("opacity"));
            assertFalse(binding.publish());
            assertNull(root.props().animationOwner("opacity"));
            root.state().beginMotionFrame(500_000_000L);
            root.state().endMotionFrame();
            assertEquals(0f,root.props().number("opacity",-1));
        } finally { runtime.releaseDocument(); other.releaseDocument(); }
    }

    @Test void admissionRejectsInvalidStorageAfterProjectionFactory() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(component(A, UiNodeType.SHAPE));
            var node = runtime.root();
            var instance = identity(node);
            long revision = runtime.treeRevision();
            assertThrows(IllegalArgumentException.class, () -> UiComponentFloatBinding.create(
                    runtime, instance, node, VALUE, "intrinsicWidth", null, cell -> {
                        node.setProps(new UiProps(Map.of("opacity", 0f)));
                        return cell::get;
                    }));
            assertEquals(revision, runtime.treeRevision());
            node.setProps(new UiProps(Map.of("intrinsicWidth", 2f, "opacity", 0f)));
            var binding = runtime.bindComponentFloat(instance, VALUE, "intrinsicWidth", v -> v);
            assertTrue(binding.publish());
            assertEquals(10f, node.props().number("intrinsicWidth", -1));
        } finally { runtime.releaseDocument(); }
    }

    @Test void registrationRechecksBothSizeDestinations() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(component(A, UiNodeType.SHAPE));
            var node = runtime.root();
            var instance = identity(node);
            node.setProps(new UiProps(Map.of("intrinsicWidth", 1f, "intrinsicHeight", 2f, "opacity", 0f)));
            var size = UiComponentIdentity.doublePairState(10, 20, UiScalarExpression.Unit.LOGICAL_PX);
            try (var staged = UiComponentFloatBinding.createSize(runtime, instance, node, size)) {
                long revision = runtime.treeRevision();
                node.setProps(new UiProps(Map.of("intrinsicWidth", 3f, "opacity", 0f)));
                assertEquals(revision, runtime.treeRevision());
                var queue = new UiComponentPublicationQueue();
                assertThrows(IllegalArgumentException.class, () -> queue.register(instance, staged));
                assertEquals(0, queue.drain(runtime));
                assertEquals(3f, node.props().number("intrinsicWidth", -1));
            }
            node.setProps(new UiProps(Map.of("intrinsicWidth", 3f, "intrinsicHeight", 4f, "opacity", 0f)));
            var binding = runtime.bindComponentSize(instance, size);
            assertTrue(binding.publish());
            assertEquals(10f, node.props().number("intrinsicWidth", -1));
            assertEquals(20f, node.props().number("intrinsicHeight", -1));
        } finally { runtime.releaseDocument(); }
    }

    @Test void closeIsIdempotentAndThreadAffine() throws InterruptedException {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(component(A,UiNodeType.SHAPE));
            var binding = runtime.bindComponentFloat(identity(runtime.root()),VALUE,"opacity",v -> v);
            var failure = new AtomicReference<Throwable>();
            var worker = new Thread(() -> {
                try {
                    assertThrows(IllegalStateException.class,binding::publish);
                    assertThrows(IllegalStateException.class,binding::close);
                } catch (Throwable ex) { failure.set(ex); }
            });
            worker.start(); worker.join();
            assertNull(failure.get());
            binding.close(); binding.close();
            assertFalse(binding.isActive());
            assertFalse(binding.publish());
        } finally { runtime.releaseDocument(); }
    }
}
