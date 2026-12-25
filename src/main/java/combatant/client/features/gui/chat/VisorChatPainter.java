/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.chat;

import combatant.client.features.gui.hud.draggable.impl.BetterChat;
import combatant.client.features.module.modules.misc.NameProtect;
import combatant.client.render.engine.color.RenderColor;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.primitive.UiBlurComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiRectComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiSvgComponent;
import combatant.client.render.engine.svg.SvgRenderOptions;
import combatant.client.render.engine.text.TextBackendPreference;
import combatant.client.render.engine.text.TextRenderer;

import static combatant.client.features.theme.Theme.theme;

final class VisorChatPainter {
    private final UiDrawContext renderer;
    private final RenderColor color = new RenderColor(0xFFFFFFFF);

    private final BetterChat settings;
    private final float opacity;

    VisorChatPainter(UiDrawContext renderer, BetterChat settings, float opacity) {
        this.renderer = renderer;
        this.settings = settings;
        this.opacity = opacity;
    }

    void drawHover(float x, float y, float w, float h, float alpha) {
        hover(renderer, x, y, w, h, alpha * opacity);
    }

    void drawScrollbar(float trackX, float trackY, float trackW, float trackH,
                                      float thumbY, float thumbH, int trackAlpha, int thumbAlpha) {
        scrollbar(renderer, trackX, trackY, trackW, trackH, thumbY, thumbH, Math.round(trackAlpha * opacity), Math.round(thumbAlpha * opacity));
    }

    void drawPanel(float x, float y, float w, float h, float alpha, boolean popup) {
        panel(renderer, x, y, w, h, alpha * opacity, popup, settings);
    }

    void drawBlur(float x, float y, float w, float h, float blurAlpha) {
        float a = blurAlpha * opacity;
        if (a <= 0.001f) return;
        renderer.submit(UiBlurComponent.blurRect(x, y, w, h, 0f, 12f, 0.58f, a, 0));
    }

    void drawBlurredPanel(float x, float y, float w, float h, float panelAlpha, float blurAlpha, boolean popup) {
        drawBlur(x, y, w, h, blurAlpha);
        drawPanel(x, y, w, h, panelAlpha, popup);
    }

    static float shadowAlpha(BetterChat settings) {
        float remaining = 1f - settings.shadowStrength();
        return 1f - remaining * remaining;
    }

    static float shadowRadius(float size) {
        return Math.max(0.65f, size * 0.055f);
    }

    void drawText(TextRenderer tr, String text, float x, float y, float size, int argb, boolean shadow) {
        text = NameProtect.applyDisplay(text);
        int colorArgb = VisorChatSupport.mulAlpha(argb, opacity);
        if (tr == null || text == null || text.isEmpty() || (colorArgb >>> 24) == 0) return;
        float[] cursor = {x};
        BetterChatTextSupport.visitRuns(tr, text, true, (run, value, svg, start, end) -> {
            float svgSize = svg == null ? 0f : BetterChatTextSupport.svgGlyphSize(tr, size, false);
            cursor[0] += drawRun(tr, run, value, svg, cursor[0], y, size, svgSize, colorArgb, shadow);
        });
    }

    void drawLayout(TextRenderer preferred, BetterChatTextSupport.TextLayout layout,
                    float x, float y, float size, int argb, boolean shadow) {
        int colorArgb = VisorChatSupport.mulAlpha(argb, opacity);
        if (preferred == null || (colorArgb >>> 24) == 0) return;
        for (BetterChatTextSupport.TextRun run : layout.runs()) {
            drawRun(preferred, run.renderer(), run.text(), run.svgName(),
                    x + run.x(), y, size, run.width(), colorArgb, shadow);
        }
    }

    private float drawRun(TextRenderer preferred, TextRenderer run, String text, String svg,
                          float x, float y, float size, float svgSize, int argb, boolean shadow) {
        if (svg != null) {
            if (renderer != null) {
                float svgY = y + (BetterChatTextSupport.height(preferred, size) - svgSize) * 0.5f;
                renderer.submit(UiSvgComponent.of(svg, x, svgY, svgSize, svgSize,
                        SvgRenderOptions.fromFile().withAlpha((argb >>> 24) / 255.0f)));
            }
            return svgSize;
        }
        applyColor(argb);
        float shadowOpacity = shadow ? shadowAlpha(settings) : 0f;
        run.begin(BetterChatTextSupport.scale(size), false, false, TextBackendPreference.MSDF);
        try {
            double end = shadowOpacity > 0.001f
                    ? run.renderOutlined(text, x, y, color, shadowRadius(size), shadowOpacity)
                    : run.render(text, x, y, color, false);
            return (float) (end - x);
        } finally {
            run.end();
        }
    }

    void drawRect(float x, float y, float w, float h, int argb) {
        rect(renderer, x, y, w, h, VisorChatSupport.mulAlpha(argb, opacity));
    }

    void drawOutline(float x, float y, float w, float h, float thickness,
                                    int startArgb, int endArgb) {
        drawRect(x, y, w, thickness, startArgb);
        drawRect(x, y + h - thickness, w, thickness, endArgb);
    }

    private void applyColor(int argb) {
        color.a = (argb >>> 24) & 0xFF;
        color.r = (argb >>> 16) & 0xFF;
        color.g = (argb >>> 8) & 0xFF;
        color.b = argb & 0xFF;
    }


    static void rect(UiDrawContext context, float x, float y, float w, float h, int color) {
        if (context == null || w <= 0f || h <= 0f || color >>> 24 == 0) return;
        context.submit(UiRectComponent.fill(x, y, w, h, color));
    }

    static void panel(UiDrawContext context, float x, float y, float w, float h,
                      float alpha, boolean popup, BetterChat settings) {
        float opacity = popup ? 0.82f : settings.openBackgroundOpacity();
        rect(context, x, y, w, h, alpha(0x101820, opacity * alpha));
        rect(context, x, y, w, 1f, alpha(theme().accent(), 0.75f * alpha * settings.accentStrength()));
        rect(context, x, y + h - 1f, w, 1f, alpha(theme().textMuted(), 0.32f * alpha));
    }

    static void hover(UiDrawContext context, float x, float y, float w, float h, float alpha) {
        rect(context, x, y, w, h, alpha(theme().accent(), 0.14f * alpha));
        rect(context, x, y, 1.5f, h, alpha(theme().accent(), 0.8f * alpha));
    }

    static void scrollbar(UiDrawContext context, float x, float y, float w, float h,
                          float thumbY, float thumbH, int trackAlpha, int thumbAlpha) {
        float trackW = Math.max(3.0f, w - 4.0f);
        float trackX = x + (w - trackW) * 0.5f;
        float thumbW = Math.max(5.0f, w - 1.5f);
        float thumbX = x + (w - thumbW) * 0.5f;
        rect(context, trackX, y, trackW, h, alpha(theme().textMuted(), trackAlpha / 510f));
        rect(context, thumbX, thumbY, thumbW, thumbH, alpha(theme().accent(), thumbAlpha / 255f));
    }

    static int alpha(int color, float opacity) {
        return color & 0xFFFFFF | Math.round(Math.max(0f, Math.min(1f, opacity)) * 255f) << 24;
    }
}
