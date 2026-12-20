/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.style;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

final class UiInlineFlexAuthoringTest {
    @Test void wrappedFlowFieldsReachBuilderWithSparseReplacementAndAliases() {
        UiStyle base = UiStyle.builder().gap(6).lineGap(7).flexWrap(UiFlexWrap.WRAP)
                .alignSelf(UiAlign.END).alignContent(UiAlignContent.BETWEEN).justify(UiJustify.AROUND).build();
        assertSame(base, UiInlineStyle.EMPTY.apply(base));

        UiStyle authored = new UiInlineStyle(Map.of(
                "flexWrap", "wrap", "lineGap", 3, "alignSelf", "center",
                "alignContent", "space-evenly", "justifyContent", "space-around")).apply(base);
        assertEquals(UiFlexWrap.WRAP, authored.flexWrap());
        assertEquals(6f, authored.gap());
        assertEquals(3f, authored.lineGap());
        assertEquals(UiAlign.CENTER, authored.alignSelf());
        assertEquals(UiAlignContent.EVENLY, authored.alignContent());
        assertEquals(UiJustify.AROUND, authored.justify());

        Map<String, Object> sparse = new LinkedHashMap<>();
        sparse.put("flexWrap", null);
        sparse.put("lineGap", null);
        sparse.put("alignSelf", null);
        sparse.put("alignContent", null);
        sparse.put("justifyContent", null);
        UiStyle inherited = new UiInlineStyle(sparse).apply(base);
        assertEquals(UiFlexWrap.WRAP, inherited.flexWrap());
        assertEquals(7f, inherited.lineGap());
        assertEquals(UiAlign.END, inherited.alignSelf());
        assertEquals(UiAlignContent.BETWEEN, inherited.alignContent());
        assertEquals(UiJustify.AROUND, inherited.justify());

        UiStyle replaced = new UiInlineStyle(Map.of(
                "flexWrap", "nowrap", "lineGap", 0, "alignSelf", "fill",
                "alignContent", "space-between", "justifyContent", "space-evenly")).apply(base);
        assertEquals(UiFlexWrap.NOWRAP, replaced.flexWrap());
        assertEquals(0f, replaced.lineGap());
        assertEquals(UiAlign.STRETCH, replaced.alignSelf());
        assertEquals(UiAlignContent.BETWEEN, replaced.alignContent());
        assertEquals(UiJustify.EVENLY, replaced.justify());
    }

    @Test void negativeGapAndLineGapAreRejectedByInlineAndBuilderRoutes() {
        for (float value : new float[]{-1f, -Float.MIN_VALUE, Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY}) {
            assertThrows(IllegalArgumentException.class, () -> UiStyle.builder().gap(value));
            assertThrows(IllegalArgumentException.class, () -> UiStyle.builder().lineGap(value));
        }
        assertThrows(IllegalArgumentException.class,
                () -> new UiInlineStyle(Map.of("gap", -1)).apply(UiStyle.DEFAULT));
        assertThrows(IllegalArgumentException.class,
                () -> new UiInlineStyle(Map.of("lineGap", -1)).apply(UiStyle.DEFAULT));
        assertEquals(0f, UiStyle.builder().gap(-0f).lineGap(-0f).build().gap());
    }
}
