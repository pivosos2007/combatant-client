/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.features.gui.chat;

import combatant.client.features.module.modules.misc.NameProtect;
import combatant.client.render.engine.text.RuntimeTextLayout;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.util.chat.ChatPasswordHeuristics.SensitiveRange;

import java.util.ArrayList;
import java.util.List;

final class BetterChatInputLayout {
    private BetterChatInputLayout() { }

    static List<InputLine> wrap(String text, float fontSize, float maxWidth, SensitiveRange sensitive) {
        if (text.isEmpty()) return List.of(new InputLine(0, 0, List.of(), 0f));
        TextRenderer renderer = BetterChatTextSupport.montserratMedium();
        List<Span> full = new ArrayList<>(3);
        if (sensitive == null || !sensitive.intersects(0, text.length())) {
            addSpan(full, text, 0, text.length(), false, renderer, fontSize);
        } else {
            int start = RuntimeTextLayout.safeUtf16End(text, sensitive.start());
            int end = RuntimeTextLayout.ceilClusterEnd(text, sensitive.end());
            addSpan(full, text, 0, start, false, renderer, fontSize);
            addSpan(full, text, start, end, true, renderer, fontSize);
            addSpan(full, text, end, text.length(), false, renderer, fontSize);
        }

        int[] ends = RuntimeTextLayout.clusterEnds(text);
        List<InputLine> lines = new ArrayList<>();
        int first = 0;
        while (first < ends.length) {
            int start = first == 0 ? 0 : ends[first - 1];
            int next = first;
            float predicted = 0f;
            while (next < ends.length) {
                int from = next == 0 ? 0 : ends[next - 1];
                float advance = 0f;
                for (Span span : full) advance += span.advanceBetween(from, ends[next]);
                if (next > first && predicted + advance > maxWidth) break;
                predicted += advance;
                next++;
            }
            InputLine line = line(full, start, ends[next - 1], renderer, fontSize);
            while (line.width() > maxWidth && next > first + 1) {
                next--;
                line = line(full, start, ends[next - 1], renderer, fontSize);
            }
            lines.add(line);
            first = next;
        }
        return List.copyOf(lines);
    }

    private static void addSpan(List<Span> spans, String text, int start, int end, boolean sensitive,
                                TextRenderer renderer, float size) {
        if (end <= start) return;
        // Resolve privacy substitutions before wrapping; a line break must not expose part of a replaced name.
        Source source = new Source(start, end, NameProtect.mapDisplay(text.substring(start, end)), sensitive);
        spans.add(new Span(source, start, end, 0, BetterChatTextSupport.layout(renderer, source.mapping().text(), size, sensitive)));
    }

    private static InputLine line(List<Span> full, int start, int end, TextRenderer renderer, float size) {
        List<Span> spans = new ArrayList<>(full.size());
        float width = 0f;
        for (Span span : full) {
            int a = Math.max(start, span.start()), b = Math.min(end, span.end());
            if (a >= b) continue;
            Span slice = span;
            if (a != span.start() || b != span.end()) {
                int from = span.source().displayOffset(a), to = span.source().displayOffset(b);
                slice = new Span(span.source(), a, b, from,
                        BetterChatTextSupport.layout(renderer, span.source().mapping().text().substring(from, to), size, span.source().sensitive()));
            }
            spans.add(slice);
            width += slice.width();
        }
        return new InputLine(start, end, List.copyOf(spans), width);
    }

    static int visualLineForCursor(List<InputLine> lines, int cursorIndex) {
        if (lines == null || lines.isEmpty()) return 0;
        for (int i = 0; i < lines.size(); i++) {
            InputLine line = lines.get(i);
            boolean last = i == lines.size() - 1;
            if (cursorIndex >= line.start() && (cursorIndex < line.end() || last && cursorIndex <= line.end())) {
                return i;
            }
        }
        return lines.size() - 1;
    }

    record Source(int start, int end, NameProtect.DisplayMapping mapping, boolean sensitive) {
        int displayOffset(int raw) {
            String display = mapping.text();
            if (raw <= start) return 0;
            if (raw >= end) return display.length();
            int relative = raw - start;
            int low = 0, high = display.length();
            while (low < high) {
                int middle = (low + high) >>> 1;
                if (mapping.rawOffset(middle) < relative) low = middle + 1;
                else high = middle;
            }
            return RuntimeTextLayout.safeUtf16End(display, low);
        }
    }

    record Span(Source source, int start, int end, int displayStart, BetterChatTextSupport.TextLayout layout) {
        float width() { return layout.width(); }

        int localOffset(int raw) {
            return Math.max(0, source.displayOffset(raw) - displayStart);
        }

        float advanceBetween(int a, int b) {
            a = Math.max(start, a);
            b = Math.min(end, b);
            return b <= a ? 0f : layout.carets().advanceBetween(localOffset(a), localOffset(b));
        }

        RuntimeTextLayout.CaretLayout.Hit hit(float x) {
            var hit = layout.carets().hit(x);
            int display = displayStart + hit.offset();
            int raw;
            if (hit.offset() == 0 && hit.leadingAffinity()) raw = start;
            else if (display == source.displayOffset(end)) raw = end;
            else raw = Math.max(start, Math.min(end, source.start() + source.mapping().rawOffset(display)));
            return new RuntimeTextLayout.CaretLayout.Hit(raw, hit.leadingAffinity());
        }
    }

    record InputLine(int start, int end, List<Span> spans, float width) {
        float position(int raw, boolean leadingAffinity) {
            float x = 0f;
            for (int i = 0; i < spans.size(); i++) {
                Span span = spans.get(i);
                if (raw < span.end() || raw == span.end() && (!leadingAffinity || i + 1 == spans.size())) {
                    return x + span.layout().carets().position(span.localOffset(raw), leadingAffinity);
                }
                x += span.width();
            }
            return x;
        }

        RuntimeTextLayout.CaretLayout.Hit hit(float x) {
            for (int i = 0; i < spans.size(); i++) {
                Span span = spans.get(i);
                if (x <= span.width() || i + 1 == spans.size()) return span.hit(x);
                x -= span.width();
            }
            return new RuntimeTextLayout.CaretLayout.Hit(start, true);
        }

        void selection(int a, int b, RuntimeTextLayout.SelectionVisitor visitor) {
            float x = 0f;
            for (Span span : spans) {
                int from = Math.max(a, span.start()), to = Math.min(b, span.end());
                if (to > from) {
                    float origin = x;
                    span.layout().carets().selection(span.localOffset(from), span.localOffset(to),
                            (left, right) -> visitor.visit(origin + left, origin + right));
                }
                x += span.width();
            }
        }
    }
}
