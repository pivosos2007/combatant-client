/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.style;

import combatant.client.render.engine.renderer.ui.runtime.core.UiStyleLayoutDependency;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class UiInlineDimensionsTest {
    private static UiStyle apply(UiStyle base, Map<String, ?> values) {
        return new UiInlineStyle(values).apply(base);
    }

    @Test void sparseReplacementPreservesOtherFields() {
        UiStyle base = apply(UiStyle.DEFAULT, Map.of("width", "50%", "height", "150%",
                "minWidth", "10%", "maxWidth", 100, "minHeight", 2, "maxHeight", "200%", "aspectRatio", 2));
        assertEquals(.5f, base.relativeSizing().width());
        assertEquals(1.5f, base.relativeSizing().height());
        assertEquals(.1f, base.relativeSizing().minWidth());
        assertEquals(100f, base.maxWidth().floatValue());
        assertEquals(2f, base.minHeight().floatValue());
        assertEquals(2f, base.relativeSizing().maxHeight());
        UiStyle next = apply(base, Map.of("width", 0, "minWidth", 3, "maxHeight", 80));
        assertEquals(0f, next.width().floatValue());
        assertTrue(Float.isNaN(next.relativeSizing().width()));
        assertTrue(Float.isNaN(next.relativeSizing().minWidth()));
        assertTrue(Float.isNaN(next.relativeSizing().maxHeight()));
        assertEquals(3f, next.minWidth().floatValue());
        assertEquals(80f, next.maxHeight().floatValue());
        assertEquals(1.5f, next.relativeSizing().height());
        assertEquals(2f, next.aspectRatio());
        UiStyle copied = UiStyle.builder(next).build();
        assertEquals(next.relativeSizing(), copied.relativeSizing());
        assertTrue(UiStyleLayoutDependency.requiresLayout(UiNodeType.SHAPE, base, next));
        var absent = new LinkedHashMap<String,Object>();
        absent.put("width", null);
        absent.put("aspectRatio", null);
        UiStyle inherited = apply(base, absent);
        assertEquals(base.relativeSizing(), inherited.relativeSizing());
        assertEquals(base.aspectRatio(), inherited.aspectRatio());
        UiStyle percent = apply(next, Map.of("width", "0%", "maxWidth", "50%"));
        assertNull(percent.width());
        assertNull(percent.maxWidth());
        assertEquals(0f, percent.relativeSizing().width());
        assertEquals(.5f, percent.relativeSizing().maxWidth());
        assertEquals(1.5f, percent.relativeSizing().height());
    }

    @Test void policiesResetOnlyTheirOwnAxisAndRatioHasExplicitZero() {
        UiStyle base = apply(UiStyle.DEFAULT, Map.of("width", "50%", "height", "fit", "minWidth", "10%",
                "aspectRatio", 2));
        UiStyle fill = apply(base, Map.of("width", "fill"));
        assertEquals(UiSizingPolicy.FILL, fill.widthPolicy());
        assertEquals(UiSizingPolicy.FIT, fill.heightPolicy());
        assertNull(fill.width());
        assertTrue(Float.isNaN(fill.relativeSizing().width()));
        assertEquals(.1f, fill.relativeSizing().minWidth());
        UiStyle auto = apply(fill, Map.of("width", "auto", "aspectRatio", 0));
        assertEquals(UiSizingPolicy.AUTO, auto.widthPolicy());
        assertEquals(UiSizingPolicy.FIT, auto.heightPolicy());
        assertEquals(0f, auto.aspectRatio());
        assertEquals(.1f, auto.relativeSizing().minWidth());
        UiStyle number = apply(fill, Map.of("width", 30));
        assertEquals(UiSizingPolicy.AUTO, number.widthPolicy());
        assertEquals(30f, number.width().floatValue());
    }

    @Test void percentagesResolveOnlyAgainstDefiniteReference() {
        UiStyle style = apply(UiStyle.DEFAULT, Map.of("width", "50%", "minWidth", 10, "maxWidth", "80%"));
        assertEquals(50f, style.resolveWidth(20f, 100f, true), .001f);
        assertEquals(20f, style.resolveWidth(20f, 100f, false), .001f);
        assertEquals(0f, style.resolveWidth(20f, 0f, true), .001f);
    }

    @Test void invalidAuthoredValuesFailAtConstruction() {
        for (String key : List.of("width", "height", "minWidth", "minHeight", "maxWidth", "maxHeight")) {
            for (Object value : List.of(-1, -Double.MIN_VALUE, Double.NaN, Double.POSITIVE_INFINITY,
                    Double.MAX_VALUE, true, Map.of(), "", " 50%", "-0%", "1e2%", "12", "1px", "FILL",
                    "9".repeat(400) + "%")) {
                assertThrows(IllegalArgumentException.class, () -> new UiInlineStyle(Map.of(key,value)));
            }
        }
        for (String policy : List.of("auto", "fill", "fit")) {
            assertThrows(IllegalArgumentException.class, () -> new UiInlineStyle(Map.of("minWidth",policy)));
        }
        for (Object value : List.of(-1, Double.MIN_VALUE, Double.NaN, Double.MAX_VALUE, "2", "50%", true)) {
            assertThrows(IllegalArgumentException.class, () -> new UiInlineStyle(Map.of("aspectRatio",value)));
        }
    }
}
