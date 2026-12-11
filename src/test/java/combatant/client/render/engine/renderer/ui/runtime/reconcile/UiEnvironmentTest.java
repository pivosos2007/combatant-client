/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.reconcile;

import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiEnvironment;
import combatant.client.render.engine.renderer.ui.runtime.core.UiLifecycle;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.layout.UiScrollRuntime;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import combatant.client.render.engine.renderer.ui.runtime.style.UiInlineStyle;
import org.junit.jupiter.api.Test;

import java.util.Locale;
import java.util.Map;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static combatant.client.render.engine.renderer.ui.runtime.core.UiEnvironment.*;
import static org.junit.jupiter.api.Assertions.*;

class UiEnvironmentTest {
    private static final String OUTER = "@component:5:Outer:1:a:";
    private static final String INNER = "@component:5:Inner:1:b:";
    private static final String SIBLING = "@component:5:Outer:1:c:";

    private static UiNodeSpec node(String key, UiNodeType type, UiNodeSpec... children) {
        return UiNodeSpec.node(key, type, UiStyle.DEFAULT, children);
    }

    private static UiNodeSpec pair() {
        return UiNodeSpec.root(node(OUTER + INNER, UiNodeType.COLUMN, node("leaf", UiNodeType.TEXT)),
                node(SIBLING, UiNodeType.COLUMN, node("other", UiNodeType.TEXT)));
    }

    @Test void sparseOverridesAreImmutableAndExplicitDefaultsMaskInheritance() {
        var parent = EMPTY.with(LOCALE, Locale.JAPAN).with(REDUCED_MOTION, true);
        var overrides = EMPTY.with(REDUCED_MOTION, false);
        assertSame(parent, parent.overlay(EMPTY));
        assertSame(overrides, overrides.with(REDUCED_MOTION, false));
        assertSame(EMPTY, overrides.without(REDUCED_MOTION));
        assertFalse(parent.overlay(overrides).get(REDUCED_MOTION));
        assertEquals(Locale.JAPAN, parent.overlay(overrides).get(LOCALE));
        assertTrue(parent.get(REDUCED_MOTION));
        assertEquals(Locale.ROOT, EMPTY.get(LOCALE));
        assertThrows(NullPointerException.class, () -> EMPTY.with(THEME, null));
    }

    @Test void nestedComponentsAndNativeDescendantsInheritInOrder() {
        var runtime = new UiRuntime();
        runtime.setEnvironment(EMPTY.with(THEME, "base").with(LOCALE, Locale.JAPAN));
        runtime.setTree(pair());
        var a = runtime.root().children().get(0);
        var b = runtime.root().children().get(1);
        var outer = a.componentIdentities().get(0);
        var inner = a.componentIdentities().get(1);
        runtime.setComponentEnvironment(outer, EMPTY.with(THEME, "outer").with(DENSITY, "compact"));
        runtime.setComponentEnvironment(inner, EMPTY.with(THEME, "inner"));
        assertEquals("outer", outer.environment(THEME));
        assertEquals("inner", inner.environment(THEME));
        assertEquals("inner", a.environment(THEME));
        assertEquals("inner", a.children().get(0).environment(THEME));
        assertEquals("compact", a.children().get(0).environment(DENSITY));
        assertEquals(Locale.JAPAN, a.children().get(0).environment(LOCALE));
        assertEquals("base", b.children().get(0).environment(THEME));
        runtime.setComponentEnvironment(inner, EMPTY);
        assertEquals("outer", a.children().get(0).environment(THEME));
        runtime.releaseDocument();
    }

    @Test void observedPaletteChangesDoNotInvalidateMeasurement() {
        var runtime = new UiRuntime();
        runtime.setTree(pair());
        var a = runtime.root().children().get(0);
        var leaf = a.children().get(0);
        leaf.environment(THEME);
        leaf.finishMeasurement(); leaf.finishAssignment();
        long layout = runtime.layoutRevision();
        long paint = runtime.environmentPaintRevision();
        runtime.setEnvironment(EMPTY.with(THEME, "dark"));
        assertEquals(layout, runtime.layoutRevision());
        assertEquals(paint + 1, runtime.environmentPaintRevision());
        assertFalse(leaf.measureDirty());
        assertEquals("dark", leaf.environment(THEME));
        runtime.setEnvironment(EMPTY.with(THEME, "dark"));
        assertEquals(paint + 1, runtime.environmentPaintRevision());
        runtime.releaseDocument();
    }

