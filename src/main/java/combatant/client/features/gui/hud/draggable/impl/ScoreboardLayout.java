/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.hud.draggable.impl;

import combatant.client.util.text.TextRenderUtil.Part;

import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.Locale;
import java.util.List;
import java.util.function.Predicate;

final class ScoreboardLayout {
    private ScoreboardLayout() {}

    static <T> int footerStart(List<T> rows, Predicate<T> hasBlankScore) {
        int index = rows.size();
        while (index > 0 && hasBlankScore.test(rows.get(index - 1))) {
            index--;
        }
        return index == 0 ? rows.size() : index;
    }

    static Line fit(List<Part> parts, float maxWidth, PartWidth measure) {
        if (parts.isEmpty() || maxWidth <= 0) return new Line(List.of(), 0.0f);
        float[] widths = new float[parts.size()];
        float fullWidth = 0.0f;
        for (int i = 0; i < parts.size(); i++) {
            widths[i] = measure.width(parts.get(i), i);
            fullWidth += widths[i];
        }
        if (fullWidth <= maxWidth) {
            return new Line(parts, fullWidth);
        }

        Part ellipsis = new Part("…", parts.getFirst().color(), false, false, false, false, false);
        float ellipsisWidth = measure.width(ellipsis, 0);
        if (ellipsisWidth > maxWidth) {
            return new Line(List.of(), 0.0f);
        }
        var prefix = new ArrayList<Part>();
        float prefixWidth = 0.0f;
        for (int i = 0; i < parts.size(); i++) {
            Part part = parts.get(i);
            float available = maxWidth - prefixWidth - ellipsisWidth;
            if (widths[i] <= available) {
                prefix.add(part);
                prefixWidth += widths[i];
                continue;
            }

            String text = part.text();
            int low = 0;
            int high = text.codePointCount(0, text.length());
            while (low < high) {
                int mid = low + (high - low + 1) / 2;
                Part candidate = withText(part, text.substring(0, text.offsetByCodePoints(0, mid)));
                if (measure.width(candidate, i) <= available) {
                    low = mid;
                } else {
                    high = mid - 1;
                }
            }
            int end = text.offsetByCodePoints(0, low);
            if (end > 0 && end < text.length()) {
                BreakIterator characters = BreakIterator.getCharacterInstance(Locale.ROOT);
                characters.setText(text);
                if (!characters.isBoundary(end)) end = characters.preceding(end);
            }
            if (end > 0) {
                Part visible = withText(part, text.substring(0, end));
                prefix.add(visible);
                prefixWidth += measure.width(visible, i);
            }
            prefix.add(new Part(ellipsis.text(), part.color(), false, false, false, false, false));
            return new Line(prefix, prefixWidth + ellipsisWidth);
        }
        return new Line(prefix, prefixWidth);
    }

    private static Part withText(Part part, String text) {
        return new Part(text, part.color(), part.bold(), part.italic(), part.underline(), part.strikethrough(),
                part.obfuscated());
    }

    @FunctionalInterface
    interface PartWidth {
        float width(Part part, int index);
    }

    record Line(List<Part> parts, float width) {}
}
