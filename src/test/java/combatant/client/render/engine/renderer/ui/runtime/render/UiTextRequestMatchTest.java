/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.render;

import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import combatant.client.render.engine.text.FontInfo;
import combatant.client.render.engine.text.TextRenderer;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class UiTextRequestMatchTest {
    private final UiTextRenderer renderer = new UiTextRenderer();
    private final TextRenderer font = font("font");
    private final TextRenderer otherFont = font("other");
    private final UiStyle baseStyle = UiStyle.builder()
            .fontSize(14f)
            .lineHeight(16f)
            .whiteSpace("normal")
            .overflowWrap("normal")
            .maxLines(0)
            .textShadow(true)
            .maxTextWidth(0f)
            .textBackend("auto")
            .build();

    @Test
    void equivalentInputsMatchAndReuseRetainedRequest() {
        UiTextRenderer.LayoutRequest prepared = renderer.request(font, "hello", baseStyle, 40f, Locale.ROOT, "base");
        assertEquals(prepared, renderer.request(font, "hello", baseStyle, 40f, Locale.ROOT, "base"));
        assertTrue(match(prepared, font, "hello", baseStyle, 40f, Locale.ROOT, "base"));

        UiStyle recolored = UiStyle.builder(baseStyle).textColor(0xFF123456).build();
        assertTrue(match(prepared, font, "hello", recolored, 40f, Locale.ROOT, "base"),
                "Paint-only colors are not part of request identity");
        assertEquals(prepared, renderer.request(font, "hello", recolored, 40f, Locale.ROOT, "base"));

        UiTextRenderer.LayoutRequest emptyText = renderer.request(font, null, baseStyle, 0f, Locale.ROOT, "");
        assertTrue(match(emptyText, font, "", baseStyle, 0f, Locale.ROOT, ""));
        assertTrue(match(emptyText, font, null, baseStyle, 0f, Locale.ROOT, ""));
        assertTrue(match(emptyText, font, null, baseStyle, -0.0f, Locale.ROOT, ""),
                "Negative zero content width normalizes to positive zero like request()");
    }

    @Test
    void maxTextWidthCapIsAppliedBeforeComparison() {
        UiStyle capped = UiStyle.builder(baseStyle).maxTextWidth(10f).build();
        UiTextRenderer.LayoutRequest prepared = renderer.request(font, "hello", capped, 40f, Locale.ROOT, "base");
        assertEquals(10f, prepared.contentWidth(), 0.0f);
        assertTrue(match(prepared, font, "hello", capped, 40f, Locale.ROOT, "base"));
        assertTrue(match(prepared, font, "hello", capped, 10f, Locale.ROOT, "base"));
        assertMismatch(prepared, font, "hello", capped, 8f, Locale.ROOT, "base");

        UiStyle widerCap = UiStyle.builder(baseStyle).maxTextWidth(20f).build();
        assertMismatch(prepared, font, "hello", widerCap, 40f, Locale.ROOT, "base");
    }

    @Test
    void everyMeasurementInputTriggersAnIdenticalMismatch() {
        UiTextRenderer.LayoutRequest prepared = renderer.request(font, "hello", baseStyle, 40f, Locale.ROOT, "base");

        assertMismatch(prepared, font, "hello!", baseStyle, 40f, Locale.ROOT, "base");
        assertMismatch(prepared, font, "hello", baseStyle, 41f, Locale.ROOT, "base");
        assertMismatch(prepared, font, "hello", baseStyle, 0f, Locale.ROOT, "base");
        assertMismatch(prepared, font, "hello", baseStyle, 40f, Locale.JAPAN, "base");
        assertMismatch(prepared, font, "hello", baseStyle, 40f, Locale.ROOT, "large");

        assertMismatch(prepared, font, "hello", UiStyle.builder(baseStyle).fontSize(20f).build(),
                40f, Locale.ROOT, "base");
        assertMismatch(prepared, font, "hello", UiStyle.builder(baseStyle).textShadow(false).build(),
                40f, Locale.ROOT, "base");
        assertMismatch(prepared, font, "hello", UiStyle.builder(baseStyle).lineHeight(18f).build(),
                40f, Locale.ROOT, "base");
        assertMismatch(prepared, font, "hello", UiStyle.builder(baseStyle).whiteSpace("pre-wrap").build(),
                40f, Locale.ROOT, "base");
        assertMismatch(prepared, font, "hello", UiStyle.builder(baseStyle).overflowWrap("anywhere").build(),
                40f, Locale.ROOT, "base");
        assertMismatch(prepared, font, "hello", UiStyle.builder(baseStyle).maxLines(2).build(),
                40f, Locale.ROOT, "base");
        assertMismatch(prepared, font, "hello", UiStyle.builder(baseStyle).textOverflow("ellipsis").build(),
                40f, Locale.ROOT, "base");
        assertMismatch(prepared, font, "hello", UiStyle.builder(baseStyle).textBackend("custom").build(),
                40f, Locale.ROOT, "base");
        assertMismatch(prepared, font, "hello",
                UiStyle.builder(baseStyle).font(new FontInfo(null, FontInfo.NORMAL_WEIGHT, FontInfo.Style.NORMAL, 6)).build(),
                40f, Locale.ROOT, "base");
        assertMismatch(prepared, otherFont, "hello", baseStyle, 40f, Locale.ROOT, "base");
    }

    @Test
    void invalidWidthsFallThroughToRequestValidation() {
        UiTextRenderer.LayoutRequest prepared = renderer.request(font, "hello", baseStyle, 40f, Locale.ROOT, "base");
        assertFalse(match(prepared, font, "hello", baseStyle, Float.NaN, Locale.ROOT, "base"));
        assertFalse(match(prepared, font, "hello", baseStyle, -1f, Locale.ROOT, "base"));
        assertThrows(IllegalArgumentException.class,
                () -> renderer.request(font, "hello", baseStyle, Float.NaN, Locale.ROOT, "base"));
        assertThrows(IllegalArgumentException.class,
                () -> renderer.request(font, "hello", baseStyle, -1f, Locale.ROOT, "base"));
    }

    private boolean match(UiTextRenderer.LayoutRequest prepared, TextRenderer fallback, String text, UiStyle style,
                          float contentWidth, Locale locale, String typography) {
        return renderer.matchesRequest(prepared, fallback, text, style, contentWidth, locale, typography);
    }

    private void assertMismatch(UiTextRenderer.LayoutRequest prepared, TextRenderer fallback, String text, UiStyle style,
                                float contentWidth, Locale locale, String typography) {
        UiTextRenderer.LayoutRequest rebuilt = renderer.request(fallback, text, style, contentWidth, locale, typography);
        assertFalse(prepared.equals(rebuilt), "Fixture must differ from the prepared request");
        assertFalse(match(prepared, fallback, text, style, contentWidth, locale, typography));
    }

    private static TextRenderer font(String name) {
        return (TextRenderer) Proxy.newProxyInstance(
                TextRenderer.class.getClassLoader(), new Class<?>[]{TextRenderer.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    case "toString" -> name;
                    default -> throw new AssertionError(method.getName());
                });
    }
}
