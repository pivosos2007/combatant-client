/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.core;

import org.junit.jupiter.api.Test;
import combatant.client.render.engine.renderer.ui.runtime.reconcile.UiReconciler;
import combatant.client.render.engine.renderer.ui.runtime.reconcile.UiReconcileContext;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptObjectConverter;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class UiRuntimePropSlotsTest {
    @Test
    void replacingParentRemountsPreviouslyUnmountedSnapshotChildren() {
        var converter = new UiScriptObjectConverter();
        var child = converter.convert(Map.of("type", "text", "key", "child", "text", "stable"));
        var original = UiNodeSpec.fromDetachedSnapshot("parent", UiNodeType.PANEL, UiProps.EMPTY, null, "",
                null, Map.of(), Map.of(), List.of(child));
        var replacement = UiNodeSpec.fromDetachedSnapshot("parent", UiNodeType.ROW, UiProps.EMPTY, null, "",
                null, Map.of(), Map.of(), List.of(child));
        var reconciler = new UiReconciler();
        var first = reconciler.reconcile(null, original);
        var removed = new ArrayList<UiNode>();
        var mounted = new ArrayList<UiNode>();
        var context = new UiReconcileContext(new UiLifecycle() {
            @Override public void onUnmount(UiNode node) { removed.add(node); }
            @Override public void onMount(UiNode node) { mounted.add(node); }
        });
        var next = reconciler.reconcile(first, replacement, context);
        assertEquals(List.of(first.children().getFirst(), first), removed);
        assertNotSame(first.children().getFirst(), next.children().getFirst());
        assertEquals(List.of(next, next.children().getFirst()), mounted);
        assertEquals(0, context.stats().skippedSubtrees());
    }

    @Test
    void replacingAChildUnmountsItOnceAndPreservesTheOtherSnapshot() {
        var converter = new UiScriptObjectConverter();
        var fixed = converter.convert(Map.of("type", "text", "key", "fixed"));
        var changing = converter.convert(Map.of("type", "text", "key", "changing"));
        var root = UiNodeSpec.fromDetachedSnapshot("root", UiNodeType.PANEL, UiProps.EMPTY, null, "",
                null, Map.of(), Map.of(), List.of(changing, fixed));
        var replacement = UiNodeSpec.fromDetachedSnapshot("root", UiNodeType.PANEL, UiProps.EMPTY, null, "",
                null, Map.of(), Map.of(), List.of(converter.convert(Map.of("type", "panel", "key", "changing")), fixed));
        var reconciler = new UiReconciler();
        var current = reconciler.reconcile(null, root);
        var old = current.children().getFirst();
        var fixedNode = current.children().get(1);
        var removed = new ArrayList<UiNode>();
        var context = new UiReconcileContext(new UiLifecycle() {
            @Override public void onUnmount(UiNode node) { removed.add(node); }
        });
        var next = reconciler.reconcile(current, replacement, context);
        assertEquals(List.of(old), removed);
        assertSame(fixedNode, next.children().get(1));
        assertEquals(1, context.stats().skippedSubtrees());
    }

    @Test
    void dynamicPatchReusesNodeOwnedPropsWithoutTouchingSpec() {
        UiNodeSpec spec = UiNodeSpec.text("label", "initial", null);
        UiNode node = UiNode.create(spec);
        UiProps original = node.props();
        assertFalse(node.patchProps(Map.of("text", "initial")));
        assertSame(original, node.props());
        assertTrue(node.patchProps(Map.of("text", "first")));
        UiProps mutable = node.props();
        assertNotSame(original, mutable);
        Map<String, Object> storage = mutable.values();
        for (int i = 0; i < 100; i++) {
            assertTrue(node.patchProps(Map.of("text", "tick-" + i)));
            assertSame(mutable, node.props());
            assertSame(storage, node.props().values());
        }
        assertEquals("initial", original.string("text", ""));
        assertEquals("initial", spec.props().string("text", ""));
        assertEquals("tick-99", node.props().string("text", ""));
        assertFalse(node.patchProps(Map.of("text", "tick-99")));
    }

    @Test
    void firstPatchOfEmptyDeclarativePropsUsesMutablePreallocatedStorage() {
        UiNodeSpec spec = UiNodeSpec.root();
        UiNode node = UiNode.create(spec);
        assertSame(UiProps.EMPTY, node.props());

        assertTrue(node.patchProps(Map.of("text", "Speed", "value", 12.5f)));
        UiProps runtimeProps = node.props();
        Map<String, Object> storage = runtimeProps.values();
        assertNotSame(UiProps.EMPTY, runtimeProps);
        assertEquals("Speed", runtimeProps.string("text", ""));
        assertEquals(12.5f, runtimeProps.number("value", 0), 0.001f);
        assertFalse(UiProps.EMPTY.values().containsKey("text"));

        for (int i = 0; i < 100; i++) {
            assertTrue(node.patchProps(Map.of("value", (float) i)));
            assertSame(runtimeProps, node.props());
            assertSame(storage, node.props().values());
        }
        assertFalse(node.patchProps(Map.of("value", 99.0f)));
        assertEquals(99.0f, node.props().number("value", 0), 0.001f);
    }

    @Test
    void disablingViaPatchImmediatelyUpdatesInteractionState() {
        UiNode node = UiNode.create(UiNodeSpec.text("label", "ok", null));
        node.state().setHovered(true);
        node.state().setActive(true);
        node.state().setFocused(true);
        assertTrue(node.patchProps(Map.of("disabled", true)));
        assertTrue(node.state().disabled());
        assertFalse(node.state().hovered());
        assertFalse(node.state().active());
        assertFalse(node.state().focused());
        assertTrue(node.patchProps(Map.of("disabled", false)));
        assertFalse(node.state().disabled());
    }

    @Test
    void closingUncommittedReconciliationRestoresNodeStorageAndDefersLifecycle() {
        var converter = new UiScriptObjectConverter();
        var initial = converter.convert(Map.of("type", "panel", "key", "root", "children", List.of(
                Map.of("type", "text", "key", "label", "text", "before"),
                Map.of("type", "text", "key", "removed", "text", "old"))));
        var changed = converter.convert(Map.of("type", "panel", "key", "root", "children", List.of(
                Map.of("type", "text", "key", "label", "text", "after", "props", Map.of("disabled", true)),
                Map.of("type", "text", "key", "added", "text", "new"))));
        var reconciler = new UiReconciler();
        var root = reconciler.reconcile(null, initial);
        var label = root.children().getFirst();
        var removed = root.children().getLast();
        var children = root.children();
        var stats = reconciler.lastStats();
        label.patchProp("text", "live");
        UiProps live = label.props();
        label.state().setHovered(true);
        label.state().setActive(true);
        label.state().setFocused(true);
        label.state().setFocusVisible(true);
        label.state().setScroll(4, 12);
        var events = new ArrayList<String>();
        var context = new UiReconcileContext(new UiLifecycle() {
            @Override public void onMount(UiNode node) { events.add("mount:" + node.key()); }
            @Override public void onUpdate(UiNode node) { events.add("update:" + node.key()); }
            @Override public void onUnmount(UiNode node) { events.add("unmount:" + node.key()); }
        });
        try (var transaction = reconciler.begin(root, changed, context)) {
            assertSame(root, transaction.root());
            assertTrue(label.state().disabled());
            assertFalse(label.state().focused());
            assertEquals("added", root.children().getLast().key());
            assertTrue(events.isEmpty());
            assertSame(stats, reconciler.lastStats());
            assertThrows(IllegalStateException.class, () -> reconciler.begin(root, changed));
        }
        assertSame(children, root.children());
        assertEquals(List.of(label, removed), children);
        assertSame(root, label.parent());
        assertSame(live, label.props());
        assertEquals("live", label.props().string("text", ""));
        assertTrue(root.hasAppliedSnapshot(initial));
        assertTrue(label.hasAppliedSnapshot(initial.children().getFirst()));
        assertFalse(label.state().disabled());
        assertTrue(label.state().hovered());
        assertTrue(label.state().active());
        assertTrue(label.state().focused());
        assertTrue(label.state().focusVisible());
        assertEquals(12f, label.state().scrollY());
        assertSame(stats, reconciler.lastStats());
        assertTrue(events.isEmpty());

        try (var transaction = reconciler.begin(root, changed, context)) {
            transaction.commit();
        }
        assertEquals(List.of("update:root", "update:label", "mount:added", "unmount:removed"), events);
        assertTrue(root.hasAppliedSnapshot(changed));
        assertTrue(label.state().disabled());
    }

    @Test
    void runtimeRejectsLateNodeFailureWithoutChangingCommittedTreeOrIndex() {
        var converter = new UiScriptObjectConverter();
        var initial = converter.convert(Map.of("type", "panel", "key", "root", "children", List.of(
                Map.of("type", "text", "key", "label", "text", "before"),
                Map.of("type", "text", "key", "last", "text", "last"))));
        var runtime = new UiRuntime();
        runtime.setErrorPolicy(combatant.client.render.engine.renderer.ui.runtime.error.UiErrorPolicy.THROW);
        runtime.setTree(initial);
        var root = runtime.root();
        var label = root.children().getFirst();
        var last = root.children().getLast();
        var revision = runtime.treeRevision();
        var layoutRevision = runtime.layoutRevision();
        var tapeRevision = runtime.renderProgramRevision();
        var stats = runtime.lastDiffStats();
        label.patchProp("text", "live");
        UiProps live = label.props();
        label.state().setFocused(true);
        label.state().setFocusVisible(true);
        Map<String, Object> faultyStates = new java.util.AbstractMap<>() {
            @Override public Object get(Object key) { throw new IllegalStateException("late node failure"); }
            @Override public java.util.Set<Entry<String, Object>> entrySet() { return java.util.Set.of(); }
        };
        var failing = new UiNodeSpec("last", UiNodeType.TEXT, UiProps.of("stateValues", faultyStates),
                null, "", List.of());
        var changed = new UiNodeSpec("label", UiNodeType.TEXT, UiProps.of("disabled", true),
                null, "", List.of());
        var invalid = UiNodeSpec.panel("root", null, changed, failing);
        assertThrows(IllegalStateException.class, () -> runtime.setTree(invalid));
        assertSame(root, runtime.root());
        assertEquals(List.of(label, last), root.children());
        assertSame(live, label.props());
        assertFalse(label.state().disabled());
        assertTrue(label.state().focused());
        assertTrue(label.state().focusVisible());
        assertEquals(revision, runtime.treeRevision());
        assertEquals(layoutRevision, runtime.layoutRevision());
        assertEquals(tapeRevision, runtime.renderProgramRevision());
        assertSame(stats, runtime.lastDiffStats());
        assertEquals(List.of(label), runtime.nodesForDynamicPatch("label", "props"));
        assertEquals(List.of(last), runtime.nodesForDynamicPatch("last", "props"));
        assertFalse(runtime.diagnostics().counters().lastError().isBlank());
        runtime.setTree(initial);
        assertEquals(revision, runtime.treeRevision());
        assertSame(live, label.props());
        assertEquals("", runtime.diagnostics().counters().lastError());
    }

    @Test
    void childChangesDoNotReplaceRuntimePropsWhenDetachedAuthoredPropsAreEqual() {
        var converter = new UiScriptObjectConverter();
        var before = converter.convert(Map.of("type", "panel", "key", "root", "props", Map.of("value", 1),
                "children", List.of(Map.of("type", "text", "key", "label", "text", "before"))));
        var after = converter.convert(Map.of("type", "panel", "key", "root", "props", Map.of("value", 1),
                "children", List.of(Map.of("type", "text", "key", "label", "text", "after"))));
        var runtime = new UiRuntime();
        runtime.setTree(before);
        var root = runtime.root();
        var label = root.children().getFirst();
        int slot = root.bindDynamicProperty("value");
        assertTrue(root.patchIndexedInt(slot, 9));
        UiProps live = root.props();
        runtime.setTree(after);
        assertSame(root, runtime.root());
        assertSame(label, root.children().getFirst());
        assertSame(live, root.props());
        assertEquals(9f, root.props().number("value", 0));
        assertEquals("after", label.props().string("text", ""));
        assertTrue(root.patchIndexedInt(slot, 10));
        assertEquals(10f, root.props().number("value", 0));
    }

    private static UiNodeSpec snapshot(String key, UiNodeType type, Map<String, Object> props,
                                       UiStyle style, UiNodeSpec... children) {
        return UiNodeSpec.fromDetachedSnapshot(key, type, UiProps.fromDetachedSnapshot(props), style, "",
                null, Map.of(), Map.of(), List.of(children));
    }

    @Test
    void detachedPaintAndLayoutChangesRetainIndexAndOnlyCompileTapeWhenRequired() {
        var runtime = new UiRuntime();
        var style = UiStyle.builder().textColor(0xFF112233).build();
        var label = snapshot("label", UiNodeType.TEXT, Map.of("text", "before"), style);
        var marker = snapshot("marker", UiNodeType.PANEL, Map.of(), UiStyle.DEFAULT);
        runtime.setTree(snapshot("root", UiNodeType.PANEL, Map.of(), UiStyle.DEFAULT, label, marker));
        var root = runtime.root();
        var liveLabel = root.children().getFirst();
        var liveMarker = root.children().getLast();
        var index = runtime.nodesForDynamicPatch("label", "props");
        long tree = runtime.treeRevision(), layout = runtime.layoutRevision(), tape = runtime.renderProgramRevision();

        // The tape holds live node references, so text paint changes do not require new instructions.
        var painted = UiStyle.builder(style).textColor(0xFF445566).opacity(0.7f).build();
        label = snapshot("label", UiNodeType.TEXT, Map.of("text", "before", "runtimeOpacity", 0.8f), painted);
        runtime.setTree(snapshot("root", UiNodeType.PANEL, Map.of(), UiStyle.DEFAULT, label, marker));
        assertEquals(++tree, runtime.treeRevision());
        assertEquals(layout, runtime.layoutRevision());
        assertEquals(tape, runtime.renderProgramRevision());
        assertSame(index, runtime.nodesForDynamicPatch("label", "props"));
        assertSame(liveLabel, root.children().getFirst());
        assertEquals(0xFF445566, liveLabel.style().textColor().intValue());
        assertEquals(0.8f, liveLabel.props().number("runtimeOpacity", 1));
        assertFalse(runtime.lastDiffStats().topologyChanged());
        assertFalse(runtime.lastDiffStats().layoutChanged());
        assertFalse(runtime.lastDiffStats().renderProgramChanged());

        label = snapshot("label", UiNodeType.TEXT, Map.of("text", "longer text"), painted);
        runtime.setTree(snapshot("root", UiNodeType.PANEL, Map.of(), UiStyle.DEFAULT, label, marker));
        assertEquals(++tree, runtime.treeRevision());
        assertEquals(++layout, runtime.layoutRevision());
        assertEquals(tape, runtime.renderProgramRevision());
        assertSame(index, runtime.nodesForDynamicPatch("label", "props"));
        assertTrue(runtime.lastDiffStats().layoutChanged());
        assertFalse(runtime.lastDiffStats().renderProgramChanged());

        var clipped = UiStyle.builder(painted).clip(true).build();
        label = snapshot("label", UiNodeType.TEXT, Map.of("text", "longer text"), clipped);
        runtime.setTree(snapshot("root", UiNodeType.PANEL, Map.of(), UiStyle.DEFAULT, label, marker));
        assertEquals(++tree, runtime.treeRevision());
        assertEquals(layout, runtime.layoutRevision());
        assertEquals(++tape, runtime.renderProgramRevision());
        assertSame(index, runtime.nodesForDynamicPatch("label", "props"));
        assertTrue(runtime.lastDiffStats().renderProgramChanged());
        assertFalse(runtime.lastDiffStats().topologyChanged());

        // Same child identities, different order: key-index and ENTER/LEAVE order must update.
        runtime.setTree(snapshot("root", UiNodeType.PANEL, Map.of(), UiStyle.DEFAULT, marker, label));
        assertEquals(++tree, runtime.treeRevision());
        assertEquals(++layout, runtime.layoutRevision());
        assertEquals(++tape, runtime.renderProgramRevision());
        assertSame(liveMarker, root.children().getFirst());
        assertSame(liveLabel, root.children().getLast());
        assertNotSame(index, runtime.nodesForDynamicPatch("label", "props"));
        assertTrue(runtime.lastDiffStats().topologyChanged());
        assertEquals(1, runtime.lastDiffStats().changedChildLists());
        assertEquals(0, runtime.lastDiffStats().mounted());
        assertEquals(0, runtime.lastDiffStats().unmounted());
    }

    @Test
    void layoutInputsIncludeTextMetricsInsetsAndRemovedIntrinsicValues() {
        var base = UiStyle.DEFAULT;
        assertFalse(UiStyleLayoutDependency.requiresLayout(UiNodeType.TEXT, base,
                UiStyle.builder(base).backgroundColor(0xFF123456).opacity(0.25f).build()));
        assertTrue(UiStyleLayoutDependency.requiresLayout(UiNodeType.TEXT, base,
                UiStyle.builder(base).fontSize(base.fontSize() + 2).build()));
        assertTrue(UiStyleLayoutDependency.requiresLayout(UiNodeType.TEXT, base,
                UiStyle.builder(base).whiteSpace("normal").build()));
        assertTrue(UiStyleLayoutDependency.requiresLayout(UiNodeType.PANEL, base,
                UiStyle.builder(base).offsetX(3).absolute(true).build()));
        assertTrue(UiStyleLayoutDependency.requiresLayout(UiNodeType.ROW, base,
                UiStyle.builder(base).padding(1, 2, 3, 4).build()));
        assertTrue(UiPropLayoutDependency.requiresLayoutForReplacement(UiNodeType.IMAGE,
                UiProps.of("intrinsicWidth", 20), UiProps.EMPTY));
        assertTrue(UiPropLayoutDependency.requiresLayoutForReplacement(UiNodeType.TEXT,
                UiProps.of("text", "before"), UiProps.EMPTY));
        var mutable = new java.util.concurrent.atomic.AtomicInteger(20);
        var values = UiProps.of("intrinsicWidth", mutable);
        assertTrue(UiPropLayoutDependency.requiresLayoutForReplacement(UiNodeType.IMAGE, values, values));
        assertFalse(UiPropLayoutDependency.requiresLayoutForReplacement(UiNodeType.PANEL,
                UiProps.of("runtimeOpacity", 1f), UiProps.of("runtimeOpacity", 0.5f)));
    }

    @Test
    void mutableAuthoredTreeRemainsConservativeForLayoutButDoesNotRecompileStableTape() {
        var runtime = new UiRuntime();
        var spec = UiNodeSpec.panel("root", UiStyle.DEFAULT);
        runtime.setTree(spec);
        long layout = runtime.layoutRevision(), tape = runtime.renderProgramRevision();
        runtime.setTree(spec);
        assertEquals(layout + 1, runtime.layoutRevision());
        assertEquals(tape, runtime.renderProgramRevision());
        assertFalse(runtime.lastDiffStats().topologyChanged());
    }

    @Test
    void reconciliationReplacesSlotStorageWithNewSpec() {
        UiNode node = UiNode.create(UiNodeSpec.text("label", "original", null));
        node.patchProps(Map.of("text", "patched"));
        node.updateFromSpec(UiNodeSpec.text("label", "after-reconcile", null));
        assertEquals("after-reconcile", node.props().string("text", ""));
        assertTrue(node.patchProps(Map.of("text", "current")));
        assertEquals("current", node.props().string("text", ""));
    }
}
