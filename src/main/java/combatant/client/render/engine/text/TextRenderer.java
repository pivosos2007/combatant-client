/*
 * This file is part of the Combatant Client distribution.
 * Combatant modifications copyright (c) 2026 pivosos2007.
 *
 * Portions of this file are based on, adapted from, or implemented
 * with reference to Meteor Client
 * (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 *
 * Licensed under the GNU General Public License v3.0.
 * See THIRD_PARTY_NOTICES.md for details.
 */

package combatant.client.render.engine.text;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;

import combatant.client.render.engine.color.RenderColor;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.blend.UiBackdropBlendSpec;
import combatant.client.render.engine.renderer.ui.draw.UiBackdropRequest;
import combatant.client.render.engine.svg.SvgInlineText;
import combatant.client.render.engine.svg.SvgRenderOptions;
import combatant.client.render.helpers.ScissorFunction;

public interface TextRenderer {
    static TextRenderer get() {
        return Fonts.defaultRenderer();
    }

    private static double fadeAlphaAt(double x,
                                      double clipLeft,
                                      double clipRight,
                                      double fadeLeft,
                                      double fadeRight) {
        if (clipRight <= clipLeft) return 1.0;
        if (x <= clipLeft || x >= clipRight) return 0.0;

        double alpha = 1.0;
        double leftFade = Math.max(0.0, fadeLeft);
        double rightFade = Math.max(0.0, fadeRight);
        if (leftFade > 0.0 && x < clipLeft + leftFade) {
            alpha = Math.min(alpha, (x - clipLeft) / leftFade);
        }
        if (rightFade > 0.0 && x > clipRight - rightFade) {
            alpha = Math.min(alpha, (clipRight - x) / rightFade);
        }
        return Math.max(0.0, Math.min(1.0, alpha));
    }

    private static int scaleArgbAlpha(int argb, double factor) {
        int a = (argb >>> 24) & 0xFF;
        int scaled = (int) Math.round(a * Math.max(0.0, Math.min(1.0, factor)));
        return (argb & 0x00FFFFFF) | ((scaled & 0xFF) << 24);
    }

    private static void applyArgb(RenderColor color, int argb) {
        color.a = (argb >>> 24) & 0xFF;
        color.r = (argb >>> 16) & 0xFF;
        color.g = (argb >>> 8) & 0xFF;
        color.b = argb & 0xFF;
    }

    void setAlpha(double a);

    void begin(double scale, boolean scaleOnly, boolean big);

    /** A requested rasterizer must reach the glyph source, not just the router. */
    default void begin(double scale, boolean scaleOnly, boolean big, TextBackendPreference preference) {
        begin(scale, scaleOnly, big);
    }

    /**
     * Begins an ordinary glyph-only session whose meshes are borrowed by the caller's sink.
     * Implementations that cannot supply glyph geometry must reject before starting a session.
     */
    default void beginGlyphs(double scale, boolean scaleOnly, boolean big,
                             TextBackendPreference preference, GlyphMeshSink sink) {
        throw new UnsupportedOperationException("Text backend cannot produce prepared glyph meshes");
    }

    default void begin(double scale) {
        begin(scale, false, false);
    }

    /**
     * Begins text rendering at an authored font size expressed in logical UI units.
     * Prefer this at UI boundaries; {@link #begin(double, boolean, boolean)} is the low-level
     * multiplicative backend-scale API.
     */
    default void beginSize(double fontSize, boolean scaleOnly, boolean big) {
        begin(TextSizing.scaleForSize(fontSize), scaleOnly, big);
    }

    default void beginSize(double fontSize) {
        beginSize(fontSize, false, false);
    }

    default void begin() {
        begin(1, false, false);
    }

    default void beginBig() {
        begin(1, false, true);
    }

    double getWidth(String text, int length, boolean shadow);

    default double getWidth(String text, boolean shadow) {
        return getWidth(text, text.length(), shadow);
    }

    default double getWidth(String text) {
        return getWidth(text, text.length(), false);
    }

    default double getWidthInlineSvg(String text, boolean shadow) {
        return SvgInlineText.width(this, text, shadow);
    }

    default double getWidthInlineSvg(String text, boolean shadow, double iconScale) {
        return SvgInlineText.width(this, text, shadow, iconScale);
    }

    /** Caret geometry in the active measurement scale, without shadow extent. */
    default RuntimeTextLayout.CaretLayout caretLayout(String text) {
        return RuntimeTextLayout.prefixCarets(text, end -> getWidth(text, end, false));
    }

    double getHeight(boolean shadow);

    default double getHeight() {
        return getHeight(false);
    }

