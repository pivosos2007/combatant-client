/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.render;

import combatant.client.render.engine.text.Font;
import combatant.client.render.engine.text.FontInfo;
import combatant.client.render.engine.text.TextRole;
import combatant.client.render.engine.color.RenderColor;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import combatant.client.render.engine.text.VanillaTextRenderer;
import combatant.client.render.engine.text.Fonts;
import combatant.client.render.engine.text.RuntimeTextLayout;
import combatant.client.render.engine.text.TextEffectSpec;
import combatant.client.render.engine.text.TextRenderer;

import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.Objects;

// TODO: Expose consistent text measurement, caret/selection geometry and rendering contracts for component layouts and editable controls; reuse shaping and font infrastructure.
public final class UiTextRenderer {
    private static final int HEIGHT_CACHE_LIMIT = 128;

    private final LinkedHashMap<HeightKey, Float> heightCache = new LinkedHashMap<>(HEIGHT_CACHE_LIMIT, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<HeightKey, Float> eldest) {
            return size() > HEIGHT_CACHE_LIMIT;
        }
    };

    public float measureWidth(TextRenderer fallback, String text, UiStyle style) {
        return layout(fallback, text, style).width();
    }

    /**
     * Measure the full single-line advance, ignoring the node's clipping/ellipsis width.
     * Layout width is constrained by the element's style, so it cannot
     * be used to decide whether a retained marquee has any distance to travel.
     */
    public float measureUnclippedWidth(TextRenderer fallback, String text, UiStyle style) {
        String value = RuntimeTextLayout.singleLine(text);
        if (value.isEmpty()) return 0.0f;
        TextRenderer renderer = resolve(fallback, style);
        renderer.beginSize(style.fontSize(), true, false);
        try {
            return (float) renderer.getWidth(value, style.textShadow());
        } finally {
            renderer.end();
        }
    }

    public float measureHeight(TextRenderer fallback, String text, UiStyle style) {
        return layout(fallback, text, style).height();
    }

    public float measureHeight(TextRenderer fallback, UiStyle style) {
        return lineHeight(fallback, style);
    }

    public TextLayout layout(TextRenderer fallback, String text, UiStyle style) {
        return layout(request(fallback, text, style, textConstraint(style), Locale.ROOT, ""));
    }

    /** Uses authored width constraints for intrinsic measurement. */
    public LayoutRequest request(TextRenderer fallback, String text, UiStyle style,
                                 Locale locale, String typography) {
        return request(fallback, text, style, textConstraint(style), locale, typography);
    }

    /**
     * Creates a detached-layout request on the UI owner thread. Width is the available content
     * width in logical units (padding already removed); positive infinity denotes indefinite
     * width. Zero is a definite constraint. The allocated width supersedes authored box width;
     * maxTextWidth remains an independent cap. Retain requests only in the owning node.
     */
    public LayoutRequest request(TextRenderer fallback, String text, UiStyle style,
                                 float contentWidth, Locale locale, String typography) {
        if (Float.isNaN(contentWidth) || contentWidth < 0.0f) {
            throw new IllegalArgumentException("Invalid text content width: " + contentWidth);
        }
        float width = contentWidth == 0.0f ? 0.0f : contentWidth;
        if (style.maxTextWidth() > 0.0f) width = Math.min(width, style.maxTextWidth());
        return new LayoutRequest(resolve(fallback, style), Fonts.generation(),
                Objects.requireNonNullElse(text, ""), style.font(), style.fontRole(), style.textBackend(),
                style.fontSize(), style.textShadow(), style.lineHeight(), style.whiteSpace(),
                style.overflowWrap(), style.maxLines(), style.ellipsizesText(), width,
                Objects.requireNonNull(locale), Objects.requireNonNull(typography));
    }

    public TextLayout layout(TextRenderer fallback, String text, UiStyle style, float contentWidth) {
        return layout(request(fallback, text, style, contentWidth, Locale.ROOT, ""));
    }

    /** Resolves line breaks and metrics for a current request without retaining GPU leases. */
    public TextLayout layout(LayoutRequest request) {
        TextRenderer renderer = currentRenderer(request);
        boolean preserveWhitespace = "pre-wrap".equals(request.whiteSpace());
        String safe = preserveWhitespace
                ? RuntimeTextLayout.multiLine(request.text())
                : RuntimeTextLayout.singleLine(request.text());
        float fontSize = request.fontSize();
        boolean shadow = request.shadow();
        float constraint = request.contentWidth();
        float glyphHeight = measureGlyphHeight(renderer, fontSize, shadow);
        float lineHeight = request.lineHeight() != null ? request.lineHeight() : glyphHeight;
        if (safe.isEmpty()) return new TextLayout(List.of(), 0.0f, 0.0f, lineHeight);
        boolean wraps = "normal".equals(request.whiteSpace()) || preserveWhitespace;
        if (!wraps) {
            String line = RuntimeTextLayout.singleLine(safe);
            renderer.beginSize(fontSize, true, false);
            try {
                if (request.ellipsizes() && Float.isFinite(constraint)) {
                    line = ellipsize(renderer, line, constraint, shadow, false);
                }
                float measured = (float) renderer.getWidth(line, shadow);
                if (constraint == 0.0f || Float.isFinite(constraint)) measured = Math.min(measured, constraint);
                return new TextLayout(List.of(new TextLine(line, measured)), measured, lineHeight, lineHeight);
            } finally {
                renderer.end();
            }
        }
        boolean breakWords = !"normal".equals(request.overflowWrap());
        List<String> lines = new ArrayList<>();

        renderer.beginSize(fontSize, true, false);
        try {
            String[] paragraphs = preserveWhitespace ? safe.split("\n", -1) : new String[]{safe};
            for (String paragraph : paragraphs) {
                if (!preserveWhitespace) paragraph = collapseNormalWhitespace(paragraph);
                if (!Float.isFinite(constraint)) {
                    lines.add(paragraph);
                } else if (preserveWhitespace) {
                    wrapPreformattedParagraph(renderer, paragraph, constraint, shadow, breakWords, lines);
                } else {
                    wrapParagraph(renderer, paragraph, constraint, shadow, breakWords, request.locale(), lines);
                }
            }

            boolean truncated = false;
            int maxLines = request.maxLines();
            if (maxLines > 0 && lines.size() > maxLines) {
                truncated = true;
                while (lines.size() > maxLines) lines.remove(lines.size() - 1);
            }
            if (truncated && request.ellipsizes() && !lines.isEmpty()) {
                int last = lines.size() - 1;
                String value = lines.get(last);
                lines.set(last, Float.isFinite(constraint)
                        ? ellipsize(renderer, value, constraint, shadow, true)
                        : value + "...");
            }

            List<TextLine> measuredLines = new ArrayList<>(lines.size());
            float width = 0.0f;
            for (String line : lines) {
                float measuredWidth = (float) renderer.getWidth(line, shadow);
                measuredLines.add(new TextLine(line, measuredWidth));
                width = Math.max(width, measuredWidth);
            }
            if (constraint == 0.0f || Float.isFinite(constraint) && breakWords) {
                width = Math.min(width, constraint);
            }
            return new TextLayout(measuredLines, width, lineHeight * lines.size(), lineHeight);
        } finally {
            renderer.end();
        }
    }

    private static String collapseNormalWhitespace(String text) {
        String trimmed = text.trim();
        return trimmed.contains("  ") ? trimmed.replaceAll(" +", " ") : trimmed;
    }

    /**
     * Appends normal-whitespace lines using locale-specific line opportunities that coincide
     * with grapheme boundaries. Width is measured by the active text renderer in logical units.
     * Without emergency wrapping an unbreakable segment may exceed the available width.
     */
    private static void wrapParagraph(TextRenderer renderer,
                                      String paragraph,
                                      float maxWidth,
                                      boolean shadow,
                                      boolean breakWords,
                                      Locale locale,
                                      List<String> out) {
        if (paragraph.isEmpty()) {
            out.add("");
            return;
        }

        BreakIterator breaks = BreakIterator.getLineInstance(locale);
        breaks.setText(paragraph);
        int[] clusters = RuntimeTextLayout.clusterEnds(paragraph);
        int before = out.size();
        int start = 0;
        int previous = 0;
        for (int end = breaks.next(); end != BreakIterator.DONE; end = breaks.next()) {
            // A locale's line iterator must not split an extended grapheme.
            if (Arrays.binarySearch(clusters, end) < 0) continue;
            String candidate = normalLine(paragraph, start, end);
            if (renderer.getWidth(candidate, shadow) > maxWidth) {
                if (previous > start) {
                    appendNormalLine(paragraph, start, previous, out);
                    start = previous;
                    candidate = normalLine(paragraph, start, end);
                }
                if (breakWords && renderer.getWidth(candidate, shadow) > maxWidth) {
                    int contentEnd = end;
                    while (contentEnd > start && paragraph.charAt(contentEnd - 1) == ' ') contentEnd--;
                    for (int cursor = start; cursor < contentEnd; ) {
                        int next = RuntimeTextLayout.nextClusterEnd(paragraph, cursor);
                        if (cursor > start && renderer.getWidth(normalLine(paragraph, start, next), shadow) > maxWidth) {
                            appendNormalLine(paragraph, start, cursor, out);
                            start = cursor;
                        }
                        cursor = next;
                    }
                }
            }
            previous = end;
        }
        appendNormalLine(paragraph, start, paragraph.length(), out);
        if (out.size() == before) out.add("");
    }

    private static String normalLine(String paragraph, int start, int end) {
        while (start < end && paragraph.charAt(start) == ' ') start++;
        while (end > start && paragraph.charAt(end - 1) == ' ') end--;
        return paragraph.substring(start, end);
    }

    private static void appendNormalLine(String paragraph, int start, int end, List<String> out) {
        String line = normalLine(paragraph, start, end);
        if (!line.isEmpty()) out.add(line);
    }

    /** CSS-like pre-wrap: preserve authored whitespace/newlines, wrap at whitespace when possible. */
    private void wrapPreformattedParagraph(TextRenderer renderer,
                                           String paragraph,
                                           float maxWidth,
                                           boolean shadow,
                                           boolean breakWords,
                                           List<String> out) {
        if (paragraph.isEmpty()) {
            out.add("");
            return;
        }

        StringBuilder line = new StringBuilder();
        int lastBreak = -1;
        int offset = 0;
        for (int end : RuntimeTextLayout.clusterEnds(paragraph)) {
            int cp = paragraph.codePointAt(offset);
            int count = end - offset;
            line.append(paragraph, offset, end);
            if (Character.isWhitespace(cp)) lastBreak = line.length();

            if (renderer.getWidth(line.toString(), shadow) > maxWidth) {
                if (lastBreak > 0 && lastBreak < line.length()) {
                    out.add(line.substring(0, lastBreak));
                    String remainder = line.substring(lastBreak);
                    line.setLength(0);
                    line.append(remainder);
                    lastBreak = lastWhitespaceBreak(line);
                } else if (lastBreak == line.length()) {
                    out.add(line.toString());
                    line.setLength(0);
                    lastBreak = -1;
                } else if (breakWords && line.length() > count) {
                    int cpStart = line.length() - count;
                    String tail = line.substring(cpStart);
                    line.delete(cpStart, line.length());
                    out.add(line.toString());
                    line.setLength(0);
                    line.append(tail);
                    lastBreak = -1;
                }
            }
            offset += count;
        }
        if (!line.isEmpty()) out.add(line.toString());
    }

    private static int lastWhitespaceBreak(CharSequence value) {
        int last = -1;
        String text = value.toString();
        int offset = 0;
        for (int end : RuntimeTextLayout.clusterEnds(text)) {
            if (Character.isWhitespace(text.codePointAt(offset))) last = end;
            offset = end;
        }
        return last;
    }

    private static float textConstraint(UiStyle style) {
        float width = style.width() == null ? Float.POSITIVE_INFINITY
                : Math.max(0.0f, style.width() - style.paddingX());
        if (style.maxWidth() != null) width = Math.min(width, Math.max(0.0f, style.maxWidth() - style.paddingX()));
        if (style.maxTextWidth() > 0.0f) width = Math.min(width, style.maxTextWidth());
        return width;
    }

    private static String ellipsize(TextRenderer renderer, String text, float constraint,
                                    boolean shadow, boolean forceSuffix) {
        if (!forceSuffix && renderer.getWidth(text, shadow) <= constraint) return text;
        if (renderer.getWidth("...", shadow) > constraint) return "";
        return RuntimeTextLayout.ellipsize(renderer, text, constraint, shadow, "...", forceSuffix);
    }

    private float lineHeight(TextRenderer fallback, UiStyle style) {
        float glyphHeight = measureGlyphHeight(fallback, style);
        Float lineHeight = style.lineHeight();
        return lineHeight != null ? lineHeight : glyphHeight;
    }

    /** Leading offset for an explicitly authored CSS-like line-height. */
    public float lineOffsetY(TextRenderer fallback, UiStyle style) {
        Float lineHeight = style.lineHeight();
        if (lineHeight == null) return 0.0f;
        return (lineHeight - measureGlyphHeight(fallback, style)) * 0.5f;
    }

    private float measureGlyphHeight(TextRenderer fallback, UiStyle style) {
        return measureGlyphHeight(resolve(fallback, style), style.fontSize(), style.textShadow());
    }

    private float measureGlyphHeight(TextRenderer renderer, float fontSize, boolean shadow) {
        long generation = Fonts.generation();
        if (renderer == lastHeightRenderer && generation == lastHeightGeneration
                && Float.floatToIntBits(fontSize) == Float.floatToIntBits(lastHeightSize)
                && shadow == lastHeightShadow) {
            return lastHeightValue;
        }
        HeightKey key = new HeightKey(renderer, generation, fontSize, shadow);
        Float cached = heightCache.get(key);
        if (cached != null) {
            lastHeightRenderer = renderer;
            lastHeightGeneration = generation;
            lastHeightSize = fontSize;
            lastHeightShadow = shadow;
            lastHeightValue = cached;
            return cached;
        }

        renderer.beginSize(fontSize, true, false);
        try {
            float height = (float) renderer.getHeight(shadow);
            heightCache.put(key, height);
            lastHeightRenderer = renderer;
            lastHeightGeneration = generation;
            lastHeightSize = fontSize;
            lastHeightShadow = shadow;
            lastHeightValue = height;
            return height;
        } finally {
            renderer.end();
        }
    }

    private TextRenderer lastHeightRenderer;
    private long lastHeightGeneration = -1;
    private float lastHeightSize;
    private boolean lastHeightShadow;
    private float lastHeightValue;

    public void render(TextRenderer fallback, String text, float x, float y, UiStyle style) {
        render(fallback, text, x, y, style, style.textColor() != null ? style.textColor() : 0xFFFFFFFF);
    }

    public void render(TextRenderer fallback, String text, float x, float y, UiStyle style, int color) {
        render(fallback, text, x, y, style, color, style.textEffect(), style.textEffectSpeed());
    }

    public void render(TextRenderer fallback, String text, float x, float y, UiStyle style, int color, String effectName, int effectSpeed) {
        TextEffectSpec effect = TextEffectSpec.of(effectName, Math.max(0.1f, effectSpeed * 0.08f));
        render(fallback, text, x, y, style, color, effect);
    }

    public void render(TextRenderer fallback, String text, float x, float y, UiStyle style, int color, TextEffectSpec effect) {
        render(fallback, text, x, y, style, color, effect, style.textBackend());
    }

    public void render(TextRenderer fallback, String text, float x, float y, UiStyle style, int color, TextEffectSpec effect, String backend) {
        render(fallback, text, x, y, style, color, effect, backend, 1.0f);
    }

    public void render(TextRenderer fallback, String text, float x, float y, UiStyle style, int color,
                       TextEffectSpec effect, String backend, float renderScale) {
        text = RuntimeTextLayout.singleLine(text);
        if (text.isEmpty()) return;
        if ((color >>> 24) == 0) return;
        float scale = Math.max(0.0001f, renderScale);
        drawLine(resolve(fallback, style, backend), text, x, y, color, effect,
                style.fontSize() * scale, style.textShadow(), rawEllipsisWidth(style, scale));
    }

    /** Paints the measured line with its resolved font; scale affects paint, not line breaks. */
    public void renderLine(LayoutRequest request, TextLine line, float x, float y, int color,
                           TextEffectSpec effect, float renderScale) {
        if (line.text().isEmpty() || (color >>> 24) == 0) return;
        drawLine(currentRenderer(request), line.text(), x, y, color, effect,
                request.fontSize() * Math.max(0.0001f, renderScale), request.shadow(), Float.POSITIVE_INFINITY);
    }

    private static void drawLine(TextRenderer renderer, String text, float x, float y, int color,
                                 TextEffectSpec effect, float fontSize, boolean shadow, float ellipsisWidth) {
        renderer.beginSize(fontSize, false, false);
        try {
            String renderText = paintText(renderer, text, shadow, ellipsisWidth);
            if (effect != null && effect.enabled()) {
                float timeSec = (System.currentTimeMillis() % 3_600_000L) / 1000.0f;
                if (UiTextEffectRenderer.render(
                        renderer,
                        renderText,
                        x,
                        y,
                        color,
                        effect,
                        timeSec,
                        shadow
                )) return;
            }
            renderer.render(renderText, x, y, new RenderColor(color), shadow);
        } finally {
            renderer.end();
        }
    }

    /** Submits the glow layer only; width is in logical UI units before renderScale. */
    public void renderGlow(TextRenderer fallback,
                           String text,
                           float x,
                           float y,
                           UiStyle style,
                           int color,
                           float width,
                           float strength,
                           String backend) {
        renderGlow(fallback, text, x, y, style, color, width, strength, backend, 1.0f);
    }

    public void renderGlow(TextRenderer fallback,
                           String text,
                           float x,
                           float y,
                           UiStyle style,
                           int color,
                           float width,
                           float strength,
                           String backend,
                           float renderScale) {
        text = RuntimeTextLayout.singleLine(text);
        if (!Float.isFinite(width) || !Float.isFinite(strength) || !Float.isFinite(renderScale)) return;
        float scale = Math.max(0.0001f, renderScale);
        float spread = Math.max(0.0f, Math.min(4.0f * scale, width * scale));
        float power = Math.max(0.0f, Math.min(1.0f, strength));
        if (text.isEmpty() || spread <= 0.01f || power <= 0.001f || (color >>> 24) == 0) return;

        drawGlow(resolve(fallback, style, backend), text, x, y, color, spread, power,
                style.fontSize() * scale, style.textShadow(), rawEllipsisWidth(style, scale));
    }

    public void renderLineGlow(LayoutRequest request, TextLine line, float x, float y, int color,
                               float width, float strength, float renderScale) {
        if (!Float.isFinite(width) || !Float.isFinite(strength) || !Float.isFinite(renderScale)) return;
        float scale = Math.max(0.0001f, renderScale);
        float spread = Math.max(0.0f, Math.min(4.0f * scale, width * scale));
        float power = Math.max(0.0f, Math.min(1.0f, strength));
        if (line.text().isEmpty() || spread <= 0.01f || power <= 0.001f || (color >>> 24) == 0) return;
        drawGlow(currentRenderer(request), line.text(), x, y, color, spread, power,
                request.fontSize() * scale, request.shadow(), Float.POSITIVE_INFINITY);
    }

    private static void drawGlow(TextRenderer renderer, String text, float x, float y, int color,
                                 float spread, float power, float fontSize, boolean shadow, float ellipsisWidth) {
        renderer.beginSize(fontSize, false, false);
        try {
            String renderText = paintText(renderer, text, shadow, ellipsisWidth);
            renderer.renderGlow(renderText, x, y, new RenderColor(color), spread, power);
        } finally {
            renderer.end();
        }
    }

    public void renderLinearGradient(TextRenderer fallback,
                                     String text,
                                     float x,
                                     float y,
                                     UiStyle style,
                                     int startColor,
                                     int endColor,
                                     float angleDeg,
                                     String backend) {
        renderLinearGradient(fallback, text, x, y, style, startColor, endColor, angleDeg, backend, 1.0f);
    }

    public void renderLinearGradient(TextRenderer fallback,
                                     String text,
                                     float x,
                                     float y,
                                     UiStyle style,
                                     int startColor,
                                     int endColor,
                                     float angleDeg,
                                     String backend,
                                     float renderScale) {
        text = RuntimeTextLayout.singleLine(text);
        if (text.isEmpty()) return;
        if (((startColor | endColor) >>> 24) == 0) return;
        float scale = Math.max(0.0001f, renderScale);
        drawGradient(resolve(fallback, style, backend), text, x, y, startColor, endColor, angleDeg,
                style.fontSize() * scale, style.textShadow(), rawEllipsisWidth(style, scale), Float.NaN);
    }

    public void renderLineGradient(LayoutRequest request, TextLine line, float x, float y,
                                   int startColor, int endColor, float angleDeg, float renderScale) {
        if (line.text().isEmpty() || ((startColor | endColor) >>> 24) == 0) return;
        float scale = Math.max(0.0001f, renderScale);
        drawGradient(currentRenderer(request), line.text(), x, y, startColor, endColor, angleDeg,
                request.fontSize() * scale, request.shadow(), Float.POSITIVE_INFINITY, line.width() * scale);
    }

    private static void drawGradient(TextRenderer renderer, String text, float x, float y,
                                     int startColor, int endColor, float angleDeg,
                                     float fontSize, boolean shadow, float ellipsisWidth, float preparedWidth) {
        renderer.beginSize(fontSize, false, false);
        try {
            String renderText = paintText(renderer, text, shadow, ellipsisWidth);
            float width = Float.isNaN(preparedWidth) ? (float) renderer.getWidth(renderText, shadow) : preparedWidth;
            float height = (float) renderer.getHeight(shadow);
            renderer.renderQuadGradient(renderText, x, y, (idx, cp, x0, y0, x1, y1, out) ->
                    linearGradientColors(x, y, width, height, x0, y0, x1, y1,
                            startColor, endColor, angleDeg, out),
                    shadow);
        } finally {
            renderer.end();
        }
    }

    /** Projects each glyph corner onto the gradient line of the complete rendered text line. */
    private static void linearGradientColors(double lineX,
                                             double lineY,
                                             double lineWidth,
                                             double lineHeight,
                                             double x0,
                                             double y0,
                                             double x1,
                                             double y1,
                                             int startColor,
                                             int endColor,
                                             float angleDeg,
                                             int[] out) {
        double width = Math.max(0.0001, lineWidth);
        double height = Math.max(0.0001, lineHeight);
        double angle = Math.toRadians(angleDeg);
        double dirX = Math.cos(angle);
        double dirY = Math.sin(angle);

        double p0 = 0.0;
        double p1 = width * dirX;
        double p2 = height * dirY;
        double p3 = p1 + p2;
        double min = Math.min(Math.min(p0, p1), Math.min(p2, p3));
        double max = Math.max(Math.max(p0, p1), Math.max(p2, p3));
        double range = Math.max(0.0001, max - min);

        double left = x0 - lineX, right = x1 - lineX;
        double top = y0 - lineY, bottom = y1 - lineY;
        double q0 = left * dirX + top * dirY;
        double q1 = left * dirX + bottom * dirY;
        double q2 = right * dirX + bottom * dirY;
        double q3 = right * dirX + top * dirY;

        out[0] = mixArgb(startColor, endColor, (q0 - min) / range);
        out[1] = mixArgb(startColor, endColor, (q1 - min) / range);
        out[2] = mixArgb(startColor, endColor, (q2 - min) / range);
        out[3] = mixArgb(startColor, endColor, (q3 - min) / range);
    }

    private static int mixArgb(int start, int end, double t) {
        double k = Math.max(0.0, Math.min(1.0, t));
        int sa = (start >>> 24) & 0xFF;
        int sr = (start >>> 16) & 0xFF;
        int sg = (start >>> 8) & 0xFF;
        int sb = start & 0xFF;
        int ea = (end >>> 24) & 0xFF;
        int er = (end >>> 16) & 0xFF;
        int eg = (end >>> 8) & 0xFF;
        int eb = end & 0xFF;
        int a = (int) Math.round(sa + (ea - sa) * k);
        int r = (int) Math.round(sr + (er - sr) * k);
        int g = (int) Math.round(sg + (eg - sg) * k);
        int b = (int) Math.round(sb + (eb - sb) * k);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    public void renderHorizontalFadeClipped(TextRenderer fallback,
                                            String text,
                                            float x,
                                            float y,
                                            UiStyle style,
                                            float clipLeft,
                                            float clipRight,
                                            float fadeLeft,
                                            float fadeRight) {
        renderHorizontalFadeClipped(fallback, text, x, y, style, clipLeft, clipRight, fadeLeft, fadeRight,
                style.textColor() != null ? style.textColor() : 0xFFFFFFFF);
    }

    public void renderHorizontalFadeClipped(TextRenderer fallback,
                                            String text,
                                            float x,
                                            float y,
                                            UiStyle style,
                                            float clipLeft,
                                            float clipRight,
                                            float fadeLeft,
                                            float fadeRight,
                                            int color) {
        renderHorizontalFadeClipped(fallback, text, x, y, style, clipLeft, clipRight, fadeLeft, fadeRight, color, 1.0f);
    }

    public void renderHorizontalFadeClipped(TextRenderer fallback,
                                            String text,
                                            float x,
                                            float y,
                                            UiStyle style,
                                            float clipLeft,
                                            float clipRight,
                                            float fadeLeft,
                                            float fadeRight,
                                            int color,
                                            float renderScale) {
        text = RuntimeTextLayout.singleLine(text);
        if (text.isEmpty()) return;
        if ((color >>> 24) == 0) return;
        drawFade(resolve(fallback, style), text, x, y, clipLeft, clipRight, fadeLeft, fadeRight, color,
                style.fontSize() * Math.max(0.0001f, renderScale), style.textShadow());
    }

    public void renderLineFadeClipped(LayoutRequest request, TextLine line, float x, float y,
                                      float clipLeft, float clipRight, float fadeLeft, float fadeRight,
                                      int color, float renderScale) {
        if (line.text().isEmpty() || (color >>> 24) == 0) return;
        drawFade(currentRenderer(request), line.text(), x, y, clipLeft, clipRight, fadeLeft, fadeRight, color,
                request.fontSize() * Math.max(0.0001f, renderScale), request.shadow());
    }

    /** Combined horizontal alpha fade and whole-line linear color gradient. */
    public void renderLineFadeGradientClipped(LayoutRequest request, TextLine line, float x, float y,
                                              float clipLeft, float clipRight,
                                              float fadeLeft, float fadeRight,
                                              int startColor, int endColor, float angleDeg,
                                              float gradientWidth, float renderScale) {
        if (line.text().isEmpty() || (((startColor | endColor) >>> 24) == 0)) return;
        float scale = Math.max(0.0001f, renderScale);
        TextRenderer renderer = currentRenderer(request);
        boolean shadow = request.shadow();
        renderer.beginSize(request.fontSize() * scale, false, false);
        try {
            float height = (float) renderer.getHeight(shadow);
            float width = Math.max(0.0001f, gradientWidth * scale);
            Font.GlyphQuadGradient gradient = (index, cp, x0, y0, x1, y1, out) ->
                    linearGradientColors(x, y, width, height, x0, y0, x1, y1,
                            startColor, endColor, angleDeg, out);
            renderer.renderHorizontalFadeGradientClipped(line.text(), x, y, gradient,
                    clipLeft, clipRight, fadeLeft, fadeRight, shadow);
        } finally {
            renderer.end();
        }
    }

    private static void drawFade(TextRenderer renderer, String text, float x, float y,
                                 float clipLeft, float clipRight, float fadeLeft, float fadeRight,
                                 int color, float fontSize, boolean shadow) {
        RenderColor renderColor = new RenderColor(color);
        renderer.beginSize(fontSize, false, false);
        try {
            renderer.renderHorizontalFadeClipped(text, x, y, renderColor, clipLeft, clipRight, fadeLeft, fadeRight, shadow);
        } finally {
            renderer.end();
        }
    }

    private static float rawEllipsisWidth(UiStyle style, float scale) {
        return style.ellipsizesText() && style.maxTextWidth() > 0.0f
                ? style.maxTextWidth() * scale : Float.POSITIVE_INFINITY;
    }

    private static String paintText(TextRenderer renderer, String text, boolean shadow, float ellipsisWidth) {
        return Float.isFinite(ellipsisWidth)
                ? RuntimeTextLayout.ellipsize(renderer, text, ellipsisWidth, shadow, "...", false)
                : text;
    }

    private static TextRenderer currentRenderer(LayoutRequest request) {
        if (request.fontGeneration() != Fonts.generation()) {
            throw new IllegalStateException("Stale text layout request");
        }
        return request.renderer();
    }

    private record ResolvedRenderer(TextRenderer fallback, String backend, TextRenderer renderer) { }
    private final java.util.IdentityHashMap<UiStyle, ResolvedRenderer> resolvedRenderers =
            new java.util.IdentityHashMap<>(64);
    private long resolvedRendererGeneration = -1;
    private static final int RESOLVED_CACHE_SLOTS = 64;
    private final UiStyle[] resolvedCacheStyles = new UiStyle[RESOLVED_CACHE_SLOTS];
    private final TextRenderer[] resolvedCacheFallbacks = new TextRenderer[RESOLVED_CACHE_SLOTS];
    private final String[] resolvedCacheBackends = new String[RESOLVED_CACHE_SLOTS];
    private final TextRenderer[] resolvedCacheValues = new TextRenderer[RESOLVED_CACHE_SLOTS];

    private TextRenderer resolve(TextRenderer fallback, UiStyle style) {
        return resolve(fallback, style, style.textBackend());
    }

    private TextRenderer resolve(TextRenderer fallback, UiStyle style, String backend) {
        if (style == null) return fallback != null ? fallback : TextRenderer.get();
        long generation = Fonts.generation();
        if (generation != resolvedRendererGeneration) {
            resolvedRenderers.clear();
            resolvedRendererGeneration = generation;
            java.util.Arrays.fill(resolvedCacheStyles, null);
            lastResolvedStyle = null;
        }
        if (style == lastResolvedStyle && fallback == lastResolvedFallback && backend.equals(lastResolvedBackend)) {
            return lastResolvedRenderer;
        }
        int slot = (System.identityHashCode(style) ^ System.identityHashCode(fallback) * 31) & (RESOLVED_CACHE_SLOTS - 1);
        if (resolvedCacheStyles[slot] == style && resolvedCacheFallbacks[slot] == fallback
                && resolvedCacheBackends[slot].equals(backend)) {
            TextRenderer renderer = resolvedCacheValues[slot];
            lastResolvedStyle = style;
            lastResolvedFallback = fallback;
            lastResolvedBackend = resolvedCacheBackends[slot];
            lastResolvedRenderer = renderer;
            return renderer;
        }
        ResolvedRenderer cached = resolvedRenderers.get(style);
        if (cached != null && cached.fallback == fallback && cached.backend.equals(backend)) {
            lastResolvedStyle = style;
            lastResolvedFallback = fallback;
            lastResolvedBackend = cached.backend;
            lastResolvedRenderer = cached.renderer;
            resolvedCacheStyles[slot] = style;
            resolvedCacheFallbacks[slot] = fallback;
            resolvedCacheBackends[slot] = cached.backend;
            resolvedCacheValues[slot] = cached.renderer;
            return cached.renderer;
        }
        TextRenderer resolved = resolveDirect(fallback, style, backend);
        if (resolvedRenderers.size() > 512) resolvedRenderers.clear();
        resolvedRenderers.put(style, new ResolvedRenderer(fallback, backend, resolved));
        resolvedCacheStyles[slot] = style;
        resolvedCacheFallbacks[slot] = fallback;
        resolvedCacheBackends[slot] = backend;
        resolvedCacheValues[slot] = resolved;
        lastResolvedStyle = style;
        lastResolvedFallback = fallback;
        lastResolvedBackend = backend;
        lastResolvedRenderer = resolved;
        return resolved;
    }

    /** Resolves the paint renderer for a style; callers that already resolved can reuse it. */
    public TextRenderer rendererFor(TextRenderer fallback, UiStyle style) {
        return resolve(fallback, style);
    }

    /** Leading offset computed from a layout request's resolved renderer and metrics. */
    public float lineOffsetY(LayoutRequest request) {
        Float lineHeight = request.lineHeight();
        if (lineHeight == null) return 0.0f;
        return (lineHeight - measureGlyphHeight(request.renderer(), request.fontSize(), request.shadow())) * 0.5f;
    }

    private UiStyle lastResolvedStyle;
    private TextRenderer lastResolvedFallback;
    private String lastResolvedBackend;
    private TextRenderer lastResolvedRenderer;

    private static TextRenderer resolveDirect(TextRenderer fallback, UiStyle style, String backend) {
        if ("vanilla".equalsIgnoreCase(backend) || "vanilla_sodium".equalsIgnoreCase(backend)) {
            return VanillaTextRenderer.INSTANCE;
        }
        TextRenderer base = fallback != null ? fallback : TextRenderer.get();
        FontInfo request = style.font();
        TextRole role = style.fontRole();
        if (request.family() == null || request.family().isBlank()) {
            if (role == null && request.weight() == FontInfo.NORMAL_WEIGHT
                    && request.style() == FontInfo.Style.NORMAL) return base;
            TextRole actual = role != null ? role : TextRole.BODY;
            FontInfo defaults = actual.defaultFont();
            request = new FontInfo(defaults.family(),
                    request.weight() == FontInfo.NORMAL_WEIGHT && role != null ? defaults.weight() : request.weight(),
                    request.style(), request.width());
        }
        return Fonts.renderer(role, request, base);
    }

    /**
     * Per-node measurement identity. Paint-only colors/effects and atlas page residency are not keys.
     * Locale and typography identify the effective environment observed by the caller.
     */
    public record LayoutRequest(TextRenderer renderer, long fontGeneration, String text,
                                FontInfo font, TextRole role, String backend, float fontSize,
                                boolean shadow, Float lineHeight, String whiteSpace, String overflowWrap,
                                int maxLines, boolean ellipsizes, float contentWidth,
                                Locale locale, String typography) { }

    public record TextLine(String text, float width) { }

    public record TextLayout(List<TextLine> lines, float width, float height, float lineHeight) {
        public TextLayout {
            lines = List.copyOf(lines);
        }

        public boolean multiline() {
            return lines.size() > 1;
        }
    }

    private record HeightKey(TextRenderer renderer, long generation, float fontSize, boolean shadow) {
    }
}
