/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.core;

import combatant.client.render.engine.renderer.ui.runtime.layout.UiLayoutEngine;
import combatant.client.render.engine.renderer.ui.runtime.reconcile.UiReconciler;
import combatant.client.render.engine.renderer.ui.runtime.render.UiTextRenderer;
import combatant.client.render.engine.renderer.ui.runtime.style.UiAlign;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class UiScopedLayoutTest {
    private static UiNodeSpec node(String key, UiNodeType type, UiStyle style,
                                   Map<String, Object> props, UiNodeSpec... children) {
        return UiNodeSpec.fromDetachedSnapshot(key, type, UiProps.fromDetachedSnapshot(Map.copyOf(props)),
                style, "", null, Map.of(), Map.of(), List.of(children));
    }

    private static UiNodeSpec shape(String key, float width, float height, UiStyle style) {
        return node(key, UiNodeType.SHAPE, style, Map.of("intrinsicWidth", width, "intrinsicHeight", height));
    }

    private static UiNodeSpec panel(String key, UiStyle style, UiNodeSpec... children) {
        return node(key, UiNodeType.PANEL, style, Map.of(), children);
    }

    private static UiNodeSpec row(UiNodeSpec... children) {
        return node("root", UiNodeType.ROW, UiStyle.builder().gap(5).build(), Map.of(), children);
    }

    private static void layout(UiLayoutEngine engine, UiNode root) {
        engine.layout(root, null, 2, 3, 400, 200);
    }

    private static void compareGeometry(UiNode expected, UiNode actual) {
        assertEquals(expected.key(), actual.key());
        assertEquals(expected.bounds(), actual.bounds());
        assertEquals(expected.measuredWidth(), actual.measuredWidth());
        assertEquals(expected.measuredHeight(), actual.measuredHeight());
        assertEquals(expected.state().contentWidth(), actual.state().contentWidth());
        assertEquals(expected.state().contentHeight(), actual.state().contentHeight());
        assertEquals(expected.children().size(), actual.children().size());
        for (int i = 0; i < expected.children().size(); i++) {
            compareGeometry(expected.children().get(i), actual.children().get(i));
        }
    }

    @Test
    void changedLeafDoesNotMeasureOrAssignLargeUnchangedSibling() {
        var fixed = UiStyle.builder().width(80).height(60).build();
        var left = panel("left", fixed, shape("changed", 10, 10, null));
        var many = new ArrayList<UiNodeSpec>();
        for (int i = 0; i < 1000; i++) many.add(shape("stable-" + i, 5, 5, null));
        var right = panel("right", fixed, many.toArray(UiNodeSpec[]::new));
        var before = row(left, right);
        var reconciler = new UiReconciler();
        var root = reconciler.reconcile(null, before);
        var engine = new UiLayoutEngine(new UiTextRenderer());
        layout(engine, root);
        assertEquals(1004, engine.measuredNodes());
        assertEquals(1004, engine.assignedNodes());
        layout(engine, root);
        assertEquals(0, engine.measuredNodes());
        assertEquals(0, engine.assignedNodes());

        var rightNode = root.children().get(1);
        var retainedBounds = rightNode.children().get(500).bounds();
        var after = row(panel("left", fixed, shape("changed", 20, 15, null)), right);
        assertSame(root, reconciler.reconcile(root, after));
        assertSame(rightNode, root.children().get(1));
        layout(engine, root);
        assertEquals(3, engine.measuredNodes());
        assertEquals(3, engine.assignedNodes());
        assertSame(retainedBounds, rightNode.children().get(500).bounds());
        var full = UiNode.fromSpec(after);
        layout(new UiLayoutEngine(new UiTextRenderer()), full);
        compareGeometry(full, root);
    }

    @Test
    void siblingRedistributionReorderAbsoluteAndViewportMatchFullLayout() {
        var a = shape("a", 30, 20, UiStyle.builder().grow(1).shrink(1).margin(2).build());
        var b = shape("b", 50, 25, UiStyle.builder().grow(2).shrink(1).build());
        var overlay = shape("overlay", 10, 10, UiStyle.builder().absolute(true).offsetRight(4).offsetBottom(3).build());
        var original = row(a, b, overlay);
        var reconciler = new UiReconciler();
        var root = reconciler.reconcile(null, original);
        var engine = new UiLayoutEngine(new UiTextRenderer());
        layout(engine, root);
        var aNode = root.children().getFirst();
        var bNode = root.children().get(1);
        var changed = row(b, shape("a", 90, 20, a.style()), overlay);
        assertSame(root, reconciler.reconcile(root, changed));
        assertSame(bNode, root.children().getFirst());
        assertSame(aNode, root.children().get(1));
        var full = UiNode.fromSpec(changed);
        var fullEngine = new UiLayoutEngine(new UiTextRenderer());
        for (float width : new float[]{400, 100, 40, 600, 600}) {
            engine.layout(root, null, -2, 6, width, 80);
            fullEngine.layout(full, null, -2, 6, width, 80);
            compareGeometry(full, root);
        }
        assertEquals(0, engine.measuredNodes());
        assertEquals(0, engine.assignedNodes());
    }

    @Test
    void dynamicSlotsScrollAndExternalBoundsInvalidateCorrectPhase() {
        var scroll = node("scroll", UiNodeType.SCROLL, UiStyle.builder().width(90).height(40).align(UiAlign.START).build(),
                Map.of(), shape("content", 20, 150, null));
        var stable = panel("stable", UiStyle.builder().width(70).height(50).build(), shape("child", 10, 10, null));
        var spec = row(scroll, stable);
        var reconciler = new UiReconciler();
        var root = reconciler.reconcile(null, spec);
        var engine = new UiLayoutEngine(new UiTextRenderer());
        var full = UiNode.fromSpec(spec);
        var fullEngine = new UiLayoutEngine(new UiTextRenderer());
        layout(engine, root);
        layout(fullEngine, full);
        var scrollNode = root.children().getFirst();
        var fullScroll = full.children().getFirst();
        var leaf = scrollNode.children().getFirst();
        var fullLeaf = fullScroll.children().getFirst();
        int slot = leaf.bindDynamicProperty("intrinsicWidth");
        assertTrue(leaf.patchIndexedInt(slot, 35));
        fullLeaf.patchIntProp("intrinsicWidth", 35);
        layout(engine, root);
        layout(fullEngine, full);
        assertEquals(3, engine.measuredNodes());
        compareGeometry(full, root);
        scrollNode.state().setScroll(0, 12);
        fullScroll.state().setScroll(0, 12);
        layout(engine, root);
        layout(fullEngine, full);
        assertEquals(0, engine.measuredNodes());
        assertEquals(3, engine.assignedNodes());
        compareGeometry(full, root);

        var old = leaf.bounds();
        leaf.setBounds(new UiBounds(123, 456, 1, 1));
        layout(engine, root);
        assertEquals(0, engine.measuredNodes());
        assertEquals(old, leaf.bounds());
        assertTrue(leaf.patchProps(Map.of("intrinsicHeight", 180f)));
        fullLeaf.patchProps(Map.of("intrinsicHeight", 180f));
        layout(engine, root);
        layout(fullEngine, full);
        compareGeometry(full, root);
        assertEquals(3, engine.measuredNodes());
    }

    @Test
    void rejectedReconciliationDoesNotPublishDirtyStateAndPaintIsClean() {
        var child = shape("a", 30, 20, null);
        var original = row(child);
        var reconciler = new UiReconciler();
        var root = reconciler.reconcile(null, original);
        var engine = new UiLayoutEngine(new UiTextRenderer());
        layout(engine, root);
        var before = root.children().getFirst().bounds();
        var changed = row(shape("a", 80, 20, null));
        try (var transaction = reconciler.begin(root, changed)) {
            assertFalse(root.measureDirty());
            assertFalse(root.assignmentDirty());
        }
        layout(engine, root);
        assertEquals(0, engine.measuredNodes());
        assertEquals(0, engine.assignedNodes());
        assertSame(before, root.children().getFirst().bounds());
        var paint = row(shape("a", 30, 20, UiStyle.builder().backgroundColor(0xff112233).opacity(0.5f).build()));
        assertSame(root, reconciler.reconcile(root, paint));
        layout(engine, root);
        assertEquals(0, engine.measuredNodes());
        assertEquals(0, engine.assignedNodes());
        assertSame(root, reconciler.reconcile(root, changed));
        layout(engine, root);
        assertEquals(2, engine.measuredNodes());
        assertEquals(80f, root.children().getFirst().measuredWidth());
    }

    @Test
    void failedMeasureInvalidatesBaselineAndStructuralChangesStillMatchFullLayout() {
        var a = shape("a", 30, 20, null);
        var b = shape("b", 50, 25, null);
        var reconciler = new UiReconciler();
        var root = reconciler.reconcile(null, row(a, b));
        var engine = new UiLayoutEngine(new UiTextRenderer());
        layout(engine, root);
        var aNode = root.children().getFirst();
        var bNode = root.children().getLast();
        Number faulty = new Number() {
            @Override public int intValue() { throw new IllegalStateException("measure failure"); }
            @Override public long longValue() { return intValue(); }
            @Override public float floatValue() { return intValue(); }
            @Override public double doubleValue() { return intValue(); }
        };
        assertTrue(aNode.patchProp("intrinsicWidth", faulty));
        assertThrows(IllegalStateException.class, () -> layout(engine, root));
        assertTrue(aNode.patchFloatProp("intrinsicWidth", 30));
        layout(engine, root);
        assertEquals(3, engine.measuredNodes());
        assertEquals(3, engine.assignedNodes());
        var replacement = row(a, shape("new", 60, 10, null));
        reconciler.reconcile(root, replacement);
        assertSame(aNode, root.children().getFirst());
        assertNull(bNode.parent());
        layout(engine, root);
        assertEquals(2, engine.measuredNodes());
        var full = UiNode.fromSpec(replacement);
        layout(new UiLayoutEngine(new UiTextRenderer()), full);
        compareGeometry(full, root);
        engine.layout(null, null, 0, 0, 0, 0);
        layout(engine, root);
        assertEquals(3, engine.measuredNodes());
        assertEquals(3, engine.assignedNodes());
    }

    @Test
    void mutableRuntimeNumberCannotLeaveStaleMeasurementOnExplicitLayout() {
        var reconciler = new UiReconciler();
        var root = reconciler.reconcile(null, row(shape("mutable", 10, 10, null), shape("stable", 10, 10, null)));
        var engine = new UiLayoutEngine(new UiTextRenderer());
        layout(engine, root);
        var leaf = root.children().getFirst();
        var value = new java.util.concurrent.atomic.AtomicInteger(20);
        assertTrue(leaf.patchProp("intrinsicWidth", value));
        layout(engine, root);
        assertEquals(20f, leaf.measuredWidth());
        value.set(40);
        layout(engine, root);
        assertEquals(40f, leaf.measuredWidth());
        assertEquals(2, engine.measuredNodes());
        assertTrue(leaf.patchIntProp("intrinsicWidth", 40));
        layout(engine, root);
        layout(engine, root);
        assertEquals(0, engine.measuredNodes());
        assertEquals(0, engine.assignedNodes());
    }
}
