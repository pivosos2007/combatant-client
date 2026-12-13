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

import static org.junit.jupiter.api.Assertions.*;

class UiPreparedTextPaintTest {
    private final UiTextRenderer renderer = new UiTextRenderer();
    private final List<String> painted = new ArrayList<>();
    private final List<Double> paintSizes = new ArrayList<>();
    private int widthReads;
    private int begins;
    private int ends;
    private boolean failDraw;
    private final TextRenderer font = (TextRenderer) Proxy.newProxyInstance(
            TextRenderer.class.getClassLoader(), new Class<?>[]{TextRenderer.class},
            (proxy, method, args) -> switch (method.getName()) {
                case "getWidth" -> {
                    widthReads++;
                    String text = (String) args[0];
                    int end = args.length == 3 ? (int) args[1] : text.length();
                    yield (double) text.codePointCount(0, end);
                }
                case "getHeight" -> 10.0;
                case "beginSize" -> {
                    begins++;
                    if (!(boolean) args[1]) paintSizes.add(((Number) args[0]).doubleValue());
                    yield null;
                }
                case "end" -> {
                    ends++;
                    yield null;
                }
                case "render", "renderGlow", "renderQuadGradient", "renderHorizontalFadeClipped" -> {
                    if (failDraw) throw new IllegalStateException("draw failure");
                    painted.add(method.getName() + ":" + args[0]);
                    yield 0.0;
                }
                case "hashCode" -> System.identityHashCode(proxy);
                case "equals" -> proxy == args[0];
                default -> throw new AssertionError(method.getName());
            });

    @Test void allPreparedPaintPathsUseTheMeasuredLineAtAnyRenderScale() {
        var style = UiStyle.builder().fontSize(18).maxTextWidth(4).textOverflow("ellipsis").build();
        var request = renderer.request(font, "abcdef", style, 20, Locale.ROOT, "base");
        var line = renderer.layout(request).lines().getFirst();
        assertEquals("a...", line.text());
        int before = widthReads;
        renderer.renderLine(request, line, 0, 0, -1, null, 0.5f);
        renderer.renderLineGlow(request, line, 0, 0, -1, 2, 1, 0.5f);
        renderer.renderLineGradient(request, line, 0, 0, -1, -1, 45, 0.5f);
        renderer.renderLineFadeClipped(request, line, 0, 0, 0, 10, 0, 2, -1, 0.5f);
        assertEquals(List.of("render:a...", "renderGlow:a...", "renderQuadGradient:a...",
                "renderHorizontalFadeClipped:a..."), painted);
        assertEquals(List.of(9.0, 9.0, 9.0, 9.0), paintSizes);
        assertEquals(before, widthReads);
        assertEquals(begins, ends);
    }

    @Test void rawTextRenderingStillHonorsTheAuthoredEllipsisCap() {
        var style = UiStyle.builder().maxTextWidth(4).textOverflow("ellipsis").build();
        renderer.render(font, "abcdef", 0, 0, style, -1, null, style.textBackend(), 1);
        assertEquals(List.of("render:a..."), painted);
        assertTrue(widthReads > 0);
        assertEquals(begins, ends);
    }

    @Test void multilinePaintPreservesPreparedLineContentsAndDoesNotRewrap() {
        var style = UiStyle.builder().whiteSpace("pre-wrap").build();
        var request = renderer.request(font, "а  б\n\nв", style, Locale.ROOT, "base");
        var layout = renderer.layout(request);
        int before = widthReads;
        for (var line : layout.lines()) renderer.renderLine(request, line, 0, 0, -1, null, 1);
        assertEquals(List.of("render:а  б", "render:в"), painted);
        assertEquals(before, widthReads);
        assertEquals(begins, ends);
    }

    @Test void failedPaintClosesTheRendererAndStaleRequestIsRejectedBeforeBegin() {
        var request = renderer.request(font, "abc", UiStyle.builder().build(), 10, Locale.ROOT, "base");
        var line = renderer.layout(request).lines().getFirst();
        failDraw = true;
        assertThrows(IllegalStateException.class,
                () -> renderer.renderLine(request, line, 0, 0, -1, null, 1));
        assertEquals(begins, ends);
        var stale = new UiTextRenderer.LayoutRequest(request.renderer(), request.fontGeneration() - 1,
                request.text(), request.font(), request.role(), request.backend(), request.fontSize(),
                request.shadow(), request.lineHeight(), request.whiteSpace(), request.overflowWrap(),
                request.maxLines(), request.ellipsizes(), request.contentWidth(), request.locale(), request.typography());
        int before = begins;
        assertThrows(IllegalStateException.class,
                () -> renderer.renderLine(stale, line, 0, 0, -1, null, 1));
        assertEquals(before, begins);
    }
}
