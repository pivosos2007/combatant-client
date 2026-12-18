/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.core;

import combatant.client.render.engine.renderer.ui.runtime.animation.UiEasing;
import combatant.client.render.engine.renderer.ui.runtime.reconcile.UiReconciler;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import combatant.client.runtime.OwnerScope;
import combatant.client.runtime.animation.easing.Easing;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class UiMotionScopeTest {
    private static final long MS = 1_000_000L;

    private static UiNodeSpec node(String key, UiNodeSpec... children) {
        return new UiNodeSpec(key, UiNodeType.PANEL, UiProps.EMPTY, UiStyle.DEFAULT, "", List.of(children));
    }

    private static float motion(UiState state, float target, long millis) {
        return state.motion("hover", target, 1000L, UiEasing.LINEAR, millis * MS);
    }

    @Test void allBindingsUseOnePaintBoundaryAndSettleWithoutFurtherReads() {
        var state = new UiState();
        try (var scope = new UiMotionScope(state, 0L)) {
            var first = new UiMotionScope.Binding(0f, 1000 * MS, Easing.LINEAR);
            var second = new UiMotionScope.Binding(0f, 1000 * MS, Easing.LINEAR);
            scope.beginFrame(10 * MS);
            assertEquals(0f, scope.sample(first, 1f, 1000 * MS, Easing.LINEAR, 20 * MS));
            assertEquals(0f, scope.sample(second, 1f, 1000 * MS, Easing.LINEAR, 30 * MS));
            assertEquals(2, scope.liveCount());
            scope.endFrame();
            scope.beginFrame(510 * MS);
            assertEquals(0.5f, scope.sample(first, 1f, 1000 * MS, Easing.LINEAR, 600 * MS));
            assertEquals(0.5f, scope.sample(second, 1f, 1000 * MS, Easing.LINEAR, 700 * MS));
            scope.endFrame();
            scope.beginFrame(1010 * MS);
            assertEquals(0, scope.liveCount());
            assertEquals(1f, scope.sample(first, 1f, 1000 * MS, Easing.LINEAR, 1020 * MS));
            scope.endFrame();
        }
    }

    @Test void interruptionAndReducedMotionKeepOneLiveActivation() {
        try (var scope = new UiMotionScope(new UiState(), 0L)) {
            var binding = new UiMotionScope.Binding(0f, 1000 * MS, Easing.LINEAR);
            assertEquals(0f, scope.sample(binding, 1f, 1000 * MS, Easing.LINEAR, 0L));
            assertEquals(0.5f, scope.sample(binding, 0f, 1000 * MS, Easing.LINEAR, 500 * MS));
            assertEquals(1, scope.liveCount());
            assertEquals(0.25f, scope.sample(binding, 0f, 1000 * MS, Easing.LINEAR, 1000 * MS));
            assertEquals(0f, scope.sample(binding, 0f, 0L, Easing.LINEAR, 1001 * MS));
            assertEquals(0, scope.liveCount());
        }
    }

    @Test void actualRootAndChildUseSharedBoundaryAndRetirement() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(node("root", node("child")));
            var root = runtime.root().state();
            var child = runtime.root().children().getFirst().state();
            assertEquals(0f, motion(root, 0f, 0));
            assertEquals(0f, motion(child, 0f, 0));
            root.beginMotionFrame(10 * MS);
            try {
                assertEquals(0f, motion(root, 1f, 12));
                assertEquals(0f, motion(child, 1f, 20));
            } finally { root.endMotionFrame(); }
            root.beginMotionFrame(510 * MS);
            try {
                assertEquals(0.5f, motion(root, 1f, 600));
                assertEquals(0.5f, motion(child, 1f, 700));
            } finally { root.endMotionFrame(); }
            runtime.setTree(node("root"));
            assertSame(root, runtime.root().state());
            assertEquals(0f, motion(child, 0f, 511));
            assertEquals(1f, motion(child, 1f, 512));
            assertEquals(0.75f, motion(root, 1f, 760));
        } finally { runtime.releaseDocument(); }
    }

    @Test void rollbackDoesNotRevokeExistingMotion() {
        var reconciler = new UiReconciler();
        var root = reconciler.reconcile(null, node("root", node("child")));
        var state = root.children().getFirst().state();
        try {
            assertEquals(0f, motion(state, 0f, 0));
            assertEquals(0f, motion(state, 1f, 10));
            try (var transaction = reconciler.begin(root, node("root"))) {
                assertTrue(transaction.root().children().isEmpty());
            }
            assertSame(state, root.children().getFirst().state());
            assertEquals(0.5f, motion(state, 1f, 510));
        } finally { reconciler.reconcile(root, null); }
    }

    @Test void twoDocumentsAndReplacedRootDoNotShareMotion() {
        var first = new UiRuntime();
        var second = new UiRuntime();
        try {
            first.setTree(node("first"));
            second.setTree(node("second"));
            var old = first.root().state();
            var other = second.root().state();
            assertEquals(0f, motion(old, 0f, 0));
            assertEquals(0f, motion(other, 0f, 0));
            assertEquals(0f, motion(old, 1f, 10));
            assertEquals(0f, motion(other, 1f, 100));
            assertEquals(0.5f, motion(old, 1f, 510));
            assertEquals(0.25f, motion(other, 1f, 350));
            first.setTree(node("replacement"));
            var replacement = first.root().state();
            assertNotSame(old, replacement);
            assertEquals(0f, motion(old, 0f, 511));
            assertEquals(1f, motion(old, 1f, 512));
            assertEquals(0f, motion(replacement, 0f, 512));
            assertEquals(0f, motion(replacement, 1f, 513));
            assertEquals(0.5f, motion(other, 1f, 600));
            assertEquals(0.25f, motion(replacement, 1f, 763));
        } finally {
            first.releaseDocument();
            second.releaseDocument();
        }
    }

    @Test void rejectedTreeKeepsMotionAndCommitCompletesAfterRecoverableMotionDisposalFailure() throws Exception {
        String a = "@component:4:Test:1:a:";
        String b = "@component:4:Test:1:b:";
        String c = "@component:4:Test:1:c:";
        var runtime = new UiRuntime();
        runtime.setErrorPolicy(combatant.client.render.engine.renderer.ui.runtime.error.UiErrorPolicy.THROW);
        try {
            runtime.setTree(node(a, node(b)));
            var previous = runtime.root();
            var previousIdentity = previous.componentIdentities().getFirst();
            var childIdentity = previous.children().getFirst().componentIdentities().getFirst();
            var previousOwner = previousIdentity.owner();
            var childOwner = childIdentity.owner();
            var disposed = new java.util.concurrent.atomic.AtomicInteger();
            previousOwner.own(disposed::incrementAndGet);
            childOwner.own(disposed::incrementAndGet);
            assertEquals(0f, motion(previous.state(), 0f, 0));
            assertEquals(0f, motion(previous.state(), 1f, 10));
            var motionScope = previous.state().ensureMotionScope(10 * MS);
            // Fault injection into the actual scope's cleanup, without a production test hook.
            var ownerField = UiMotionScope.class.getDeclaredField("owner");
            ownerField.setAccessible(true);
            var motionOwner = (OwnerScope) ownerField.get(motionScope);
            assertNotNull(motionOwner);
            var cleanupCalls = new java.util.concurrent.atomic.AtomicInteger();
            var publicationObserved = new java.util.concurrent.atomic.AtomicBoolean();
            motionOwner.own(() -> {
                cleanupCalls.incrementAndGet();
                publicationObserved.set(!previousIdentity.isMounted() && !childIdentity.isMounted()
                        && runtime.root() != previous
                        && runtime.root().componentIdentities().getFirst().isMounted());
                throw new IllegalStateException("injected motion cleanup failure");
            });

            var next = node(c);
            assertFalse(runtime.trySetTree(next, () -> false));
            assertSame(previous, runtime.root());
            assertTrue(previousOwner.isActive());
            assertTrue(childOwner.isActive());
            assertEquals(0, disposed.get());
            assertEquals(0, cleanupCalls.get());
            assertEquals(0.5f, motion(previous.state(), 1f, 510));

            assertTrue(runtime.trySetTree(next, () -> true));
            assertEquals(c, runtime.root().key());
            assertTrue(runtime.root().componentIdentities().getFirst().isMounted());
            assertTrue(publicationObserved.get());
            assertEquals(1, cleanupCalls.get());
            assertEquals(2, disposed.get());
            assertFalse(previousOwner.isActive());
            assertFalse(childOwner.isActive());
            assertTrue(motionScope.isClosed());
            assertFalse(motionOwner.isActive());
            assertTrue(runtime.diagnostics().counters().lastError().isBlank());

            runtime.setTree(node(a));
            assertEquals(a, runtime.root().key());
            assertTrue(runtime.root().componentIdentities().getFirst().isMounted());
            assertEquals(1, cleanupCalls.get());
        } finally { runtime.releaseDocument(); }
    }

    @Test void staleTimestampAndOverflowingDurationDoNotRewindOrWrap() {
        var state = new UiState();
        try {
            assertEquals(0f, motion(state, 0f, 0));
            assertEquals(0f, motion(state, 1f, 100));
            assertEquals(0.5f, motion(state, 1f, 600));
            assertEquals(0.5f, motion(state, 1f, 500));
            assertTrue(UiMotionScope.durationNanos(Long.MAX_VALUE) > 0);
            assertEquals(0L, UiMotionScope.durationNanos(Long.MIN_VALUE));
            assertEquals(0.5f, state.motion("hover", 0f, Long.MAX_VALUE, UiEasing.LINEAR, 600 * MS));
        } finally { state.retireMotion(); }
    }
}
