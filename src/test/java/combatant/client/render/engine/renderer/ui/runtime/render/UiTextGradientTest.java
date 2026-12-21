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
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class UiTextGradientTest {
    private final UiTextRenderer renderer = new UiTextRenderer();
    private final List<int[]> quads = new ArrayList<>();
    private double currentSize = 10.0;
    private final TextRenderer font = (TextRenderer) Proxy.newProxyInstance(
            TextRenderer.class.getClassLoader(), new Class<?>[]{TextRenderer.class},
            (proxy, method, args) -> switch (method.getName()) {
                case "beginSize" -> {
                    currentSize = ((Number) args[0]).doubleValue();
                    yield null;
                }
                case "end" -> null;
                case "getWidth" -> {
                    String text = (String) args[0];
                    int end = args.length == 3 ? (int) args[1] : text.length();
                    yield text.codePointCount(0, end) * currentSize * 0.1;
                }
                case "getHeight" -> currentSize;
                case "renderQuadGradient" -> {
                    String text = (String) args[0];
                    double x = (double) args[1];
                    double y = (double) args[2];
                    var gradient = (combatant.client.render.engine.text.Font.GlyphQuadGradient) args[3];
                    double advance = currentSize * 0.1;
                    int[] colors = new int[4];
                    int glyph = 0;
                    for (int i = 0; i < text.length(); ) {
                        int cp = text.codePointAt(i);
                        double x0 = x + glyph * advance;
                        gradient.colors(glyph, cp, x0, y, x0 + advance, y + currentSize, colors);
                        quads.add(colors.clone());
                        i += Character.charCount(cp);
                        glyph++;
                    }
                    yield x + glyph * advance;
                }
                case "hashCode" -> System.identityHashCode(proxy);
                case "equals" -> proxy == args[0];
                default -> throw new AssertionError(method.getName());
            });

    @Test
    void preparedLineGradientUsesCompleteScaledLineBoundsForEveryGlyph() {
        var style = UiStyle.builder().fontSize(10).build();
        var request = renderer.request(font, "ab", style, 100, Locale.ROOT, "base");
        var line = renderer.layout(request).lines().getFirst();
        assertEquals(2f, line.width());

        renderer.renderLineGradient(request, line, 10, 5, 0xFFFF0000, 0xFF0000FF, 0, 2f);

        assertEquals(2, quads.size());
        var first = quads.getFirst();
        var second = quads.getLast();
        assertEquals(0xFFFF0000, first[0]);
        assertEquals(0xFFFF0000, first[1]);
        assertEquals(0xFF800080, first[2]);
        assertEquals(0xFF800080, first[3]);
        assertEquals(0xFF800080, second[0]);
        assertEquals(0xFF800080, second[1]);
        assertEquals(0xFF0000FF, second[2]);
        assertEquals(0xFF0000FF, second[3]);

        quads.clear();
        renderer.renderLineGradient(request, line, 10, 5, 0xFFFF0000, 0xFF0000FF, 90, 2f);
        assertEquals(2, quads.size());
        for (var quad : quads) {
            assertEquals(0xFFFF0000, quad[0], "top-left uses the line top");
            assertEquals(0xFF0000FF, quad[1], "bottom-left uses the line bottom");
            assertEquals(0xFF0000FF, quad[2], "bottom-right uses the line bottom");
            assertEquals(0xFFFF0000, quad[3], "top-right uses the line top");
        }
    }

    @Test
    void rawLinearGradientUsesTheMeasuredEllipsizedLineNotPerGlyphBounds() {
        var style = UiStyle.builder().fontSize(10).maxTextWidth(4).textOverflow("ellipsis").build();
        renderer.renderLinearGradient(font, "abcdef", 10, 5, style,
                0xFFFF0000, 0xFF0000FF, 0, "base", 1f);

        assertEquals(4, quads.size());
        assertEquals(0xFFFF0000, quads.get(0)[0]);
        assertEquals(0xFFBF0040, quads.get(0)[2]);
        assertEquals(0xFFBF0040, quads.get(1)[0]);
        assertEquals(0xFF800080, quads.get(1)[2]);
        assertEquals(0xFF800080, quads.get(2)[0]);
        assertEquals(0xFF4000BF, quads.get(2)[2]);
        assertEquals(0xFF4000BF, quads.get(3)[0]);
        assertEquals(0xFF0000FF, quads.get(3)[2]);
    }
}
