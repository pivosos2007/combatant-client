/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.render;

import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class UiReactiveVisualTest {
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
