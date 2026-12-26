/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.chat;

import combatant.client.features.command.CommandOutput;
import combatant.client.features.gui.chat.BetterChatFrameLayout.FrameLine;
import combatant.client.features.gui.chat.BetterChatFrameLayout.GlyphBox;
import combatant.client.features.gui.chat.BetterChatFrameLayout.MessageClipBounds;
import combatant.client.features.gui.chat.BetterChatFrameLayout.MessageGroup;
import combatant.client.features.gui.chat.ChatHoverUtil.HoverTip;
import combatant.client.features.gui.hud.draggable.impl.BetterChat;
import combatant.client.render.engine.color.RenderColor;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.primitive.UiBlurComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiItemComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiSvgComponent;
import combatant.client.render.engine.svg.SvgRenderOptions;
import combatant.client.render.engine.text.TextBackendPreference;
import combatant.client.render.engine.text.TextGlyphFallback;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.util.text.TextSelection;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

import static combatant.client.features.theme.Theme.theme;

final class VisorChatMessagePainter {
    private static final RenderColor TMP_COLOR = new RenderColor(0xFFFFFFFF);

    private VisorChatMessagePainter() {}

    static HoverTip renderTimestamps(BetterChat settings, VisorChatViewState view, boolean preview,
                                    double mouseX, double mouseY, boolean mouseValid, float messagePadX,
                                    TextRenderer tsRenderer,
                                                   List<MessageGroup> groups,
                                                   float tsFontSize,
                                                   float tsTextHeight,
                                                   boolean withSeconds,
                                                   int tsColor,
                                                   boolean tsTipDate,
                                                   boolean tsTipUnix,
                                                   boolean chatOpen,
                                                   HoverTip currentHover) {
        if (groups == null || groups.isEmpty()) return currentHover;
        HoverTip hover = currentHover;
        float tsScale = BetterChatTextSupport.scale(tsFontSize);
        float shadowRadius = VisorChatPainter.shadowRadius(tsFontSize);
        float timestampShadowAlpha = VisorChatPainter.shadowAlpha(settings) * 0.8f;
        tsRenderer.begin(tsScale, false, false, TextBackendPreference.MSDF);
        try {
            for (MessageGroup group : groups) {
                float alpha = view.alpha(group.message(), settings, preview);
                if (alpha <= 0.01f) continue;

                String ts = formatTimestampCached(group.message().timestampMs(), withSeconds, settings.timestampBrackets());
                float textW = (float) tsRenderer.getWidth(ts, false);
                float tx = group.x() + group.w() - messagePadX - textW;
                float ty = group.lastLine().y0() + (group.lastLine().y1() - group.lastLine().y0() - tsTextHeight) * 0.5f;
                applyColor(mulAlpha(tsColor, alpha * settings.metadataOpacity()));
                tsRenderer.renderOutlined(ts, tx, ty, TMP_COLOR, shadowRadius, timestampShadowAlpha);

                if (hover == null && chatOpen && mouseValid) {
                    float hitPad = 2f;
                    if (mouseX >= tx - hitPad && mouseX <= tx + textW + hitPad
                            && mouseY >= ty - hitPad && mouseY <= ty + tsTextHeight + hitPad) {
                        hover = buildTimestampTooltip(group.message().timestampMs(), tsTipDate, tsTipUnix);
                    }
                }
            }
        } finally {
            tsRenderer.end();
        }
        return hover;
    }

    static void drawHoveredMessageHighlight(UiDrawContext renderer,
                                            List<MessageGroup> groups,
                                            VisorChatViewState view,
                                            BetterChat settings,
                                            boolean preview,
                                            double mouseX,
                                            double mouseY,
                                            boolean mouseValid) {
        if (!mouseValid || groups == null || groups.isEmpty()) return;
        for (int i = 0, n = groups.size(); i < n; i++) {
            MessageGroup group = groups.get(i);
            if (mouseX < group.x() || mouseX > group.x() + group.w()
                    || mouseY < group.y() || mouseY > group.y() + group.h()) continue;
            float alpha = view.alpha(group.message(), settings, preview);
            if (alpha <= 0.01f) continue;
            VisorChatPainter.hover(renderer, group.x(), group.y(), group.w(), group.h(), alpha * 0.55f);
            break;
        }
    }