    default boolean hasGlyph(int codePoint) {
        return true;
    }

    double render(String text, double x, double y, RenderColor color, boolean shadow);

    /**
     * Submits glow only, before the foreground text. Radius is in the active render
     * coordinate space; strength is in [0, 1]. Returns the unmodified text advance plus x.
     */
    default double renderGlow(String text, double x, double y, RenderColor color, float radius, float strength) {
        if (text == null || text.isEmpty()) return x;
        if (!Float.isFinite(radius) || radius <= 0.0f || !Float.isFinite(strength)
                || strength <= 0.001f || color.a <= 0) return x + getWidth(text, false);
        boolean implicitBegin = !isBuilding();
        if (implicitBegin) begin();
        try {
            float power = Math.min(1.0f, strength);
            int argb = color.argb();
            glowRing(text, x, y, radius, scaleArgbAlpha(argb, power * 0.22f));
            glowRing(text, x, y, Math.max(0.45f, radius * 0.48f), scaleArgbAlpha(argb, power * 0.46f));
            int center = scaleArgbAlpha(argb, power * 0.20f);
            if ((center >>> 24) != 0) render(text, x, y, new RenderColor(center), false);
            return x + getWidth(text, false);
        } finally {
            if (implicitBegin) end();
        }
    }

    private void glowRing(String text, double x, double y, float radius, int argb) {
        if ((argb >>> 24) == 0) return;
        RenderColor glow = new RenderColor(argb);
        double diagonal = radius * 0.7071067811865476;
        render(text, x - radius, y, glow, false);
        render(text, x + radius, y, glow, false);
        render(text, x, y - radius, glow, false);
        render(text, x, y + radius, glow, false);
        render(text, x - diagonal, y - diagonal, glow, false);
        render(text, x + diagonal, y - diagonal, glow, false);
        render(text, x - diagonal, y + diagonal, glow, false);
        render(text, x + diagonal, y + diagonal, glow, false);
    }

    /**
     * Renders a black eight-direction outline in the active UI coordinate space.
     * Opacity is a multiplier of the foreground alpha in [0, 1].
     * The returned advance excludes the outline radius.
     * Backends without glyph-effect support use their native shadow.
     */
    default double renderOutlined(String text, double x, double y, RenderColor color, float radius, float opacity) {
        return render(text, x, y, color, radius > 0.0f && opacity > 0.0f);
    }

    default double renderOutlinedQuadGradient(String text, double x, double y, Font.GlyphQuadGradient gradient,
                                              float radius, float opacity) {
        return renderQuadGradient(text, x, y, gradient, radius > 0.0f && opacity > 0.0f);
    }

    default double render(String text, double x, double y, RenderColor color) {
        return render(text, x, y, color, false);
    }

    default double renderGradient(String text, double x, double y, Font.GlyphGradient gradient, boolean shadow) {
        if (text == null || text.isEmpty() || gradient == null) return x;
        boolean wasBuilding = isBuilding();
        if (!wasBuilding) begin();

        double cursorX = x;
        int glyphIndex = 0;
        int[] colors = new int[2];
        RenderColor color = new RenderColor(0xFFFFFFFF);
        try {
            for (int i = 0; i < text.length(); ) {
                int cp = text.codePointAt(i);
                String glyph = new String(Character.toChars(cp));
                gradient.colors(glyphIndex, cp, cursorX, colors);
                applyArgb(color, colors[0]);
                cursorX = render(glyph, cursorX, y, color, shadow);
                i += Character.charCount(cp);
                glyphIndex++;
            }
            return cursorX;
        } finally {
            if (!wasBuilding) end();
        }
    }

    default double renderQuadGradient(String text, double x, double y, Font.GlyphQuadGradient gradient, boolean shadow) {
        if (text == null || text.isEmpty() || gradient == null) return x;
        boolean wasBuilding = isBuilding();
        if (!wasBuilding) begin();

        double cursorX = x;
        int glyphIndex = 0;
        int[] colors = new int[4];
        RenderColor color = new RenderColor(0xFFFFFFFF);
        try {
            for (int i = 0; i < text.length(); ) {
                int cp = text.codePointAt(i);
                String glyph = new String(Character.toChars(cp));
                double glyphW = getWidth(glyph, shadow);
                gradient.colors(glyphIndex, cp, cursorX, y, cursorX + glyphW, y + getHeight(shadow), colors);
                applyArgb(color, colors[0]);
                cursorX = render(glyph, cursorX, y, color, shadow);
                i += Character.charCount(cp);
                glyphIndex++;
            }
            return cursorX;
        } finally {
            if (!wasBuilding) end();
        }
    }

