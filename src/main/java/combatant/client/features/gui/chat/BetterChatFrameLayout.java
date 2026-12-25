/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.features.gui.chat;

import combatant.client.features.gui.chat.BetterChatMessageLayout.Glyph;
import combatant.client.features.gui.chat.BetterChatMessageLayout.VisualLine;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.ToDoubleFunction;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.Style;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

/** Immutable logical chat geometry used by selection, hover, context actions and rendering. */
record BetterChatFrameLayout(float x, float y, float w, float h,
                             float lineSpacing,
                             List<FrameLine> lines,
                             List<MessageGroup> groups) {
    static BetterChatFrameLayout empty() {
        return new BetterChatFrameLayout(0, 0, 0, 0, 0, List.of(), List.of());
    }

    static BetterChatFrameLayout build(List<VisualLine> lines,
                                       float x, float y, float w, float h,
                                       float fontSize, float lineHeight, float yOffset,
                                       float timestampReserve,
                                       float padding, float messagePadX, float messagePadY,
                                       float messageGap, float lineSpacing,
                                       ToDoubleFunction<ChatLine> revealOffset) {
        List<FrameLine> positioned = new ArrayList<>(lines.size());
        float cursorY = y + messagePadY + yOffset;
        int lastGroup = Integer.MIN_VALUE;
        for (int index = 0; index < lines.size(); index++) {
            VisualLine line = lines.get(index);
            if (index > 0 && line.messageGroup() != lastGroup) cursorY += messageGap;
            lastGroup = line.messageGroup();
            float y0 = cursorY;
            float offsetX = (float) revealOffset.applyAsDouble(line.message());
            float y1 = y0 + fontSize;
            List<GlyphBox> boxes = new ArrayList<>(line.glyphs().size());
            for (Glyph glyph : line.glyphs()) {
                boxes.add(new GlyphBox(
                        x + padding + messagePadX + offsetX + glyph.x0(), y0,
                        x + padding + messagePadX + offsetX + glyph.x1(), y1,
                        glyph.charIndex(), glyph.charEndExclusive(), glyph.color(), glyph.font(),
                        glyph.hover(), glyph.text(), glyph.style(), glyph.item()));
            }
            positioned.add(new FrameLine(line.message(), line.messageIndex(), line.messageGroup(),
                    y0, y1, List.copyOf(boxes)));
            cursorY += lineHeight;
        }
        List<FrameLine> immutableLines = List.copyOf(positioned);
        return new BetterChatFrameLayout(x, y, w, h, lineSpacing, immutableLines,
                buildGroups(immutableLines, x, w, timestampReserve, padding, messagePadX, messagePadY));
    }

    private static List<MessageGroup> buildGroups(List<FrameLine> lines,
                                                     float x, float width, float timestampReserve,
                                                     float padding, float messagePadX, float messagePadY) {
        if (lines.isEmpty()) return Collections.emptyList();
        List<MessageGroup> groups = new ArrayList<>();
        int start = 0;
        while (start < lines.size()) {
            FrameLine first = lines.get(start);
            int end = start;
            float maxRight = x + padding + messagePadX;
            while (end + 1 < lines.size() && lines.get(end + 1).messageGroup() == first.messageGroup()) end++;
            for (int index = start; index <= end; index++) {
                FrameLine line = lines.get(index);
                if (!line.glyphs().isEmpty()) maxRight = Math.max(maxRight, line.glyphs().getLast().x1());
            }
            FrameLine last = lines.get(end);
            float groupX = x + padding;
            float groupY = first.y0() - messagePadY;
            float maxGroupWidth = Math.max(32f, width - padding * 2f);
            float desiredWidth = maxRight - groupX + messagePadX + Math.max(0f, timestampReserve);
            float groupWidth = Math.clamp(desiredWidth, 76f, maxGroupWidth);
            float groupHeight = last.y1() - first.y0() + messagePadY * 2f;
            groups.add(new MessageGroup(last.message(), first.messageGroup(), groupX, groupY,
                    groupWidth, groupHeight, first, last));
            start = end + 1;
        }
        return List.copyOf(groups);
    }

    MessageClipBounds messageClipBounds(float padding) {
        if (lines.isEmpty() || h <= 0f) return null;
        return new MessageClipBounds(x + padding, y, Math.max(1f, w - padding * 2f), h);
    }

    boolean contains(double mouseX, double mouseY) {
        return h > 0f && mouseX >= x + VisorChatLayout.PADDING && mouseX <= x + w - VisorChatLayout.PADDING && mouseY >= y && mouseY <= y + h;
    }

    PickResult pick(double mouseX, double mouseY) {
        if (!contains(mouseX, mouseY)) return null;
        for (FrameLine line : lines) {
            if (mouseY < line.y0() || mouseY > line.y1() || line.glyphs().isEmpty()) continue;
            float minX = line.glyphs().getFirst().x0();
            float maxX = line.glyphs().getLast().x1();
            if (mouseX < minX - 2f || mouseX > maxX + 2f) continue;
            GlyphBox closest = null;
            for (GlyphBox glyph : line.glyphs()) {
                if (mouseX >= glyph.x0() && mouseX <= glyph.x1()) return new PickResult(line, glyph);
                if (closest == null || Math.abs(mouseX - glyph.x1()) < Math.abs(mouseX - closest.x1())) closest = glyph;
            }
            if (closest != null) return new PickResult(line, closest);
        }
        return null;
    }

    PickResult pickContext(double mouseX, double mouseY) {
        PickResult direct = pick(mouseX, mouseY);
        if (direct != null || !contains(mouseX, mouseY)) return direct;
        for (MessageGroup group : groups) {
            if (mouseX < group.x() || mouseX > group.x() + group.w()
                    || mouseY < group.y() || mouseY > group.y() + group.h()) continue;
            FrameLine closestLine = null;
            float bestLineDistance = Float.MAX_VALUE;
            for (FrameLine line : lines) {
                if (line.messageGroup() != group.messageGroup() || line.glyphs().isEmpty()) continue;
                float distance = mouseY < line.y0() ? (float) (line.y0() - mouseY)
                        : mouseY > line.y1() ? (float) (mouseY - line.y1()) : 0f;
                if (distance < bestLineDistance) {
                    bestLineDistance = distance;
                    closestLine = line;
                }
            }
            if (closestLine == null) return null;
            GlyphBox closest = null;
            float bestGlyphDistance = Float.MAX_VALUE;
            for (GlyphBox glyph : closestLine.glyphs()) {
                float distance = mouseX < glyph.x0() ? (float) (glyph.x0() - mouseX)
                        : mouseX > glyph.x1() ? (float) (mouseX - glyph.x1()) : 0f;
                if (distance < bestGlyphDistance) {
                    bestGlyphDistance = distance;
                    closest = glyph;
                }
            }
            return closest == null ? null : new PickResult(closestLine, closest);
        }
        return null;
    }

    record GlyphBox(float x0, float y0, float x1, float y1,
                    int charIndex, int charEndExclusive, int color, String font,
                    HoverEvent hover, String text, Style style, ItemStack item) { }

    record FrameLine(ChatLine message, int messageIndex, int messageGroup,
                     float y0, float y1, List<GlyphBox> glyphs) { }

    record MessageGroup(ChatLine message, int messageGroup, float x, float y, float w, float h,
                         FrameLine firstLine, FrameLine lastLine) { }

    record MessageClipBounds(float x, float y, float w, float h) { }

    record PickResult(FrameLine line, GlyphBox glyph) { }
}
