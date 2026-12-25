/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.hud.script;

import combatant.client.features.gui.hud.HudRenderUtil;
import combatant.client.render.engine.color.RenderColor;
import combatant.client.render.engine.text.BuiltinFontCatalog;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.render.engine.text.TextRole;
import combatant.client.render.engine.text.TextSizing;

import static combatant.client.features.theme.Theme.theme;

public final class SimpleHudStatRenderer {
    public static final String COMPACT = "Compact";
    public static final String SIMPLE = "Simple";

    private SimpleHudStatRenderer() {
    }

    public static Size render(TextRenderer fallback, float x, float y, float scale, boolean themeColors,
                              String label, String value, String extra,
                              int labelColor, int valueColor, int extraColor) {
        TextRenderer font = BuiltinFontCatalog.MONTSERRAT_SEMI_BOLD.renderer(TextRole.LABEL, fallback);
        float size = 28.0f * scale;
        float outline = 1.7f * scale;
        float padding = outline + 2.0f;
        if (themeColors) {
            labelColor = theme().textMuted();
            valueColor = theme().accent();
            extraColor = theme().textMuted();
        }
        font.begin(TextSizing.scaleForSize(size), false, false);
        try {
            double cursor = x + padding;
            double baseline = y + padding;
            double gap = font.getWidth(" ", false);
            if (!label.isEmpty()) {
                cursor = draw(font, label, cursor, baseline, labelColor, outline) + gap;
            }
            cursor = draw(font, value, cursor, baseline, valueColor, outline);
            if (!extra.isEmpty()) {
                cursor = draw(font, extra, cursor + gap, baseline, extraColor, outline);
            }
            return new Size((float) (cursor - x + padding), (float) font.getHeight(false) + padding * 2.0f);
        } finally {
            font.end();
        }
    }

    private static double draw(TextRenderer font, String text, double x, double y, int color, float outline) {
        font.renderOutlined(text, x, y, new RenderColor(HudRenderUtil.setAlpha(color, 255)), outline, 1.0f);
        return x + font.getWidth(text, false);
    }

    public record Size(float width, float height) {
    }
}
