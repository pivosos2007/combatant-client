/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.input;

import combatant.client.render.engine.text.RuntimeTextLayout.CaretLayout;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class UiVisualCaretNavigationTest {
    private static CaretLayout carets(int[] ends, float[] leading, float[] trailing, float width) throws Exception {
        var constructor = CaretLayout.class.getDeclaredConstructor(int[].class, float[].class, float[].class, float.class);
        constructor.setAccessible(true);
        return constructor.newInstance(ends, leading, trailing, width);
    }

    // abc followed by two RTL graphemes, then z. The logical boundary at offset 3
    // has two positions: x=30 at the trailing Latin edge, x=50 at the leading RTL edge.
    private static CaretLayout mixed() throws Exception {
        return carets(new int[]{1, 2, 3, 4, 5, 6}, new float[]{0, 10, 20, 50, 40, 50},
                new float[]{10, 20, 30, 40, 30, 60}, 60);
    }

    @Test void arrowsCrossBidiRunsInVisualOrderAndKeepSplitAffinity() throws Exception {
        var layout = mixed();
        var navigation = UiVisualCaretNavigation.build("abcאבz", layout);
        var hit = new CaretLayout.Hit(3, false);
        assertEquals(30f, layout.position(hit.offset(), hit.leadingAffinity()));
        hit = navigation.move(hit.offset(), hit.leadingAffinity(), 1);
        assertEquals(new CaretLayout.Hit(4, true), hit);
        assertEquals(40f, layout.position(hit.offset(), hit.leadingAffinity()));
        hit = navigation.move(hit.offset(), hit.leadingAffinity(), 1);
        assertEquals(new CaretLayout.Hit(3, true), hit);
        assertEquals(50f, layout.position(hit.offset(), hit.leadingAffinity()));
        hit = navigation.move(hit.offset(), hit.leadingAffinity(), -1);
        assertEquals(new CaretLayout.Hit(4, false), hit);
        hit = navigation.move(hit.offset(), hit.leadingAffinity(), -1);
        assertEquals(new CaretLayout.Hit(5, false), hit);
        assertEquals(30f, layout.position(hit.offset(), hit.leadingAffinity()));
    }

    @Test void singleRtlGraphemeCanMoveToTheOtherAffinityOfTheSameOffset() throws Exception {
        var layout = carets(new int[]{1, 2, 3}, new float[]{0, 20, 20},
                new float[]{10, 10, 30}, 30);
        var navigation = UiVisualCaretNavigation.build("aאz", layout);
        var hit = navigation.move(1, false, 1);
        assertEquals(new CaretLayout.Hit(1, true), hit);
        assertEquals(20f, layout.position(hit.offset(), hit.leadingAffinity()));
        assertEquals(new CaretLayout.Hit(2, false), navigation.move(hit.offset(), hit.leadingAffinity(), -1));
    }

    @Test void coincidentZeroWidthEdgesDoNotHideTheTraversedGrapheme() throws Exception {
        var layout = carets(new int[]{1, 2, 3}, new float[]{20, 10, 10},
                new float[]{10, 10, 0}, 20);
        var navigation = UiVisualCaretNavigation.build("אבג", layout);
        assertEquals(new CaretLayout.Hit(2, true), navigation.move(3, false, 1));
        assertEquals(new CaretLayout.Hit(1, false), navigation.move(0, true, -1));
    }

    @Test void rtlHomeEndAndSelectionCollapseUseVisualEndpoints() throws Exception {
        var layout = carets(new int[]{1, 2, 3}, new float[]{30, 20, 10}, new float[]{20, 10, 0}, 30);
        var navigation = UiVisualCaretNavigation.build("אבג", layout);
        assertEquals(new CaretLayout.Hit(3, false), navigation.boundary(-1));
        assertEquals(new CaretLayout.Hit(0, true), navigation.boundary(1));
        assertEquals(new CaretLayout.Hit(2, false), navigation.collapse(2, 0, -1));
        assertEquals(new CaretLayout.Hit(0, true), navigation.collapse(2, 0, 1));
        assertEquals(new CaretLayout.Hit(3, false), navigation.move(3, false, -1));
    }

    @Test void graphemeBoundariesAndDegenerateLayoutNeverInventOffsets() throws Exception {
        var layout = carets(new int[]{2, 3}, new float[]{0, 10}, new float[]{10, 20}, 20);
        var navigation = UiVisualCaretNavigation.build("a\u0301b", layout);
        assertEquals(2, navigation.move(0, false, 1).offset());
        assertEquals(3, navigation.move(2, false, 1).offset());
        var zero = carets(new int[]{1, 2}, new float[]{0, 0}, new float[]{0, 0}, 0);
        assertNull(UiVisualCaretNavigation.build("ab", zero).move(1, false, 1));
        var invalid = carets(new int[]{1}, new float[]{Float.NaN}, new float[]{0}, 0);
        assertNull(UiVisualCaretNavigation.build("a", invalid).boundary(-1));
    }

    @Test void viewportReusesShapingAndRejectsChangedDraft() throws Exception {
        try (var editor = new UiTextEditorSession("abcאבz", 0, 32, 4, 256, () -> true)) {
            editor.move(3, false);
            var viewport = new UiTextEditorGeometry.Viewport();
            var presentation = editor.presentation(UiTextComposition.EMPTY, null);
            var run = viewport.textRun(presentation);
            var layout = mixed();
            var geometry = viewport.layout(presentation, run, layout, 100, 1);
            var hit = viewport.visualHit(geometry, presentation, 1, false, true);
            var moved = editor.moveFromGeometry(presentation.draft(), hit.offset(), true, () -> true);
            viewport.moved(moved, hit.leadingAffinity());
            var next = editor.presentation(UiTextComposition.EMPTY, null);
            assertEquals(3, next.draft().anchor());
            assertEquals(4, next.draft().caret());
            assertSame(run, viewport.textRun(next));
            assertTrue(viewport.leadingAffinity(next));
            assertSame(layout, viewport.pointerLayout(next).caretLayout());
            assertNull(viewport.visualHit(geometry, presentation, 1, false, false));
            editor.insert("x");
            assertNull(viewport.pointerLayout(editor.presentation(UiTextComposition.EMPTY, null)));
        }
    }
}