    static void drawSearchHighlights(UiDrawContext renderer,
                                     List<FrameLine> lines,
                                     VisorChatViewState view,
                                     BetterChat settings,
                                     boolean preview,
                                     float lineHeight,
                                     MessageClipBounds clip,
                                     String query) {
        if (query == null || query.isEmpty() || lines == null || lines.isEmpty()) return;
        String needle = query.toLowerCase(Locale.ROOT);
        int needleLen = needle.length();
        for (int li = 0, ln = lines.size(); li < ln; li++) {
            FrameLine line = lines.get(li);
            float alpha = view.alpha(line.message(), settings, preview);
            if (alpha <= 0.01f) continue;
            String lower = BetterChatSearch.cachedLower(line.message());
            if (lower.isEmpty() || lower.length() < needleLen || lower.indexOf(needle) < 0) continue;
            String raw = line.message().text().getString();
            List<int[]> matches = findSearchMatchRanges(raw, lower, needle);
            if (matches.isEmpty()) continue;
            List<GlyphBox> glyphs = line.glyphs();
            for (int mi = 0, mn = matches.size(); mi < mn; mi++) {
                int[] range = matches.get(mi);
                int idx = range[0];
                int end = range[1];
                float startX = Float.NaN;
                float endX = Float.NaN;
                for (int gi = 0, gn = glyphs.size(); gi < gn; gi++) {
                    GlyphBox g = glyphs.get(gi);
                    if (g.charEndExclusive() <= idx || g.charIndex() >= end) continue;
                    if (Float.isNaN(startX)) startX = g.x0();
                    endX = g.x1();
                }
                if (!Float.isNaN(startX) && !Float.isNaN(endX)) {
                    float left = Math.max(startX - 0.5f, clip.x());
                    float right = Math.min(endX + 0.5f, clip.x() + clip.w());
                    float top = Math.max(line.y0() - 0.5f, clip.y());
                    float bottom = Math.min(line.y0() + lineHeight + 0.5f, clip.y() + clip.h());
                    if (right > left && bottom > top) {
                        VisorChatPainter.rect(renderer, left, top, right - left, bottom - top,
                                mulAlpha(theme().accent(), alpha * 0.28f));
                    }
                }
            }
        }
    }

    static List<int[]> findSearchMatchRanges(String raw, String lower, String needle) {
        if (raw == null || raw.isEmpty() || lower == null || lower.isEmpty() || needle == null || needle.isEmpty()) {
            return List.of();
        }
        int needleLen = needle.length();
        if (lower.length() < needleLen) return List.of();
        int[] rawStarts = null;
        int[] rawEnds = null;
        List<int[]> matches = null;
        int matchFrom = 0;
        while (matchFrom <= lower.length() - needleLen) {
            int idx = lower.indexOf(needle, matchFrom);
            if (idx < 0) break;
            int end = idx + needleLen;
            int rawStart = idx;
            int rawEnd = end;
            if (lower.length() != raw.length()) {
                if (rawStarts == null) {
                    int lowerLen = lower.length();
                    rawStarts = new int[lowerLen];
                    rawEnds = new int[lowerLen];
                    int lowerPos = 0;
                    for (int ri = 0; ri < raw.length(); ) {
                        int cp = raw.codePointAt(ri);
                        int rc = Character.charCount(cp);
                        String mapped = raw.substring(ri, ri + rc).toLowerCase(Locale.ROOT);
                        if (lowerPos + mapped.length() > lowerLen) return List.of();
                        for (int mi = 0; mi < mapped.length(); mi++) {
                            rawStarts[lowerPos + mi] = ri;
                            rawEnds[lowerPos + mi] = ri + rc;
                        }
                        lowerPos += mapped.length();
                        ri += rc;
                    }
                    if (lowerPos != lowerLen) return List.of();
                }
                rawStart = rawStarts[idx];
                rawEnd = rawEnds[end - 1];
            }
            if (matches == null) matches = new ArrayList<>();
            matches.add(new int[]{rawStart, rawEnd});
            matchFrom = end;
        }
        return matches == null ? List.of() : matches;
    }