    @Test void onlyObservedUnmaskedLayoutKeysInvalidateNodesAndAncestors() {
        var runtime = new UiRuntime();
        runtime.setTree(pair());
        var root = runtime.root();
        var a = root.children().get(0);
        var b = root.children().get(1);
        var leaf = a.children().get(0);
        var other = b.children().get(0);
        runtime.setComponentEnvironment(b.componentIdentities().get(0), EMPTY.with(DENSITY, "fixed"));
        leaf.environment(DENSITY);
        other.environment(DENSITY);
        for (var n : new UiNode[]{root, a, b, leaf, other}) { n.finishMeasurement(); n.finishAssignment(); }
        long layout = runtime.layoutRevision();
        long paint = runtime.environmentPaintRevision();
        runtime.setEnvironment(EMPTY.with(LOCALE, Locale.FRANCE));
        assertEquals(layout, runtime.layoutRevision()); // no locale read
        assertFalse(root.measureDirty());
        long siblingRevision = other.environmentRevision();
        runtime.setEnvironment(EMPTY.with(LOCALE, Locale.FRANCE).with(DENSITY, "wide"));
        assertEquals(layout + 1, runtime.layoutRevision());
        assertEquals(paint, runtime.environmentPaintRevision());
        assertTrue(leaf.measureDirty()); assertTrue(a.measureDirty()); assertTrue(root.measureDirty());
        assertFalse(b.measureDirty()); assertFalse(other.measureDirty());
        assertEquals(siblingRevision, other.environmentRevision());
        assertEquals("fixed", other.environment(DENSITY));
        runtime.releaseDocument();
    }

    @Test void outerLogicalReadIsNotHiddenByInnerOverride() {
        var runtime = new UiRuntime();
        runtime.setTree(pair());
        var a = runtime.root().children().get(0);
        var outer = a.componentIdentities().get(0);
        var inner = a.componentIdentities().get(1);
        runtime.setComponentEnvironment(inner, EMPTY.with(DENSITY, "fixed"));
        outer.environment(DENSITY);
        inner.environment(DENSITY);
        var leaf = a.children().get(0);
        leaf.environment(DENSITY);
        long innerRevision = inner.environmentRevision();
        long leafRevision = leaf.environmentRevision();
        a.finishMeasurement(); leaf.finishMeasurement();
        long layout = runtime.layoutRevision();
        runtime.setComponentEnvironment(outer, EMPTY.with(DENSITY, "large"));
        assertEquals("large", outer.environment(DENSITY));
        assertEquals("fixed", inner.environment(DENSITY));
        assertEquals(innerRevision, inner.environmentRevision());
        assertEquals(leafRevision, leaf.environmentRevision());
        assertEquals(layout + 1, runtime.layoutRevision());
        assertTrue(a.measureDirty()); assertFalse(leaf.measureDirty());
        runtime.releaseDocument();
    }

    @Test void compatibleRootReplacementRetainsOverridesAndPublishesNewChildren() {
        var runtime = new UiRuntime();
        runtime.setTree(node(OUTER + INNER, UiNodeType.ROW));
        var outer = runtime.root().componentIdentities().get(0);
        var inner = runtime.root().componentIdentities().get(1);
        runtime.setComponentEnvironment(outer, EMPTY.with(LOCALE, Locale.ITALY));
        runtime.setComponentEnvironment(inner, EMPTY.with(THEME, "inner"));
        runtime.setTree(node(OUTER + INNER, UiNodeType.COLUMN, node("new", UiNodeType.TEXT)));
        assertSame(outer, runtime.root().componentIdentities().get(0));
        assertSame(inner, runtime.root().componentIdentities().get(1));
        assertEquals(Locale.ITALY, runtime.root().children().get(0).environment(LOCALE));
        assertEquals("inner", runtime.root().children().get(0).environment(THEME));
        runtime.setTree(node(OUTER, UiNodeType.ROW));
        assertEquals(Locale.ITALY, runtime.root().environment(LOCALE));
        assertEquals("", runtime.root().environment(THEME));
        assertThrows(IllegalStateException.class, () -> inner.environment(THEME));
        runtime.releaseDocument();
    }

    @Test void environmentIsVisibleBeforeLifecycleCallbacksAndNotBeforeCommit() {
        var reconciler = new UiReconciler();
        var seen = new AtomicInteger();
        var context = new UiReconcileContext(new UiLifecycle() {
            @Override public void onMount(UiNode node) {
                assertEquals(Locale.CANADA, node.environment(LOCALE));
                assertEquals(Locale.CANADA, node.componentIdentities().get(0).environment(LOCALE));
                seen.incrementAndGet();
            }
        });
        try (var tx = reconciler.begin(null, node(OUTER, UiNodeType.ROW), context)) {
            var id = tx.root().componentIdentities().get(0);
            assertThrows(IllegalStateException.class, () -> id.environment(LOCALE));
            tx.commit(EMPTY.with(LOCALE, Locale.CANADA));
            assertEquals(1, seen.get());
        }
    }

    @Test void rollbackDoesNotPublishEnvironmentOrRetirePreviousReadState() {
        var r = new UiReconciler();
        UiNode root;
        try (var tx = r.begin(null, node(OUTER, UiNodeType.ROW))) {
            root = tx.root();
            tx.commit(EMPTY.with(THEME, "old"));
        }
        var id = root.componentIdentities().get(0);
        assertEquals("old", id.environment(THEME));
        long revision = id.environmentRevision();
        try (var ignored = r.begin(root, node(OUTER + INNER, UiNodeType.COLUMN))) {
            assertEquals("old", id.environment(THEME));
        }
        assertTrue(id.isMounted());
        assertEquals(revision, id.environmentRevision());
        assertEquals("old", root.environment(THEME));
        r.reconcile(root, null);
    }

