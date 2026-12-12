/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.input;

import combatant.client.input.event.TextCompositionEvent;
import combatant.client.config.values.StringValue;
import combatant.client.render.engine.renderer.ui.runtime.action.UiSettingBinding;
import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import combatant.client.runtime.OwnerScope;
import combatant.client.render.engine.text.RuntimeTextLayout;
import combatant.client.render.engine.text.TextRenderer;
import org.junit.jupiter.api.Test;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class UiTextEditorGeometryTest {
    // Use the real native prefix caret contract with deterministic logical advances, no GPU.
    private static RuntimeTextLayout.CaretLayout shape(String text) {
        var renderer = (TextRenderer) Proxy.newProxyInstance(TextRenderer.class.getClassLoader(),
                new Class<?>[] {TextRenderer.class}, (proxy, method, args) -> {
                    if (method.getName().equals("isBuilding")) return true;
                    if (method.getName().equals("getWidth")) return ((Integer) args[1]) * 10.0;
                    if (method.isDefault()) return InvocationHandler.invokeDefault(proxy, method, args);
                    throw new AssertionError(method.getName());
                });
        return RuntimeTextLayout.carets(renderer, text, 1);
    }

    @Test void viewportTracksCaretAndClipsSelectionWithoutReshaping() {
        try (var editor = new UiTextEditorSession("abcd", 0, 32, 4, 256, () -> true)) {
            var viewport = new UiTextEditorGeometry.Viewport();
            var first = editor.presentation(UiTextComposition.EMPTY, null);
            var run = viewport.textRun(first);
            assertSame(first.draft().text(), run.text());
            var carets = shape(run.text());
            var geometry = viewport.layout(first, run, carets, 25, 1);
            assertEquals(16f, geometry.viewportOffset());
            assertEquals(24f, geometry.caretX());
            assertSame(geometry, viewport.layout(first, run, carets, 25, 1));
            editor.select(0, 3);
            var selected = editor.presentation(UiTextComposition.EMPTY, null);
            assertSame(run, viewport.textRun(selected));
            assertFalse(viewport.current(geometry, selected));
            var next = viewport.layout(selected, run, carets, 25, 1);
            var spans = new ArrayList<Float>();
            next.selection((left, right) -> { spans.add(left); spans.add(right); });
            assertEquals(List.of(0f, 14f), spans);
            assertEquals(2, next.hit(4).offset());
            editor.move(0, false);
            var home = editor.presentation(UiTextComposition.EMPTY, null);
            assertEquals(0f, viewport.layout(home, run, carets, 25, 1).viewportOffset());
        }
    }

    @Test void preeditReplacesSelectionOnlyForShapingAndProjectsFocusedBlock() {
        try (var editor = new UiTextEditorSession("abcde", 0, 32, 4, 256, () -> true)) {
            editor.select(4, 1);
            var viewport = new UiTextEditorGeometry.Viewport();
            var preedit = UiTextComposition.from(new TextCompositionEvent("xy", 1, List.of("x", "y"), 1, null));
            var presentation = editor.presentation(preedit, null);
            var run = viewport.textRun(presentation);
            assertEquals("axye", run.text());
            assertEquals("abcde", presentation.draft().text());
            var geometry = viewport.layout(presentation, run, shape(run.text()), 100, 1);
            assertEquals(20f, geometry.caretX());
            assertNull(geometry.hit(0));
            geometry.selection((a, b) -> fail("Preedit replaces the selection"));
            var spans = new ArrayList<Float>();
            geometry.focusedCompositionBlock((a, b) -> { spans.add(a); spans.add(b); });
            assertEquals(List.of(20f, 30f), spans);
            var malformed = UiTextComposition.from(new TextCompositionEvent("xy", 2, List.of("z"), 0, null));
            var changed = editor.presentation(malformed, null);
            assertSame(run, viewport.textRun(changed));
            viewport.layout(changed, run, shape(run.text()), 100, 1)
                    .focusedCompositionBlock((a, b) -> fail("Mismatched blocks"));
            var cleared = editor.presentation(UiTextComposition.EMPTY, null);
            assertNull(viewport.layout(cleared, run, shape(run.text()), 100, 1));
        }
    }

    @Test void pointerSelectionUsesExactDraftAndGraphemeBoundaries() {
        try (var editor = new UiTextEditorSession("a\u0301b", 0, 32, 4, 256, () -> true)) {
            var viewport = new UiTextEditorGeometry.Viewport();
            var first = editor.presentation(UiTextComposition.EMPTY, null);
            var run = viewport.textRun(first);
            var geometry = viewport.layout(first, run, shape(run.text()), 100, 1);
            assertNull(geometry.hit(Float.NaN));
            var hit = geometry.hit(12);
            assertEquals(2, hit.offset());
            assertNull(editor.moveFromGeometry(first.draft(), hit.offset(), true, () -> false));
            var moved = editor.moveFromGeometry(first.draft(), hit.offset(), true, () -> true);
            assertEquals(3, moved.anchor());
            assertEquals(2, moved.caret());
            viewport.moved(moved, hit.leadingAffinity());
            assertNull(editor.moveFromGeometry(first.draft(), 0, false, () -> true));
            assertFalse(viewport.current(geometry, first));
        }
    }
    @Test void dragScrollIsBoundedAndDoesNotSnapBackBetweenClusters() {
        try (var editor = new UiTextEditorSession("abcdefghij", 0, 32, 4, 256, () -> true)) {
            editor.move(0, false);
            var viewport = new UiTextEditorGeometry.Viewport();
            var first = editor.presentation(UiTextComposition.EMPTY, null);
            var run = viewport.textRun(first);
            var geometry = viewport.layout(first, run, shape(run.text()), 25, 1);
            var hit = viewport.dragHit(geometry, 35, 10_000_000L);
            assertEquals(1.6f, hit.offset(), 0.0001f);
            var moved = editor.moveFromGeometry(first.draft(), hit.hit().offset(), true, () -> true);
            viewport.dragMoved(moved, hit);
            var next = editor.presentation(UiTextComposition.EMPTY, null);
            var retained = viewport.pointerLayout(next);
            assertEquals(1.6f, retained.viewportOffset(), 0.0001f);
            assertSame(run, retained.run());
            assertNull(viewport.dragHit(geometry, 35, 1));
            var step = viewport.dragHit(retained, 1000, Long.MAX_VALUE);
            assertTrue(step.offset() <= retained.viewportOffset() + 60.001f);
            assertEquals(0f, UiTextEditorGeometry.dragOffset(1, -100, 100, 25, 1, Long.MAX_VALUE));
            assertEquals(76f, UiTextEditorGeometry.dragOffset(75, 100, 100, 25, 1, Long.MAX_VALUE));
            assertEquals(2f, UiTextEditorGeometry.dragOffset(2, 10, 100, 25, 1, Long.MAX_VALUE));
            viewport.endDrag();
            assertNotNull(viewport.pointerLayout(next));
            editor.insert("x");
            assertNull(viewport.pointerLayout(editor.presentation(UiTextComposition.EMPTY, null)));
        }
    }
    @Test void wordAndLineSelectionRequireCurrentDraftAndPreserveDirectedSeed() {
        try (var editor = new UiTextEditorSession("one two three", 0, 32, 4, 256, () -> true)) {
            var initial = editor.snapshot();
            assertNull(editor.selectFromGeometry(initial, 5, false, true, 2, null, () -> false));
            var word = editor.selectFromGeometry(initial, 5, false, true, 2, null, () -> true);
            assertEquals(4, word.anchor()); assertEquals(7, word.caret());
            var seed = new combatant.client.util.text.TextEditBuffer.WordRange(4, 7);
            var left = editor.selectFromGeometry(word, 1, true, true, 2, seed, () -> true);
            assertEquals(7, left.anchor()); assertEquals(0, left.caret());
            assertNull(editor.selectFromGeometry(word, 10, true, true, 2, seed, () -> true));
            var all = editor.selectFromGeometry(left, 1, false, true, 3, null, () -> true);
            assertEquals(0, all.anchor()); assertEquals(13, all.caret());
            assertFalse(all.canUndo());
        }
    }

    @Test void exactNativePressPermitsFirstTextClaimAndConsumesOnlyPrimaryRelease() {
        var runtime = new UiRuntime();
        try (var owner = new OwnerScope(UiTextEditorGeometryTest.class, OwnerScope.Lifetime.DOCUMENT, () -> true)) {
            runtime.setTree(new UiNodeSpec("@component:6:Editor:1:a:", UiNodeType.BUTTON, UiProps.EMPTY,
                    UiStyle.DEFAULT, "", Map.of("click", "@mounted.edit"), Map.of(), List.of()));
            var node = runtime.root();
            node.setBounds(new UiBounds(0, 0, 100, 100));
            var identity = node.componentIdentities().getFirst();
            var model = new StringValue("name", "draft");
            var binding = UiSettingBinding.open(identity.owner(), model, String.class, () -> true, () -> true);
            var spec = UiNativeTextEditorSpec.forScalar(runtime.actions(), binding, 64, 4, 256);
            var scope = runtime.actions().scoped(identity.owner());
            scope.registerMounted(identity, "edit", UiControlEvent.class, ref -> ref.argument().isEmpty(),
                    (context, event) -> { fail("Native primary input must not reach the authored action"); return false; });
            scope.attachMountedControl(identity, "edit", new UiControlLifecycle() {
                @Override public boolean dragEnabled() { return false; }
                @Override public boolean keyboardEnabled() { return true; }
                @Override public boolean textEnabled() { return true; }
                @Override public UiNativeTextEditorSpec nativeTextEditor() { return spec; }
                @Override public boolean canBeginDrag() { return false; }
                @Override public void cancel() { }
                @Override public boolean pump() { return false; }
            });
            var input = runtime.input();
            var host = input.attachCombatantInput(owner, () -> true);
            assertTrue(input.pointerDown(node, new UiPointerEvent(10, 10, 0)));
            assertTrue(host.nativePointerPending(node));
            var captured = input.captureFocusedTarget(true);
            assertNotNull(captured);
            assertSame(input.state().pressedRegistration(), captured.capture());
            assertFalse(input.pointerUp(node, new UiPointerEvent(10, 10, 1)));
            assertTrue(host.nativePointerPending(node));
            assertTrue(input.pointerUp(node, new UiPointerEvent(150, 10, 0)));
            assertFalse(host.nativePointerPending(node));
            assertNull(input.state().pressedNode());
            assertTrue(input.pointerDown(node, new UiPointerEvent(10, 10, 0)));
            input.cancelPointer();
            assertFalse(host.nativePointerPending(node));
            assertNull(input.state().pressedNode());
            assertEquals(0L, model.revision());
        } finally { runtime.releaseDocument(); }
    }
}
