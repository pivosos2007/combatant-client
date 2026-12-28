/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.core;

import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class UiDeclarativeAnimationTest {
    private static final long MS = 1_000_000L;

    private static Map<String, Object> tween(String property, double from, double to,
                                             double durationMs, double delayMs, Object easing) {
        return Map.of("kind", "tween", "property", property, "from", from, "to", to,
                "durationMs", durationMs, "delayMs", delayMs, "easing", easing,
                "iterations", 1, "direction", "normal", "fill", "both");
    }

    private static Map<String, Object> loop(String property, double from, double to, double durationMs) {
        return Map.of("kind", "tween", "property", property, "from", from, "to", to,
                "durationMs", durationMs, "delayMs", 0, "easing", "LINEAR",
                "iterations", "infinite", "direction", "normal", "fill", "both");
    }

    private static UiNodeSpec animated(String key, double initial, Map<String, Object> animation) {
        return new UiNodeSpec(key, UiNodeType.PANEL,
                new UiProps(Map.of("runtimeOpacity", (float) initial, "paintTranslateY", 0f,
                        "paintScale", 1f, "phase", 0.25f, "animation", animation)),
                UiStyle.DEFAULT, "", List.of());
    }

    @Test
    void mountsTweensLoopsAndSpringsThroughTheSharedDriver() {
        var runtime = new UiRuntime();
        try {
            var spring = Map.<String, Object>of("kind", "spring", "property", "paintTranslateY",
                    "from", 12, "to", 0, "stiffness", 100, "damping", 12, "mass", 1,
                    "delayMs", 100, "restDelta", 0.001, "restSpeed", 0.001);
            Map<String, Object> animation = Map.of(
                    "id", "label:A",
                    "mount", List.of(
                            tween("runtimeOpacity", 0, 1, 200, 50, List.of(0.23, 1, 0.32, 1)),
                            spring,
                            Map.of("kind", "tween", "property", "paintScale", "from", 0.5, "to", 1,
                                    "durationMs", 100, "delayMs", 0, "easing", "OUT_CUBIC",
                                    "iterations", 1, "direction", "normal", "fill", "both")),
                    "loop", List.of(loop("phase", 0, 1, 6000)));
            runtime.setTree(animated("root", 0, animation));
            var node = runtime.root();

            runtime.advanceDeclarativeMotion(0);
            assertEquals(0f, node.props().number("runtimeOpacity", -1), 1e-6f);
            assertEquals(12f, node.props().number("paintTranslateY", -1), 1e-6f);
            assertEquals(0.5f, node.props().number("paintScale", -1), 1e-6f);

            runtime.advanceDeclarativeMotion(100 * MS);
            assertTrue(node.props().number("runtimeOpacity", -1) > 0f);
            assertEquals(12f, node.props().number("paintTranslateY", -1), 1e-6f);
            assertEquals(1f, node.props().number("paintScale", -1), 1e-4f);
            assertEquals(100f / 6000f, node.props().number("phase", -1), 1e-5f);

            runtime.advanceDeclarativeMotion(300 * MS);
            assertEquals(1f, node.props().number("runtimeOpacity", -1), 1e-5f);
            float springValue = node.props().number("paintTranslateY", -1);
            assertTrue(springValue > 0f && springValue < 12f);
            assertEquals(300f / 6000f, node.props().number("phase", -1), 1e-5f);

            runtime.advanceDeclarativeMotion(6000 * MS + 300 * MS);
            assertEquals(0.05f, node.props().number("phase", -1), 1e-4f);
        } finally {
            runtime.releaseDocument();
        }
    }

    @Test
    void reducedMotionSnapsMountAndFreezesLoops() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(animated("root", 0, Map.of(
                    "mount", List.of(tween("runtimeOpacity", 0, 1, 500, 100, "OUT_CUBIC")),
                    "loop", List.of(loop("phase", 0, 1, 6000)))));
            runtime.setEnvironment(UiEnvironment.EMPTY.with(UiEnvironment.REDUCED_MOTION, true));
            runtime.advanceDeclarativeMotion(0);
            var node = runtime.root();
            assertEquals(1f, node.props().number("runtimeOpacity", -1), 1e-6f);
            assertEquals(0f, node.props().number("phase", -1), 1e-6f);
            runtime.advanceDeclarativeMotion(2000 * MS);
            assertEquals(1f, node.props().number("runtimeOpacity", -1), 1e-6f);
            assertEquals(0f, node.props().number("phase", -1), 1e-6f);
        } finally {
            runtime.releaseDocument();
        }
    }

    @Test
    void descriptorIdRestartRetainsStableNodeAndWritesCurrentValue() {
        var runtime = new UiRuntime();
        try {
            Map<String, Object> first = Map.of("id", "label:A",
                    "mount", List.of(tween("runtimeOpacity", 0, 1, 200, 0, "LINEAR")));
            runtime.setTree(animated("root", 0, first));
            var node = runtime.root();
            runtime.advanceDeclarativeMotion(0);
            runtime.advanceDeclarativeMotion(100 * MS);
            assertEquals(0.5f, node.props().number("runtimeOpacity", -1), 1e-4f);

            Map<String, Object> second = Map.of("id", "label:B",
                    "mount", List.of(tween("runtimeOpacity", 0, 1, 200, 0, "LINEAR")));
            runtime.setTree(animated("root", 0, second));
            assertSame(node, runtime.root());
            runtime.advanceDeclarativeMotion(1000 * MS);
            assertEquals(0f, node.props().number("runtimeOpacity", -1), 1e-6f);
            runtime.advanceDeclarativeMotion(1100 * MS);
            assertEquals(0.5f, node.props().number("runtimeOpacity", -1), 1e-4f);
        } finally {
            runtime.releaseDocument();
        }
    }

    @Test
    void staleDescriptorReconcileAndInvalidTracksDoNotCrash() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(new UiNodeSpec("root", UiNodeType.PANEL,
                    new UiProps(Map.of("runtimeOpacity", 1f, "animation", Map.of(
                            "mount", List.of(Map.of("kind", "bad", "property", "runtimeOpacity")),
                            "loop", List.of(loop("runtimeOpacity", 1, 1, 100))))),
                    UiStyle.DEFAULT, "", List.of()));
            runtime.advanceDeclarativeMotion(0);
            runtime.advanceDeclarativeMotion(50 * MS);
            assertEquals(1f, runtime.root().props().number("runtimeOpacity", -1), 1e-6f);
            runtime.setTree(new UiNodeSpec("root", UiNodeType.PANEL,
                    new UiProps(Map.of("runtimeOpacity", 0.25f)), UiStyle.DEFAULT, "", List.of()));
            assertNull(runtime.root().props().get("animation"));
            runtime.advanceDeclarativeMotion(100 * MS);
            assertEquals(0.25f, runtime.root().props().number("runtimeOpacity", -1), 1e-6f);
        } finally {
            runtime.releaseDocument();
        }
    }
}
