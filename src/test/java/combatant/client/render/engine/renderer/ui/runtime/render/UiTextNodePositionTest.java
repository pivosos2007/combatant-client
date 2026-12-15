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

import static org.junit.jupiter.api.Assertions.assertEquals;

final class UiTextNodePositionTest {
    private static final UiBounds BOUNDS = new UiBounds(10, 20, 100, 60);
    private static final UiStyle STYLE = UiStyle.builder().paddingTop(4).paddingBottom(8).build();

    @Test
    void localAlignmentUsesTotalLineBoxHeight() {
        var center = UiProps.of("verticalAlign", "center");
        var bottom = UiProps.of("verticalAlign", "bottom");
        assertEquals(24f, UiTextNodeRenderer.localTextY(BOUNDS, STYLE, 30, UiProps.EMPTY));
        assertEquals(43f, UiTextNodeRenderer.localTextY(BOUNDS, STYLE, 10, center));
        assertEquals(33f, UiTextNodeRenderer.localTextY(BOUNDS, STYLE, 30, center));
        assertEquals(42f, UiTextNodeRenderer.localTextY(BOUNDS, STYLE, 30, bottom));
    }

    @Test
    void overflowPreservesExistingAlignmentAndAliases() {
        assertEquals(18f, UiTextNodeRenderer.localTextY(BOUNDS, STYLE, 60, UiProps.of("verticalAlign", " MIDDLE ")));
        assertEquals(12f, UiTextNodeRenderer.localTextY(BOUNDS, STYLE, 60, UiProps.of("verticalAlign", "end")));
        assertEquals(24f, UiTextNodeRenderer.localTextY(BOUNDS, STYLE, 60, UiProps.of("verticalAlign", "unknown")));
    }

    @Test
    void paintOffsetIncludesMorphForEveryLine() {
        var props = new UiProps(java.util.Map.of("textOffsetY", 4f, "textMorphOffsetY", -12f));
        assertEquals(4f, UiTextNodeRenderer.paintOffsetY(props, 0f));
        assertEquals(-2f, UiTextNodeRenderer.paintOffsetY(props, .5f));
        assertEquals(-8f, UiTextNodeRenderer.paintOffsetY(props, 1f));
        assertEquals(0f, UiTextNodeRenderer.paintOffsetY(UiProps.EMPTY, 1f));
    }
}