    static void drawSelection(UiDrawContext renderer, TextSelection selection, List<FrameLine> lines,
                              VisorChatViewState view, BetterChat settings, boolean preview,
                              float lineHeight, MessageClipBounds clip) {
        if (!selection.hasRange()) return;
        List<UiRect> regions = new ArrayList<>();
        List<Integer> colors = new ArrayList<>();
        for (FrameLine line : lines) {
            float alpha = view.alpha(line.message(), settings, preview);
            if (alpha <= 0.01f || !selection.appliesToLine(line.messageIndex())) continue;
            int selStart = selection.startForLine(line.messageIndex());
            int selEnd = selection.endForLine(line.messageIndex());
            if (selStart < 0 && selEnd < 0) continue;
            float startX = Float.NaN, endX = Float.NaN;
            for (GlyphBox glyph : line.glyphs()) {
                if (glyph.charEndExclusive() <= selStart || glyph.charIndex() > selEnd) continue;
                if (Float.isNaN(startX)) startX = glyph.x0();
                endX = glyph.x1();
            }
            if (Float.isNaN(startX) || Float.isNaN(endX)) continue;
            float left = Math.max(startX, clip.x()), right = Math.min(endX, clip.x() + clip.w());
            float top = Math.max(line.y0() - 0.5f, clip.y());
            float bottom = Math.min(line.y0() + lineHeight + 0.5f, clip.y() + clip.h());
            if (right <= left || bottom <= top) continue;
            regions.add(new UiRect(left, top, right - left, bottom - top));
            colors.add(mulAlpha(theme().accent(), alpha * 0.42f));
        }
        if (regions.isEmpty()) return;
        renderer.submit(UiBlurComponent.blurRects(regions, 12f, 0.64f, settings.blurOpacity()));
        for (int i = 0; i < regions.size(); i++) {
            UiRect r = regions.get(i);
            VisorChatPainter.rect(renderer, r.x(), r.y(), r.width(), r.height(), colors.get(i));
        }
    }

