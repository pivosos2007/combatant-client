/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.layout;

import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.input.UiInputDispatcher;
import combatant.client.render.engine.renderer.ui.runtime.input.UiScrollbarMetrics;
import combatant.client.render.engine.renderer.ui.runtime.input.UiScrollEvent;
import combatant.client.render.engine.renderer.ui.runtime.reconcile.UiReconciler;
import combatant.client.render.engine.renderer.ui.runtime.render.UiTextRenderer;
import combatant.client.render.engine.renderer.ui.runtime.style.UiOverflow;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class UiScrollRuntimeTest {
    private static UiNodeSpec spec(String key, UiNodeType type, UiStyle style,
                                   Map<String, Object> props, UiNodeSpec... children) {
        return UiNodeSpec.fromDetachedSnapshot(key, type, UiProps.fromDetachedSnapshot(Map.copyOf(props)),
                style, "", null, Map.of(), Map.of(), List.of(children));
    }

    private static UiNodeSpec viewport(String key, UiOverflow overflow, float step, UiNodeSpec... children) {
        return spec(key, UiNodeType.PANEL, UiStyle.builder().overflow(overflow).build(),
                Map.of("wheelStep", step, "smoothScroll", false, "scrollbar", true), children);
    }

    private static UiNode mount(UiNodeSpec spec) {
        return new UiReconciler().reconcile(null, spec);
    }

    private static void geometry(UiNode node, float w, float h, float contentW, float contentH) {
        node.setBounds(new UiBounds(0, 0, w, h));
        node.state().setContentSize(contentW, contentH);
    }

    @Test void viewportAndScrollbarUseInnerExtentAndDisabledAxis() {
        var root = mount(spec("padded", UiNodeType.SCROLL,
                UiStyle.builder().padding(10).overflow(UiOverflow.SCROLL_Y).build(), Map.of("scrollbar", true)));
        geometry(root, 100, 100, 300, 200);
        assertEquals(80f, UiScrollRuntime.viewportWidth(root));
        assertEquals(80f, UiScrollRuntime.viewportHeight(root));
        assertEquals(0f, UiScrollRuntime.maxScrollX(root));
        assertEquals(120f, UiScrollRuntime.maxScrollY(root));
        var metrics = UiScrollbarMetrics.resolve(root);
        assertNotNull(metrics);
        assertEquals(120f, metrics.maxScroll());
        assertEquals(38.4f, metrics.thumbHeight(), .001f);
        assertEquals(120f, metrics.scrollForThumbY(metrics.y() + metrics.travel()), .001f);
        assertSame(root, UiScrollRuntime.routeWheel(root, root, 40, 1000, 10));
        assertEquals(0f, root.state().targetScrollX());
        assertEquals(120f, root.state().targetScrollY());
    }

    @Test void scrollNodeDefaultsToBothAxesAndHorizontalModeHasNoVerticalScrollbar() {
        var both = mount(spec("both", UiNodeType.SCROLL, UiStyle.DEFAULT, Map.of("scrollbar", true)));
        var horizontal = mount(spec("x", UiNodeType.SCROLL, UiStyle.builder().overflow(UiOverflow.SCROLL_X).build(),
                Map.of("scrollbar", true)));
        geometry(both, 100, 100, 200, 300);
        geometry(horizontal, 100, 100, 200, 300);
        assertEquals(100f, UiScrollRuntime.maxScrollX(both));
        assertEquals(200f, UiScrollRuntime.maxScrollY(both));
        assertEquals(100f, UiScrollRuntime.maxScrollX(horizontal));
        assertEquals(0f, UiScrollRuntime.maxScrollY(horizontal));
        assertNull(UiScrollbarMetrics.resolve(horizontal));
        var panel = mount(viewport("panel", UiOverflow.SCROLL_Y, 1));
        geometry(panel, 100, 100, 100, 200);
        assertNull(UiScrollbarMetrics.resolve(panel));
        assertEquals(100f, UiScrollRuntime.maxScrollY(panel));
    }

    @Test void nestedWheelRoutesResidualEventUnitsPerAxisAndDifferentSteps() {
        var root = mount(viewport("outer", UiOverflow.SCROLL, 4,
                viewport("inner", UiOverflow.SCROLL_Y, 2)));
        var inner = root.children().get(0);
        geometry(root, 100, 100, 200, 200);
        geometry(inner, 50, 50, 50, 60);
        inner.state().setTargetScroll(0, 8);
        assertSame(inner, UiScrollRuntime.routeWheel(root, inner, 3, 4, 101));
        assertEquals(10f, inner.state().targetScrollY());
        assertEquals(12f, root.state().targetScrollX());
        assertEquals(12f, root.state().targetScrollY());
        assertEquals(101L, inner.state().lastScrollInteractionNanos());
        assertEquals(101L, root.state().lastScrollInteractionNanos());
        assertSame(inner, UiScrollRuntime.routeWheel(root, inner, -2, -7, 102));
        assertEquals(0f, inner.state().targetScrollY());
        assertEquals(4f, root.state().targetScrollX());
        assertEquals(4f, root.state().targetScrollY());
    }

    @Test void exhaustedOrDisabledViewportsDoNotSwallowWheelAndDispatcherKeepsOwner() {
        var root = mount(viewport("outer", UiOverflow.SCROLL_Y, 5,
                viewport("inner", UiOverflow.SCROLL_Y, 2)));
        var inner = root.children().get(0);
        geometry(root, 100, 100, 100, 160);
        geometry(inner, 50, 50, 50, 60);
        inner.state().setTargetScroll(0, 10);
        var input = new UiInputDispatcher(null);
        assertTrue(input.scroll(root, new UiScrollEvent(10, 10, 0, 3)));
        assertSame(root, input.state().scrollOwner());
        assertEquals(15f, root.state().targetScrollY());
        inner.state().setDisabled(true);
        assertTrue(input.scroll(root, new UiScrollEvent(10, 10, 0, 2)));
        assertEquals(25f, root.state().targetScrollY());
        root.state().setTargetScroll(0, 60);
        assertFalse(input.scroll(root, new UiScrollEvent(10, 10, 0, 1)));
        assertNull(UiScrollRuntime.routeWheel(root, inner, Double.NaN, Double.POSITIVE_INFINITY, 103));
    }

    @Test void firstTickClampsAfterContentShrinkEvenWithSmoothScroll() {
        var root = mount(spec("smooth", UiNodeType.SCROLL,
                UiStyle.builder().padding(10).overflow(UiOverflow.SCROLL_Y).build(), Map.of()));
        geometry(root, 100, 100, 80, 90);
        root.state().setScroll(20, 75);
        root.state().setTargetScroll(30, 200);
        assertTrue(UiScrollRuntime.tick(root, 1_000_000L));
        assertEquals(0f, root.state().scrollX());
        assertEquals(0f, root.state().targetScrollX());
        assertEquals(10f, root.state().scrollY());
        assertEquals(10f, root.state().targetScrollY());
        assertFalse(UiScrollRuntime.tick(root, 2_000_000L));
    }

    @Test void noSmoothingUpdatesOnFirstTickAndNonFiniteRateDoesNotPoisonState() {
        var root = mount(viewport("instant", UiOverflow.SCROLL_Y, 1));
        geometry(root, 100, 100, 100, 200);
        root.state().setTargetScroll(0, 50);
        assertTrue(UiScrollRuntime.tick(root, 1_000_000L));
        assertEquals(50f, root.state().scrollY());
        var smooth = mount(spec("smooth", UiNodeType.PANEL, UiStyle.builder().overflow(UiOverflow.SCROLL_Y).build(),
                Map.of("scrollSmoothingRate", Float.NaN)));
        geometry(smooth, 100, 100, 100, 200);
        smooth.state().setTargetScroll(0, 50);
        assertFalse(UiScrollRuntime.tick(smooth, 1_000_000L));
        assertFalse(UiScrollRuntime.tick(smooth, 2_000_000L));
        assertEquals(0f, smooth.state().scrollY());
        assertEquals(50f, smooth.state().targetScrollY());
    }

    @Test void actualLayoutUsesSameViewportAndIgnoresDisabledAxisBeforeTick() {
        var child = spec("child", UiNodeType.SHAPE, UiStyle.builder().width(50).height(160).build(), Map.of());
        var initial = spec("root", UiNodeType.PANEL,
                UiStyle.builder().padding(10).overflow(UiOverflow.SCROLL_Y).build(),
                Map.of("smoothScroll", false), child);
        var rec = new UiReconciler();
        var root = rec.reconcile(null, initial);
        var layout = new UiLayoutEngine(new UiTextRenderer());
        layout.layout(root, null, 0, 0, 100, 100);
        var retained = root.children().get(0);
        assertEquals(80f, UiScrollRuntime.maxScrollY(root), .001f);
        root.state().setScroll(12, 80);
        layout.layout(root, null, 0, 0, 100, 100);
        assertEquals(10f, retained.bounds().x(), .001f);
        assertEquals(-70f, retained.bounds().y(), .001f);
        var hidden = spec("root", UiNodeType.PANEL,
                UiStyle.builder().padding(10).overflow(UiOverflow.HIDDEN).build(), Map.of(), child);
        root = rec.reconcile(root, hidden);
        layout.layout(root, null, 0, 0, 100, 100);
        assertSame(retained, root.children().get(0));
        assertEquals(10f, retained.bounds().x(), .001f);
        assertEquals(10f, retained.bounds().y(), .001f);
        assertTrue(UiScrollRuntime.tick(root, 5_000_000L));
        assertEquals(0f, root.state().scrollX());
        assertEquals(0f, root.state().scrollY());
        assertEquals(0f, root.state().targetScrollY());
    }
}
