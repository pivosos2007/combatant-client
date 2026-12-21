/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.mainmenu;

import combatant.client.render.engine.ui.geometry.UiShape;
import combatant.client.render.engine.ui.geometry.impl.UiPrimitive;

/** The moving face and lens stay inside the original navigation row's hit bounds. */
record MainMenuNavigationGeometry(UiPrimitive housing, UiPrimitive opening, UiPrimitive face, UiPrimitive socket,
                                  UiPrimitive lens, float centerX, float centerY,
                                  float stripWidth, float unit, float faceDrop, float response) {
    static MainMenuNavigationGeometry of(MainMenuShowroomLayout layout, int index, float hover) {
        float x = layout.navX(), y = layout.rowY(index);
        float w = layout.navWidth(), h = layout.rowHeight(), u = layout.unit();
        float response = Math.clamp(hover, 0f, 1f);
        float inset = 1.4f * u;
        float depth = 5.0f * u;
        float faceY = y + inset + depth * .58f * response;
        float faceHeight = h - depth - 2f * inset;
        float cy = faceY + faceHeight * .5f;
        float cx = x + 34f * u;
        float radius = Math.min(22f * u, faceHeight * .43f);
        return new MainMenuNavigationGeometry(
                directional(x, y, w, h, 9f * u, 2f * u),
                directional(x + inset, y + inset, w - 2f * inset, faceHeight, 8f * u, 1.5f * u),
                directional(x + inset, faceY, w - 2f * inset, faceHeight, 8f * u, 1.5f * u),
                hex(cx, cy, radius, 1.15f * u),
                hex(cx, cy, radius - 2.5f * u, .9f * u),
                cx, cy, (3.0f + response * 1.4f) * u, u, faceY - (y + inset), response);
    }

    UiShape openingHighlightClip() {
        var b = opening.bounds();
        return UiShape.rect(b.x(), b.y(), b.width(), b.height() * .46f);
    }

    UiShape accentStripClip() {
        var b = housing.bounds();
        float margin = 3f * unit;
        return UiShape.rect(b.x() - margin, b.y() - margin, stripWidth + margin, b.height() + 2f * margin);
    }

    private static UiPrimitive directional(float x, float y, float w, float h, float cut, float radius) {
        return UiPrimitive.builder(x, y, w, h).preset(UiPrimitive.Preset.DIRECTIONAL_RIGHT)
                .cut(cut).rounding(radius).build();
    }

    private static UiPrimitive hex(float cx, float cy, float radius, float rounding) {
        float width = (float) Math.sqrt(3) * radius;
        return UiPrimitive.builder(cx - width * .5f, cy - radius, width, radius * 2f)
                .customConvex(.5, 0, 1, .25, 1, .75, .5, 1, 0, .75, 0, .25)
                .rounding(rounding).build();
    }
}
