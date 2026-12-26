/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.render;

import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import org.junit.jupiter.api.Test;

import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class UiTextNodeNormalizationTest {
    private static final UiBounds BOUNDS = new UiBounds(10, 20, 100, 60);
    private static final UiStyle STYLE = UiStyle.builder().paddingTop(4).paddingBottom(8).build();

    @Test
    void verticalAlignmentMatchesLegacyTrimAndLowercase() {
        String[] values = {
                "top", "TOP", " Top ", "\tTOP\n",
                "center", " CENTER ", "Center", "middle", " MIDDLE ", "Middle",
                "bottom", " BOTTOM ", "Bottom", "end", " END ", "End",
                "unknown", "", "   ", "centre", "middl", "midd le", "midd\u0130le", "\u00a0center"
        };
        for (String align : values) {
            UiProps props = UiProps.of("verticalAlign", align);
            float actual = UiTextNodeRenderer.localTextY(BOUNDS, STYLE, 10f, props);
            float expected = legacyLocalTextY(BOUNDS, STYLE, 10f, align);
            assertEquals(expected, actual, 0.0f, "align=" + align);
        }
        assertEquals(43f, UiTextNodeRenderer.localTextY(BOUNDS, STYLE, 10f, UiProps.of("verticalAlign", " CENTER ")), 0.0f);
        assertEquals(62f, UiTextNodeRenderer.localTextY(BOUNDS, STYLE, 10f, UiProps.of("verticalAlign", " END ")), 0.0f);
        assertEquals(24f, UiTextNodeRenderer.localTextY(BOUNDS, STYLE, 10f, UiProps.of("verticalAlign", " Centre ")), 0.0f);
    }

    @Test
    void coordinateSpaceMatchesLegacyTrimAndLowercase() {
        String[] values = {
                "local", "LOCAL", " Local ", "\tlocal\n",
                "bounds", "BOUNDS", " Bounds ", "\tbounds\n",
                "viewBox", "VIEWBOX", "localx", "bound", "", "   ",
                "bound\u017f", "loc\u0130l", "loca\u00a0l"
        };
        for (String value : values) {
            assertEquals(legacyIsLocal(value), UiTextNodeRenderer.isLocalCoordinateSpace(value), "value=" + value);
        }
        assertTrue(UiTextNodeRenderer.isLocalCoordinateSpace("local"));
        assertTrue(UiTextNodeRenderer.isLocalCoordinateSpace("  BoUnDs  "));
        assertFalse(UiTextNodeRenderer.isLocalCoordinateSpace("viewBox"));
        assertFalse(UiTextNodeRenderer.isLocalCoordinateSpace(null));
        assertFalse(UiTextNodeRenderer.isLocalCoordinateSpace("loc\u0130l"));
    }

    private static boolean legacyIsLocal(String value) {
        if (value == null) return false;
        String coordinateSpace = value.trim().toLowerCase();
        return coordinateSpace.equals("local") || coordinateSpace.equals("bounds");
    }

    private static float legacyLocalTextY(UiBounds bounds, UiStyle style, float textHeight, String rawAlign) {
        float contentHeight = Math.max(0.0f, bounds.height() - style.paddingTop() - style.paddingBottom());
        String align = rawAlign.trim().toLowerCase(Locale.ROOT);
        float free = contentHeight - textHeight;
        float offset = switch (align) {
            case "center", "middle" -> free * 0.5f;
            case "bottom", "end" -> free;
            default -> 0.0f;
        };
        return bounds.y() + style.paddingTop() + offset;
    }
}