    static void renderGlyphs(UiDrawContext renderer, BetterChat settings, VisorChatViewState view, boolean preview,
                             List<FrameLine> lines, float fontSize, float lineHeight) {
        if (lines == null || lines.isEmpty()) return;
        float scale = BetterChatTextSupport.scale(fontSize);
        TextRenderer current = null;
        float currentHeight = 0f;
        float shadowRadius = VisorChatPainter.shadowRadius(fontSize);
        float shadowAlpha = VisorChatPainter.shadowAlpha(settings);
        try {
            for (FrameLine line : lines) {
                float alpha = view.alpha(line.message(), settings, preview);
                if (alpha <= 0.01f) continue;
                float baseY = line.y0();
                boolean commandLine = CommandOutput.isCombatantMessage(line.message().text());
                List<GlyphBox> glyphs = line.glyphs();
                for (int gi = 0; gi < glyphs.size(); gi++) {
                    GlyphBox g = glyphs.get(gi);
                    if (g.item() != null && !g.item().isEmpty()) {
                        if (current != null) {
                            current.end();
                            current = null;
                        }
                        float iconSize = Math.max(1.0f, g.x1() - g.x0());
                        float gx = g.x0();
                        float itemY = baseY + (lineHeight - iconSize) * 0.5f;
                        double previousRendererAlpha = renderer.colorOpacity();
                        try {
                            renderer.colorOpacity(previousRendererAlpha * alpha);
                            renderer.submit(UiItemComponent.at(
                                    g.item(),
                                    gx,
                                    itemY,
                                    iconSize / 16.0f,
                                    31 * line.messageIndex() + gi,
                                    UiItemComponent.ITEM_OVERLAY_NONE,
                                    null
                            ));
                        } finally {
                            renderer.colorOpacity(previousRendererAlpha);
                        }
                        continue;
                    }
                    if (commandLine && g.charIndex() < CommandOutput.PREFIX.length() && !TextGlyphFallback.isSvgFontKey(g.font())) {
                        if (current != null) {
                            current.end();
                            current = null;
                        }
                        int runEnd = gi + 1;
                        while (runEnd < glyphs.size()) {
                            GlyphBox next = glyphs.get(runEnd);
                            if (next.charIndex() >= CommandOutput.PREFIX.length()) break;
                            if (TextGlyphFallback.isSvgFontKey(next.font())) break;
                            if (!Objects.equals(next.font(), g.font())) break;
                            runEnd++;
                        }
                        renderCommandPrefixRun(glyphs, gi, runEnd, baseY, lineHeight, scale, alpha, shadowRadius, shadowAlpha, line.message().text());
                        gi = runEnd - 1;
                        continue;
                    }
                    if (TextGlyphFallback.isSvgFontKey(g.font())) {
                        if (current != null) {
                            current.end();
                            current = null;
                        }
                        String svgName = TextGlyphFallback.svgNameFromFontKey(g.font());
                        float gx = g.x0();
                        float iconSize = Math.max(1.0f, g.x1() - g.x0());
                        float iconY = baseY + (lineHeight - iconSize) * 0.5f;
                        if (svgName != null) {
                            renderer.submit(UiSvgComponent.of(svgName, gx, iconY, iconSize, iconSize, SvgRenderOptions.fromFile().withAlpha(alpha)));
                        }
                        continue;
                    }
                    TextRenderer tr = BetterChatTextSupport.renderer(g.font());
                    if (tr != current) {
                        if (current != null) {
                            current.end();
                        }
                        current = tr;
                        current.begin(scale, false, false, TextBackendPreference.MSDF);
                        currentHeight = (float) current.getHeight(false);
                    }
                    float textY = baseY + (lineHeight - currentHeight) * 0.5f;
                    float gx = g.x0();
                    applyColor(mulAlpha(g.color(), alpha));
                    current.renderOutlined(g.text(), gx, textY, TMP_COLOR, shadowRadius, shadowAlpha);
                }
            }
        } finally {
            if (current != null) current.end();
        }
    }

    private static void renderCommandPrefixRun(List<GlyphBox> glyphs,
                                               int from,
                                               int to,
                                               float baseY,
                                               float lineHeight,
                                               float scale,
                                               float alpha,
                                               float shadowRadius,
                                               float shadowAlpha,
                                               Component source) {
        if (from < 0 || to <= from || to > glyphs.size()) return;
        GlyphBox first = glyphs.get(from);
        GlyphBox last = glyphs.get(to - 1);
        TextRenderer tr = BetterChatTextSupport.renderer(first.font());
        if (tr == null) return;

        StringBuilder text = new StringBuilder();
        for (int i = from; i < to; i++) {
            text.append(glyphs.get(i).text());
        }
        if (text.isEmpty()) return;

        float runX = first.x0();
        float runW = Math.max(1.0f, last.x1() - first.x0());
        CommandOutput.Tone tone = CommandOutput.toneOf(source);
        int start = CommandOutput.prefixStartColor(tone);
        int end = CommandOutput.prefixEndColor(tone);
        int bottomMix = CommandOutput.mixRgb(end, 0xFFFFFFFF, 0.10f);

        tr.begin(scale, false, false, TextBackendPreference.MSDF);
        try {
            float textY = baseY + (lineHeight - (float) tr.getHeight(false)) * 0.5f;
            String value = text.toString();
            tr.renderOutlinedQuadGradient(value, runX, textY, (idx, cp, x0, y0, x1, y1, out) -> {
                float t0 = (float) ((x0 - runX) / runW);
                float t1 = (float) ((x1 - runX) / runW);
                int leftTop = mulAlpha(CommandOutput.mixRgb(start, end, t0), alpha);
                int rightTop = mulAlpha(CommandOutput.mixRgb(start, end, t1), alpha);
                int leftBottom = mulAlpha(CommandOutput.mixRgb(start, bottomMix, t0), alpha);
                int rightBottom = mulAlpha(CommandOutput.mixRgb(start, bottomMix, t1), alpha);
                out[0] = leftTop;
                out[1] = leftBottom;
                out[2] = rightBottom;
                out[3] = rightTop;
            }, shadowRadius, shadowAlpha);
        } finally {
            tr.end();
        }
    }

