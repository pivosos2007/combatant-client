/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.encoder.impl;

import combatant.client.render.engine.ui.material.UiPaint;
import combatant.client.render.engine.ui.material.UiPaintKind;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

final class UiBlurOpacityMaskTest {
    private final int[] corners = new int[4];

    @Test
    void solidMaskIgnoresRgbAndRetainsAlpha() {
        assertEquals(-1, pack(null));
        assertEquals(0x80808080, pack(UiPaint.solid(0x80123456)));
        assertEquals(0, pack(UiPaint.solid(0x00FFFFFF)));
    }

    @Test
    void independentCornersFollowClockwiseOrder() {
        assertEquals(0x104080FF, pack(UiPaint.corners(
                0x10FFFFFF, 0x40000000, 0x80112233, 0xFFFFFFFF)));
    }

    @Test
    void horizontalAndVerticalFadesUseUnpaddedBounds() {
        assertEquals(0x00FFFF00, pack(UiPaint.linear(0x00112233, 0xFFABCDEF, 0f, 0f)));
        assertEquals(0x0000FFFF, pack(UiPaint.linear(0x00112233, 0xFFABCDEF, 90f, 0f)));
    }

    @Test
    void texturePaintIsNotAnOpacityGradient() {
        UiPaint texture = new UiPaint(UiPaintKind.TEXTURE, 0, 0, 0, 0, 0f, 0f);
        assertThrows(IllegalArgumentException.class, () -> pack(texture));
    }

    @Test
    void shiftedAndNonfiniteLinearMasksAreRejectedInsteadOfApproximated() {
        assertThrows(IllegalArgumentException.class,
                () -> pack(UiPaint.linear(0x00112233, 0xFFABCDEF, 0f, 50f)));
        assertThrows(IllegalArgumentException.class,
                () -> pack(UiPaint.linear(0x00112233, 0xFFABCDEF, Float.NaN, 0f)));
        assertThrows(IllegalArgumentException.class,
                () -> pack(UiPaint.linear(0x00112233, 0xFFABCDEF, 0f, Float.POSITIVE_INFINITY)));
        assertThrows(IllegalArgumentException.class,
                () -> UiBlurEncoder.packOpacityMask(UiPaint.solid(-1), 0f, 40f, corners));
        assertThrows(IllegalArgumentException.class,
                () -> UiBlurEncoder.packOpacityMask(UiPaint.solid(-1), 100f, 40f, new int[3]));
    }

    private int pack(UiPaint paint) {
        return UiBlurEncoder.packOpacityMask(paint, 100f, 40f, corners);
    }
}
