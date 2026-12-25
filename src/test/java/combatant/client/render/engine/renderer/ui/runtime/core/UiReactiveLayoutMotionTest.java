/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.core;

import combatant.client.render.engine.renderer.ui.runtime.render.UiReactiveVisual;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import combatant.client.runtime.animation.easing.Easing;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class UiReactiveLayoutMotionTest {
    private static UiNodeSpec node(String key, UiNodeType type, Map<String, ?> props, UiNodeSpec... children) {
        return new UiNodeSpec(key, type, new UiProps(props), UiStyle.DEFAULT, "", List.of(children));
    }

    @Test
    void layoutMotionMarksInFlightRetargetsAndSettlesWithoutStayingDirty() {
        var state = new UiState();
        long t = 1_000_000_000L;
        assertEquals(0f, state.layoutMotion("depth:test", 0f, 400, Easing.LINEAR, t), 1e-6f);
        assertFalse(state.takeLayoutMotionActive(), "first settled sample requests no frame");
        assertEquals(0f, state.layoutMotion("depth:test", 1f, 400, Easing.LINEAR, t + 1), 1e-4f);
        assertTrue(state.takeLayoutMotionActive(), "retarget requests a layout frame");
        float middle = state.layoutMotion("depth:test", 1f, 400, Easing.LINEAR, t + 200_000_001L);
        assertTrue(middle > 0.45f && middle < 0.55f, "midpoint follows native tween: " + middle);
        assertTrue(state.takeLayoutMotionActive(), "in-flight motion requests another frame");
        assertEquals(1f, state.layoutMotion("depth:test", 1f, 400, Easing.LINEAR, t + 500_000_000L), 1e-5f);
        state.layoutMotion("depth:test", 1f, 400, Easing.LINEAR, t + 510_000_000L);
        assertFalse(state.takeLayoutMotionActive(), "settled target stops requesting layout");
    }

    @Test
    void retainedProgressSignalDrivesSignalAndOpacityWithoutJavaPerFrameState() {
        Map<String, Object> values = new HashMap<>();
        values.put("depthProgress", 0f);
        var root = node("root", UiNodeType.ROOT,
                Map.of("opacityReactive", Map.of("base", 0f, "terms", Map.of("depthProgress", 1f)), "stateValues", values,
                        "stateMotions", Map.of("depthProgress", Map.of("durationMs", 400L, "easing", "linear"))));
        var runtime = new UiRuntime();
        try {
            runtime.setTree(root);
            UiNode node = runtime.root();
            assertEquals(0f, UiReactiveVisual.target(node, "depthProgress"), 1e-6f);
            assertEquals(0f, UiReactiveVisual.opacity(node), 1e-6f, "opacity respects retained base and terms");
            long start = System.nanoTime();
            assertEquals(0f, UiReactiveVisual.signal(node, "depthProgress", start), 1e-6f);
            node.patchProps(Map.of("stateValues", Map.of("depthProgress", 1f)));
            assertEquals(0f, UiReactiveVisual.signal(node, "depthProgress", start + 1), 1e-4f);
            float middle = UiReactiveVisual.signal(node, "depthProgress", start + 200_000_001L);
            assertTrue(middle > 0.45f && middle < 0.55f, "retained signal interpolates: " + middle);
            assertEquals(1f, UiReactiveVisual.signal(node, "depthProgress", start + 500_000_000L), 1e-5f);
        } finally {
            runtime.releaseDocument();
        }

        Map<String, Object> terms = Map.of("base", 0f, "terms", Map.of("depthProgress", 1f));
        var valuesOn = new HashMap<String, Object>();
        valuesOn.put("depthProgress", 1f);
        var onRuntime = new UiRuntime();
        try {
            onRuntime.setTree(node("root", UiNodeType.ROOT,
                    Map.of("opacityReactive", terms, "stateValues", valuesOn)));
            assertEquals(1f, UiReactiveVisual.opacity(onRuntime.root()), 1e-6f);
        } finally {
            onRuntime.releaseDocument();
        }
    }

    @Test
    void depthLayoutPropertiesInvalidateLayoutOnlyOnDepthStacks() {
        var before = node("stack", UiNodeType.STACK, Map.of("depthStack", true, "depthGap", 12f));
        var after = node("stack", UiNodeType.STACK, Map.of("depthStack", true, "depthGap", 16f));
        assertTrue(UiPropLayoutDependency.requiresLayoutForReplacement(UiNodeType.STACK,
                before.props(), after.props()));
        assertTrue(UiPropLayoutDependency.affectsLayout(UiNodeType.STACK, "depthGap"));
        assertTrue(UiPropLayoutDependency.affectsLayout(UiNodeType.STACK, "stateValues"));
        assertFalse(UiPropLayoutDependency.affectsLayout(UiNodeType.PANEL, "depthGap"));
        var stack = node("stack", UiNodeType.STACK, Map.of("depthStack", true, "depthGap", 12f));
        var runtime = new UiRuntime();
        try {
            runtime.setTree(stack);
            runtime.root().finishMeasurement();
            runtime.root().finishAssignment();
            runtime.root().patchProps(Map.of("depthGap", 16f));
            assertTrue(runtime.root().measureDirty(), "depth gap changes request relayout");
        } finally {
            runtime.releaseDocument();
        }
        assertTrue(UiPropLayoutDependency.requiresLayout(UiNodeType.STACK, before.props(),
                Map.of("depthGap", 16f)));
    }
}