    private static int mulAlpha(int argb, float factor) {
        int alpha = (int) ((argb >>> 24) * factor);
        return (argb & 0xFFFFFF) | (Math.clamp(alpha, 0, 255) << 24);
    }

    private static void applyColor(int argb) {
        TMP_COLOR.a = argb >>> 24;
        TMP_COLOR.r = (argb >>> 16) & 0xFF;
        TMP_COLOR.g = (argb >>> 8) & 0xFF;
        TMP_COLOR.b = argb & 0xFF;
    }

    private static final DateTimeFormatter TIME_SECONDS_FORMAT = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("dd.MM.yyyy");
    private static final int MAX_TIMESTAMP_CACHE = 512;
    private static final HashMap<Long, String> TIMESTAMP_CACHE = new HashMap<>(64);
    private static ZoneId cachedZoneId;

    static String formatTimestampCached(long ms, boolean withSeconds, boolean brackets) {
        ZoneId zone = ZoneId.systemDefault();
        if (!zone.equals(cachedZoneId)) {
            TIMESTAMP_CACHE.clear();
            cachedZoneId = zone;
        }
        long epochSecond = Math.floorDiv(ms, 1000L);
        long bucket = withSeconds ? epochSecond : Math.floorDiv(epochSecond, 60L);
        long key = (bucket << 2) | (withSeconds ? 1L : 0L) | (brackets ? 2L : 0L);
        String cached = TIMESTAMP_CACHE.get(key);
        if (cached != null) return cached;
        if (TIMESTAMP_CACHE.size() >= MAX_TIMESTAMP_CACHE) TIMESTAMP_CACHE.clear();
        String base = LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), zone)
                .format(withSeconds ? TIME_SECONDS_FORMAT : TIME_FORMAT);
        String formatted = brackets ? "[" + base + "]" : base;
        TIMESTAMP_CACHE.put(key, formatted);
        return formatted;
    }

    static String formatTimestamp(long ms, boolean withSeconds) {
        return formatTimestampCached(ms, withSeconds, false);
    }

    static String formatDate(long ms) {
        LocalDateTime dt = LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), ZoneId.systemDefault());
        return dt.format(DATE_FORMAT);
    }

    private static HoverTip buildTimestampTooltip(long ms, boolean showDate, boolean showUnix) {
        List<ChatHoverUtil.ColoredLine> lines = new ArrayList<>();
        if (showDate) {
            lines.add(new ChatHoverUtil.ColoredLine(I18n.get(
                    "better_chat.hover.date",
                    formatDate(ms)
            ), 0));
        }
        if (showUnix) {
            lines.add(new ChatHoverUtil.ColoredLine("Unix: " + (ms / 1000L), 0xFF888888));
        }
        if (lines.isEmpty()) return null;
        return new HoverTip(lines, null, false, ItemStack.EMPTY);
    }

}