    /**
     * Renders MSDF glyphs as a backdrop-refracting liquid-glass surface while preserving the
     * glyph SDF as the actual material boundary. Renderers without a glass backend fall back to
     * ordinary quad-gradient text instead of approximating the effect with a rectangular plate.
     */
    default double renderLiquidGlassQuadGradient(String text,
                                                  double x,
                                                  double y,
                                                  Font.GlyphQuadGradient gradient,
                                                  double boundsX,
                                                  double boundsY,
                                                  double boundsWidth,
                                                  double boundsHeight) {
        return renderLiquidGlassQuadGradient(text, x, y, gradient, boundsX, boundsY, boundsWidth, boundsHeight, null);
    }

    default double renderLiquidGlassQuadGradient(String text,
                                                  double x,
                                                  double y,
                                                  Font.GlyphQuadGradient gradient,
                                                  double boundsX,
                                                  double boundsY,
                                                  double boundsWidth,
                                                  double boundsHeight,
                                                  RenderPipeline pipelineOverride) {
        return renderLiquidGlassQuadGradient(text, x, y, gradient, boundsX, boundsY,
                boundsWidth, boundsHeight, pipelineOverride, null);
    }

    default double renderLiquidGlassQuadGradient(String text,
                                                  double x,
                                                  double y,
                                                  Font.GlyphQuadGradient gradient,
                                                  double boundsX,
                                                  double boundsY,
                                                  double boundsWidth,
                                                  double boundsHeight,
                                                  RenderPipeline pipelineOverride,
                                                  UiBackdropRequest backdrop) {
        return renderQuadGradient(text, x, y, gradient, false);
    }

    /**
     * Destination-aware glass text. Blend semantics are supplied as material data and the backdrop
     * request chooses which immutable color image acts as the destination for the operator.
     */
    default double renderLiquidGlassBlendQuadGradient(String text,
                                                       double x,
                                                       double y,
                                                       Font.GlyphQuadGradient gradient,
                                                       double boundsX,
                                                       double boundsY,
                                                       double boundsWidth,
                                                       double boundsHeight,
                                                       UiBackdropBlendSpec blend,
                                                       UiBackdropRequest backdrop) {
        return renderQuadGradient(text, x, y, gradient, false);
    }

    default double renderHorizontalFadeClipped(String text,
                                               double x,
                                               double y,
                                               RenderColor color,
                                               double clipLeft,
                                               double clipRight,
                                               double fadeLeft,
                                               double fadeRight,
                                               boolean shadow) {
        if (text == null || text.isEmpty() || color == null) return x;
        boolean wasBuilding = isBuilding();
        if (!wasBuilding) begin();

        boolean clipped = false;
        try {
            double clipWidth = Math.max(0.0, clipRight - clipLeft);
            double clipHeight = Math.max(0.0, getHeight(shadow));
            clipped = ScissorFunction.pushRaw(
                    (float) clipLeft,
                    (float) y,
                    (float) clipWidth,
                    (float) clipHeight
            );
            int argb = ((color.a & 0xFF) << 24)
                    | ((color.r & 0xFF) << 16)
                    | ((color.g & 0xFF) << 8)
                    | (color.b & 0xFF);
            return renderGradient(text, x, y, (idx, cp, glyphX, out) -> {
                double glyphAdvance = getWidth(new String(Character.toChars(cp)), false);
                double leftAlpha = fadeAlphaAt(glyphX, clipLeft, clipRight, fadeLeft, fadeRight);
                double rightAlpha = fadeAlphaAt(glyphX + glyphAdvance, clipLeft, clipRight, fadeLeft, fadeRight);
                out[0] = scaleArgbAlpha(argb, leftAlpha);
                out[1] = scaleArgbAlpha(argb, rightAlpha);
            }, shadow);
        } finally {
            if (clipped) ScissorFunction.pop();
            if (!wasBuilding) end();
        }
    }

    default double renderInlineSvg(UiDrawContext context,
                                   String text,
                                   double x,
                                   double y,
                                   RenderColor color,
                                   boolean shadow) {
        return SvgInlineText.render(context, this, text, x, y, color, shadow);
    }

    default double renderInlineSvg(UiDrawContext context,
                                   String text,
                                   double x,
                                   double y,
                                   RenderColor color,
                                   boolean shadow,
                                   SvgRenderOptions svgOptions,
                                   double iconScale,
                                   double iconYOffsetPx) {
        return SvgInlineText.render(context, this, text, x, y, color, shadow, svgOptions, iconScale, iconYOffsetPx);
    }

    boolean isBuilding();

    void end();
}
