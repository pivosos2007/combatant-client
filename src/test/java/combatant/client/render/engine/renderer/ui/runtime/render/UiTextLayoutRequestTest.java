/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.render;

import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import combatant.client.render.engine.text.TextRenderer;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;

class UiTextLayoutRequestTest {
    private final UiTextRenderer renderer = new UiTextRenderer();
    private final TextRenderer font = (TextRenderer) Proxy.newProxyInstance(
            TextRenderer.class.getClassLoader(), new Class<?>[]{TextRenderer.class},
            (proxy, method, args) -> switch (method.getName()) {
                case "getWidth" -> {
                    String text = (String) args[0];
                    int end = args.length == 3 ? (int) args[1] : text.length();
                    yield (double) text.codePointCount(0, end);
                }
                case "getHeight" -> 10.0;
                case "beginSize", "end" -> null;
                case "hashCode" -> System.identityHashCode(proxy);
                case "equals" -> proxy == args[0];
                default -> throw new AssertionError(method.getName());
            });

    @Test void allocatedWidthSupersedesAuthoredWidth() {
        var style = UiStyle.builder().width(30).whiteSpace("normal").build();
        var wide = renderer.layout(font, "abc def", style, 30);
        var narrow = renderer.layout(font, "abc def", style, 3);
        assertEquals(List.of("abc def"), strings(wide));
        assertEquals(List.of("abc", "def"), strings(narrow));
        assertEquals(20f, narrow.height());
        assertEquals(3f, narrow.width());
        assertThrows(UnsupportedOperationException.class, () -> narrow.lines().clear());
    }

    @Test void zeroIsNotIndefiniteAndSuffixMustFit() {
        var style = UiStyle.builder().textOverflow("ellipsis").build();
        assertEquals(List.of("abcdef"), strings(renderer.layout(font, "abcdef", style, Float.POSITIVE_INFINITY)));
        assertEquals(List.of(""), strings(renderer.layout(font, "abcdef", style, 0)));
        assertEquals(0f, renderer.layout(font, "abcdef", style, 0).width());
        assertEquals(List.of(""), strings(renderer.layout(font, "abcdef", style, 2)));
        assertEquals(List.of("a..."), strings(renderer.layout(font, "abcdef", style, 4)));
        assertThrows(IllegalArgumentException.class, () -> renderer.layout(font, "x", style, Float.NaN));
        assertThrows(IllegalArgumentException.class, () -> renderer.layout(font, "x", style, -1));
    }

    @Test void textCapAndMaxLinesApplyToAllocatedWidth() {
        var style = UiStyle.builder().whiteSpace("normal").maxTextWidth(4)
                .maxLines(1).textOverflow("ellipsis").build();
        assertEquals(List.of("a..."), strings(renderer.layout(font, "abc def ghi", style, 20)));
        assertEquals(List.of(""), strings(renderer.layout(font, "abc def ghi", style, 2)));
    }

    @Test void preWrapAndGraphemeBoundariesSurvive() {
        var style = UiStyle.builder().whiteSpace("pre-wrap").overflowWrap("anywhere").build();
        assertEquals(List.of("а  б", "", "в"), strings(renderer.layout(font, "а  б\n\nв", style, Float.POSITIVE_INFINITY)));
        assertEquals(List.of("a\u0301", "б"), strings(renderer.layout(font, "a\u0301б", style, 2)));
    }

    @Test void requestIdentityExcludesPaintColorButTracksMeasurementInputs() {
        var style = UiStyle.builder().whiteSpace("normal").build();
        var key = renderer.request(font, "abc", style, 4, Locale.ROOT, "base");
        assertEquals(key, renderer.request(font, "abc", UiStyle.builder(style).textColor(0xFF123456).build(), 4, Locale.ROOT, "base"));
        assertNotEquals(key, renderer.request(font, "abc", style, 5, Locale.ROOT, "base"));
        assertNotEquals(key, renderer.request(font, "abc", style, 4, Locale.JAPAN, "base"));
        assertNotEquals(key, renderer.request(font, "abc", style, 4, Locale.ROOT, "large"));
        assertNotEquals(key, renderer.request(font, "def", style, 4, Locale.ROOT, "base"));
        assertNotEquals(key, renderer.request(font, "abc", UiStyle.builder(style).fontSize(30).build(), 4, Locale.ROOT, "base"));
        assertEquals(List.of("abc"), strings(renderer.layout(key)));
    }

    private static List<String> strings(UiTextRenderer.TextLayout layout) {
        return layout.lines().stream().map(UiTextRenderer.TextLine::text).toList();
    }
}
