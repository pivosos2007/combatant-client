/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.render;

import combatant.client.render.engine.renderer.ui.runtime.core.UiEnvironment;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class UiReactiveVisualColorTest {
    private static final String[] HOT_PROPS = {
            "color", "tint", "fill", "stroke", "rippleColor", "shadowColor", "textGlowColor",
            "backgroundColor", "borderColor", "textColor", "iconColor", "gradientStartColor", "gradientEndColor"
    };

    private static UiNodeSpec node(String key, Map<String, ?> props) {
        return new UiNodeSpec(key, UiNodeType.PANEL, new UiProps(props), UiStyle.DEFAULT, "", List.of());
    }

    private static UiEnvironment reduced() {
        return UiEnvironment.EMPTY.with(UiEnvironment.REDUCED_MOTION, true);
    }

    @Test
    void reactiveColorLookupWorksForHotAndDynamicPropNames() {
        var runtime = new UiRuntime();
        try {
            runtime.setEnvironment(reduced());
            for (String prop : HOT_PROPS) {
                runtime.setTree(node("surface", Map.of(prop + "Reactive", Map.of(
                        "base", 0xff000000, "mix", 0xffffffff, "mixTerms", Map.of("hover", 1.0f)))));
                var surface = runtime.root();
                assertEquals(0xff000000, UiReactiveVisual.color(surface, prop, 0), prop);
                surface.state().setHovered(true);
                assertEquals(0xffffffff, UiReactiveVisual.color(surface, prop, 0), prop);
                surface.state().setHovered(false);
                assertEquals(0xff000000, UiReactiveVisual.color(surface, prop, 0), prop);
            }
            runtime.setTree(node("surface", Map.of("customPropReactive", Map.of(
                    "base", 0xff000000, "mix", 0xffffffff, "mixTerms", Map.of("hover", 1.0f)))));
            var dynamic = runtime.root();
            assertEquals(0xff000000, UiReactiveVisual.color(dynamic, "customProp", 0));
            dynamic.state().setHovered(true);
            assertEquals(0xffffffff, UiReactiveVisual.color(dynamic, "customProp", 0));
        } finally {
            runtime.releaseDocument();
        }
    }

    @Test
    void rawAndFallbackColorsPreserveExistingResolution() {
        var runtime = new UiRuntime();
        try {
            runtime.setEnvironment(reduced());
            runtime.setTree(node("surface", Map.of(
                    "color", "#ff0000",
                    "fill", 0x80112233,
                    "strokeReactive", Map.of("base", 0xff000000, "mix", 0xffffffff,
                            "mixTerms", Map.of("hover", 0.5f))
            )));
            var surface = runtime.root();
            assertEquals(0xFFFF0000, UiReactiveVisual.color(surface, "color", 0));
            assertEquals(0x80112233, UiReactiveVisual.color(surface, "fill", 0));
            assertEquals(0x12345678, UiReactiveVisual.color(surface, "missing", 0x12345678));
            assertEquals(0xff000000, UiReactiveVisual.color(surface, "stroke", 0));
            surface.state().setHovered(true);
            assertEquals(0xFF808080, UiReactiveVisual.color(surface, "stroke", 0));
            assertEquals(0x12345678, UiReactiveVisual.color(null, "color", 0x12345678));
            assertEquals(0x12345678, UiReactiveVisual.color(surface, "  ", 0x12345678));
        } finally {
            runtime.releaseDocument();
        }
    }

    @Test
    void nonSlotSignalsTrackStateValuesWithSharedNames() {
        var runtime = new UiRuntime();
        try {
            runtime.setEnvironment(reduced());
            runtime.setTree(node("surface", Map.of(
                    "stateValues", Map.of("selected", 1.0f, "checked", 0.5f),
                    "stateMotions", Map.of("selected", Map.of("durationMs", 250, "easing", "linear"))
            )));
            var surface = runtime.root();
            assertEquals(1.0f, UiReactiveVisual.signal(surface, "selected", 1L), 0.0f);
            assertEquals(0.5f, UiReactiveVisual.signal(surface, "checked", 1L), 0.0f);
            assertEquals(0.0f, UiReactiveVisual.signal(surface, "custom", 1L), 0.0f);
            assertEquals(0.0f, UiReactiveVisual.signal(surface, "   ", 1L), 0.0f);
        } finally {
            runtime.releaseDocument();
        }
    }
}