    @Test void unchangedDetachedSnapshotDoesNotResetEffectiveEnvironmentOrDirtyLayout() {
        var runtime = new UiRuntime();
        var spec = UiNodeSpec.fromDetachedSnapshot(OUTER, UiNodeType.ROW, UiProps.EMPTY,
                UiStyle.DEFAULT, "", UiInlineStyle.EMPTY, Map.of(), Map.of(), List.of());
        runtime.setTree(spec);
        var node = runtime.root();
        var id = node.componentIdentities().get(0);
        runtime.setComponentEnvironment(id, EMPTY.with(DENSITY, "custom"));
        assertEquals("custom", id.environment(DENSITY));
        assertEquals("custom", node.environment(DENSITY));
        long revision = id.environmentRevision();
        long tree = runtime.treeRevision();
        long layout = runtime.layoutRevision();
        runtime.setTree(spec);
        assertSame(node, runtime.root());
        assertEquals(revision, id.environmentRevision());
        assertEquals(tree, runtime.treeRevision());
        assertEquals(layout, runtime.layoutRevision());
        assertEquals("custom", node.environment(DENSITY));
        runtime.releaseDocument();
    }

    @Test void replacementEnvironmentIsPublishedBeforeRetiredResourceCleanup() {
        var r = new UiReconciler();
        UiNode old;
        try (var tx = r.begin(null, node(OUTER + INNER, UiNodeType.ROW))) {
            old = tx.root();
            tx.commit(EMPTY.with(LOCALE, Locale.JAPAN));
        }
        var outer = old.componentIdentities().get(0);
        var inner = old.componentIdentities().get(1);
        var observed = new AtomicReference<Locale>();
        inner.owner().own(() -> observed.set(outer.environment(LOCALE)));
        try (var tx = r.begin(old, node(OUTER, UiNodeType.COLUMN))) {
            tx.commit(EMPTY.with(LOCALE, Locale.CANADA));
            assertSame(outer, tx.root().componentIdentities().get(0));
            assertEquals(Locale.CANADA, observed.get());
            assertEquals(Locale.CANADA, tx.root().environment(LOCALE));
            assertThrows(IllegalStateException.class, () -> inner.environment(LOCALE));
            old = tx.root();
        }
        r.reconcile(old, null);
    }

    @Test void retiredAndForeignInstancesCannotMutateEnvironment() throws Exception {
        var a = new UiRuntime(); var b = new UiRuntime();
        a.setTree(node(OUTER, UiNodeType.ROW)); b.setTree(node(OUTER, UiNodeType.ROW));
        var id = a.root().componentIdentities().get(0);
        assertThrows(IllegalArgumentException.class, () -> b.setComponentEnvironment(id, EMPTY));
        var failure = new AtomicReference<Throwable>();
        Thread wrong = new Thread(() -> {
            try { a.setComponentEnvironment(id, EMPTY); } catch (Throwable t) { failure.set(t); }
        });
        wrong.start(); wrong.join();
        assertTrue(failure.get() instanceof IllegalStateException);
        a.setTree(null);
        assertThrows(IllegalArgumentException.class, () -> a.setComponentEnvironment(id, EMPTY));
        a.releaseDocument(); b.releaseDocument();
        assertThrows(IllegalStateException.class, () -> a.setEnvironment(EMPTY));
    }

    @Test void reducedMotionSnapsNativeScrollWhileScopedOverrideKeepsSmoothing() {
        var runtime = new UiRuntime();
        runtime.setEnvironment(EMPTY.with(REDUCED_MOTION, true));
        runtime.setTree(UiNodeSpec.root(node(OUTER, UiNodeType.SCROLL), node(SIBLING, UiNodeType.SCROLL)));
        var a = runtime.root().children().get(0);
        var b = runtime.root().children().get(1);
        runtime.setComponentEnvironment(b.componentIdentities().get(0), EMPTY.with(REDUCED_MOTION, false));
        for (var n : new UiNode[]{a, b}) {
            n.setBounds(new UiBounds(0, 0, 20, 20));
            n.state().setContentSize(100, 100);
            n.state().setTargetScroll(0, 60);
        }
        assertTrue(UiScrollRuntime.tick(runtime.root(), 1_000_000L));
        assertEquals(60f, a.state().scrollY());
        assertEquals(0f, b.state().scrollY());
        assertTrue(UiScrollRuntime.tick(runtime.root(), 2_000_000L));
        assertTrue(b.state().scrollY() > 0 && b.state().scrollY() < 60);
        runtime.setComponentEnvironment(b.componentIdentities().get(0), EMPTY);
        assertTrue(UiScrollRuntime.tick(runtime.root(), 3_000_000L));
        assertEquals(60f, b.state().scrollY());
        runtime.releaseDocument();
    }
}
