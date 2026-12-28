/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.render;

import combatant.client.render.engine.renderer.ui.runtime.core.UiEnvironment;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class UiReactiveVisualTest {
    @Test
    void customStateMotionsInterpolateAndHonorReducedMotion() {
        UiNode numericNode = UiNode.create(new UiNodeSpec(
                "num", UiNodeType.PANEL,
                new UiProps(Map.of("stateMotions", Map.of("hover", 100))),
                UiStyle.DEFAULT, "", List.of()));
        long t0 = 1_000_000_000L;
        assertEquals(0.0f, UiReactiveVisual.signal(numericNode, "hover", t0), 0.0001f);
        numericNode.state().setHovered(true);
        assertEquals(0.0f, UiReactiveVisual.signal(numericNode, "hover", t0 + 1_000_000L), 0.0001f);
        float mid = UiReactiveVisual.signal(numericNode, "hover", t0 + 51_000_000L);
        assertTrue(mid > 0.0f && mid < 1.0f, "expected mid-transition value, got " + mid);
        assertEquals(1.0f, UiReactiveVisual.signal(numericNode, "hover", t0 + 120_000_000L), 0.0001f);

        UiNode mapNode = UiNode.create(new UiNodeSpec(
                "map", UiNodeType.PANEL,
                new UiProps(Map.of("stateMotions", Map.of("customFlag", Map.of("durationMs", 200, "easing", "linear")),
                        "stateValues", Map.of("customFlag", 0.0f))),
                UiStyle.DEFAULT, "", List.of()));
        assertEquals(0.0f, UiReactiveVisual.signal(mapNode, "customFlag", t0), 0.0001f);
        mapNode.patchProp("stateValues", Map.of("customFlag", 1.0f));
        assertEquals(0.0f, UiReactiveVisual.signal(mapNode, "customFlag", t0 + 1_000_000L), 0.0001f);
        assertEquals(0.5f, UiReactiveVisual.signal(mapNode, "customFlag", t0 + 101_000_000L), 0.05f);
        assertEquals(1.0f, UiReactiveVisual.signal(mapNode, "customFlag", t0 + 250_000_000L), 0.0001f);

        UiNode reduced = UiNode.create(new UiNodeSpec(
                "reduced", UiNodeType.PANEL,
                new UiProps(Map.of("stateMotions", Map.of("hover", Map.of("duration", 400)))),
                UiStyle.DEFAULT, "", List.of()));
        reduced.refreshEnvironmentTree(UiEnvironment.EMPTY.with(UiEnvironment.REDUCED_MOTION, true), true);
        reduced.state().setHovered(true);
        assertEquals(1.0f, UiReactiveVisual.signal(reduced, "hover", t0), 0.0001f);
    }

    @Test
    void zeroMixAmountPreservesBaseWithoutEvaluatingMixColorAndAlphaClamps() {
        int base = 0xAA102030;
        UiNode node = UiNode.create(new UiNodeSpec(
                "color", UiNodeType.PANEL,
                new UiProps(Map.of(
                        "color", base,
                        "colorReactive", Map.of(
                                "mix", "not-a-color",
                                "mixBase", 0.0f,
                                "mixTerms", Map.of("hover", 1.0f),
                                "alphaBase", 0.5f,
                                "alphaTerms", Map.of("hover", 2.0f)
                        )
                )),
                UiStyle.DEFAULT, "", List.of()));
        // When idle (hover == 0), mix amount is 0 -> exact base RGB preserved, alpha set to 0.5.
        int idle = UiReactiveVisual.color(node, "color", 0);
        assertEquals(0x80102030, idle);

        // With positive mixAmount and valid mix target, RGB blends while preserving base alpha prior to alphaTerms.
        UiNode mixNode = UiNode.create(new UiNodeSpec(
                "mix", UiNodeType.PANEL,
                new UiProps(Map.of(
                        "color", 0x80000000,
                        "colorReactive", Map.of(
                                "mix", 0xFFFFFFFF,
                                "mixBase", 0.5f,
                                "alphaBase", 1.5f
                        )
                )),
                UiStyle.DEFAULT, "", List.of()));
        int mixed = UiReactiveVisual.color(mixNode, "color", 0);
        assertEquals(0xFF808080, mixed);
    }

    @Test
    void numberComposesBaseTermsAndClamps() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(new UiNodeSpec("root", combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType.PANEL,
                    new UiProps(Map.of(
                            "stateValues", Map.of("emphasized", 0.6f),
                            "emphasizedReactive", Map.of(
                                    "base", 0.25f,
                                    "terms", Map.of("emphasized", 1f)))),
                    UiStyle.DEFAULT, "", java.util.List.of()));
            var node = runtime.root();
            assertEquals(0.85f, UiReactiveVisual.number(node, "emphasized", 0f), 1e-4f);

            node.patchProp("emphasizedReactive", Map.of(
                    "base", 1.5f, "terms", Map.of("emphasized", 1f)));
            assertEquals(1f, UiReactiveVisual.number(node, "emphasized", 0f), 1e-4f);

            node.patchProp("emphasizedReactive", Map.of(
                    "base", 0.4f, "terms", Map.of("emphasized", -2f)));
            assertEquals(0f, UiReactiveVisual.number(node, "emphasized", 0f), 1e-4f);

            node.patchProp("emphasizedReactive", null);
            node.patchFloatProp("emphasized", 0.7f);
            assertEquals(0.7f, UiReactiveVisual.number(node, "emphasized", 0f), 1e-4f);
        } finally {
            runtime.releaseDocument();
        }
    }
}
