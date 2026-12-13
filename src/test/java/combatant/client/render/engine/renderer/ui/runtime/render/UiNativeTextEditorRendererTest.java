/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.render;

import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class UiNativeTextEditorRendererTest {
    @Test
    void contentOriginAndWidthUseTheSameLogicalPaddingDomain() {
        var style = UiStyle.builder().padding(3f, 4f, 7f, 2f).build();
        var viewport = UiNativeTextEditorRenderer.contentBounds(new UiBounds(10f, 20f, 100f, 24f), style);
        assertEquals(new UiBounds(13f, 24f, 90f, 18f), viewport);
        assertEquals(28f, UiNativeTextEditorRenderer.lineTop(viewport, 10f, "center"));
        assertEquals(24f, UiNativeTextEditorRenderer.lineTop(viewport, 10f, "top"));
        assertEquals(32f, UiNativeTextEditorRenderer.lineTop(viewport, 10f, "bottom"));
    }

    @Test
    void bandsAreClippedInLogicalSpaceBeforeRenderScale() {
        var viewport = new UiBounds(10f, 20f, 30f, 12f);
        var clipped = UiNativeTextEditorRenderer.clippedBand(viewport, -2f, 8f, 18f, 10f);
        assertEquals(new UiBounds(10f, 20f, 8f, 8f), clipped);
        assertEquals(new UiBounds(25f, 47f, 16f, 16f),
                new UiRenderTransform(5f, 7f, 2f).bounds(clipped));
        assertEquals(new UiBounds(39f, 30f, 1f, 2f),
                UiNativeTextEditorRenderer.clippedBand(viewport, 29f, 31f, 30f, 6f));
        assertSame(UiBounds.ZERO, UiNativeTextEditorRenderer.clippedBand(viewport, 30f, 32f, 20f, 8f));
        assertSame(UiBounds.ZERO, UiNativeTextEditorRenderer.clippedBand(viewport, -2f, -1f, 20f, 8f));
    }

    @Test
    void invalidOrEmptyViewportDoesNotAdmitPaint() {
        assertFalse(UiNativeTextEditorRenderer.renderable(UiBounds.ZERO));
        assertFalse(UiNativeTextEditorRenderer.renderable(new UiBounds(Float.NaN, 0f, 10f, 10f)));
        assertFalse(UiNativeTextEditorRenderer.renderable(new UiBounds(Float.MAX_VALUE, 0f, Float.MAX_VALUE, 10f)));
        var viewport = new UiBounds(10f, 20f, 30f, 12f);
        assertSame(UiBounds.ZERO, UiNativeTextEditorRenderer.clippedBand(viewport, Float.NaN, 8f, 20f, 8f));
        assertSame(UiBounds.ZERO, UiNativeTextEditorRenderer.clippedBand(viewport, 0f, 8f, 20f, 0f));
    }
}
