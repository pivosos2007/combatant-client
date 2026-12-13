/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.core;

import combatant.client.render.engine.renderer.ui.runtime.animation.UiEasing;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import combatant.client.render.engine.renderer.ui.runtime.style.UiOverflow;
import combatant.client.render.engine.renderer.ui.runtime.layout.UiScrollRuntime;
import combatant.client.runtime.animation.easing.Easing;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class UiMotionSlotTest {
    private static final long MS = 1_000_000L;

    private static float nativeMotion(UiState state, UiMotionSlot slot, float target, long ms) {
        return state.motion(slot, target, 1000, Easing.LINEAR, ms * MS);
    }

    private static float authoredMotion(UiState state, String name, float target, long ms) {
        return state.motion(name, target, 1000, UiEasing.LINEAR, ms * MS);
    }

    @Test void typedAndAuthoredIngressShareOnePlayback() {
        var state = new UiState();
        try {
            assertEquals(0f, authoredMotion(state, "reactive:hover", 0f, 0));
            assertEquals(0f, nativeMotion(state, UiMotionSlot.REACTIVE_HOVER, 1f, 10));
            assertEquals(0.5f, authoredMotion(state, "reactive:hover", 1f, 510));
            assertEquals(0.5f, nativeMotion(state, UiMotionSlot.REACTIVE_HOVER, 1f, 510));
            assertEquals(1f, authoredMotion(state, "reactive:hover", 1f, 1010));
        } finally { state.retireMotion(); }
    }

    @Test void authoredAliasesAndCustomNamesDoNotCollide() {
        var state = new UiState();
        try {
            assertEquals(0f, nativeMotion(state, UiMotionSlot.REACTIVE_HOVER, 0f, 0));
            assertEquals(1f, authoredMotion(state, "reactive:hovered", 1f, 0));
            assertEquals(0.25f, authoredMotion(state, "reactive:custom", 0.25f, 0));
            assertEquals(0f, nativeMotion(state, UiMotionSlot.REACTIVE_HOVER, 1f, 10));
            assertEquals(0.5f, nativeMotion(state, UiMotionSlot.REACTIVE_HOVER, 1f, 510));
            assertEquals(1f, nativeMotion(state, UiMotionSlot.REACTIVE_HOVERED, 1f, 510));
            assertEquals(0.25f, authoredMotion(state, "reactive:custom", 0.25f, 510));
        } finally { state.retireMotion(); }
    }

    @Test void typedAndDynamicTracksRetireWithNativeChild() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(node("root", node("child")));
            var root = runtime.root().state();
            var child = runtime.root().children().getFirst().state();
            var slot = UiMotionSlot.SCROLLBAR_VISIBLE;
            nativeMotion(root, slot, 0f, 0);
            nativeMotion(child, slot, 0f, 0);
            authoredMotion(child, "reactive:custom", 0f, 0);
            nativeMotion(root, slot, 1f, 10);
            nativeMotion(child, slot, 1f, 10);
            authoredMotion(child, "reactive:custom", 1f, 10);
            runtime.setTree(node("root"));
            assertEquals(1f, nativeMotion(child, slot, 1f, 510));
            assertEquals(1f, authoredMotion(child, "reactive:custom", 1f, 510));
            assertEquals(0.5f, nativeMotion(root, slot, 1f, 510));
            runtime.setTree(node("root", node("child")));
            var replacement = runtime.root().children().getFirst().state();
            assertNotSame(child, replacement);
            assertEquals(0f, nativeMotion(replacement, slot, 0f, 510));
        } finally { runtime.releaseDocument(); }
    }

    @Test void reactiveNativeLookupKeepsExactAuthoredIdentity() {
        for (String name : List.of("hover", "hovered", "press", "pressed", "focus", "focused",
                "focusVisible", "focus-visible")) {
            assertSame(UiMotionSlot.forName("reactive:" + name), UiMotionSlot.forReactiveName(name));
        }
        assertNull(UiMotionSlot.forReactiveName("custom"));
        assertNull(UiMotionSlot.forReactiveName(null));
        assertNotSame(UiMotionSlot.forReactiveName("hover"), UiMotionSlot.forReactiveName("hovered"));
    }

    @Test void paintSignalsDoNotDirtyLayoutButScrollChangesDirtyAssignmentOnly() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(new UiNodeSpec("root", UiNodeType.SCROLL, UiProps.EMPTY,
                    UiStyle.builder().overflow(UiOverflow.SCROLL_Y).build(), "", List.of()));
            var root = runtime.root();
            var state = root.state();
            root.setBounds(new UiBounds(0, 0, 100, 100));
            state.setContentSize(100, 200);
            root.finishMeasurement();
            root.finishAssignment();
            nativeMotion(state, UiMotionSlot.REACTIVE_HOVER, 0f, 0);
            nativeMotion(state, UiMotionSlot.REACTIVE_HOVER, 1f, 10);
            assertEquals(0.5f, nativeMotion(state, UiMotionSlot.REACTIVE_HOVER, 1f, 510));
            assertFalse(root.measureDirty());
            assertFalse(root.assignmentDirty());
            state.setTargetScroll(0, 50);
            assertFalse(UiScrollRuntime.tick(root, MS));
            assertTrue(UiScrollRuntime.tick(root, 11 * MS));
            assertEquals(10f, state.scrollY(), 0.0001f);
            assertFalse(root.measureDirty());
            assertTrue(root.assignmentDirty());
            root.finishAssignment();
            assertFalse(UiScrollRuntime.tick(root, 11 * MS));
            assertFalse(root.measureDirty());
            assertFalse(root.assignmentDirty());
        } finally { runtime.releaseDocument(); }
    }

    private static UiNodeSpec node(String key, UiNodeSpec... children) {
        return new UiNodeSpec(key, UiNodeType.PANEL, UiProps.EMPTY, UiStyle.DEFAULT, "", List.of(children));
    }
}
