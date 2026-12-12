/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.style;

import combatant.client.render.engine.renderer.ui.runtime.core.UiAuthoringContract;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.core.UiStyleLayoutDependency;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptObjectConverter;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static combatant.client.render.engine.renderer.ui.runtime.style.UiGridTrack.*;
import static org.junit.jupiter.api.Assertions.*;

class UiInlineGridTest {
    private static final Map<String, Object> EXAMPLE = Map.of(
            "gridTemplateColumns", "20 auto 2fr", "gridTemplateRows", "minmax(5,20)",
            "gridRow", 0, "gridColumn", "auto", "rowSpan", 1, "columnSpan", 2);

    private static UiStyle apply(UiStyle base, Map<String, ?> values) {
        var parsed = UiGridInline.parse(values);
        if (parsed == null) return base;
        var builder = UiStyle.builder(base);
        parsed.apply(builder, base);
        return builder.build();
    }

    @Test void parsesTrackKindsAndExactPlacement() {
        var style = apply(UiStyle.DEFAULT, Map.of(
                "gridtemplatecolumns", "  0\t12.5\n auto 2fr minmax(3,10) minmax(4,3fr) minmax(2,auto) 1e2  ",
                "gridtemplaterows", "8 1fr", "gridrow", 2L, "gridcolumn", 3.0,
                "rowspan", 4, "columnspan", 2));
        assertEquals(List.of(fixed(0), fixed(12.5f), AUTO, fr(2), minmax(3,10), minmaxFr(4,3),
                minmax(2,Float.POSITIVE_INFINITY), fixed(100)), style.grid().columns());
        assertEquals(List.of(fixed(8), fr(1)), style.grid().rows());
        assertEquals(new UiGridPlacement(2,3,4,2), style.gridPlacement());
        assertThrows(UnsupportedOperationException.class, () -> style.grid().columns().clear());
    }

    @Test void sparseOverridesPreserveBaseAndExplicitResetsAreIndependent() {
        var template = new UiGridTemplate(List.of(fixed(20), fr(1)), List.of(fixed(8)));
        var placement = new UiGridPlacement(4,0,2,2);
        var base = UiStyle.builder().grid(template).gridPlacement(placement).gap(7).build();
        var empty = new LinkedHashMap<String,Object>();
        empty.put("gridtemplatecolumns", null);
        empty.put("gridrow", null);
        assertSame(base, apply(base, empty));
        var changed = apply(base, Map.of("gridtemplatecolumns", "30 2fr", "gridrow", "auto", "columnspan", 1));
        assertEquals(List.of(fixed(30),fr(2)), changed.grid().columns());
        assertEquals(template.rows(), changed.grid().rows());
        assertEquals(new UiGridPlacement(-1,0,2,1), changed.gridPlacement());
        assertEquals(7f, changed.gap());
        assertEquals(template, base.grid());
        assertEquals(placement, base.gridPlacement());
        assertSame(template, apply(base, Map.of("gridtemplatecolumns", "20 1fr")).grid());
        assertSame(placement, apply(base, Map.of("gridrow", 4)).gridPlacement());
        assertTrue(apply(base, Map.of("gridtemplaterows", "none")).grid().rows().isEmpty());
        assertNull(apply(base, Map.of("gridtemplatecolumns", "none")).grid());
        assertEquals(placement, apply(base, Map.of("gridtemplatecolumns", "none")).gridPlacement());
    }

    @Test void invalidTokensAndNumbersNeverCoerceOrSilentlyDrop() {
        for (Object bad : List.of(20, true, List.of(20), "", "  ", "none auto", "AUTO", "1px", "50%", "repeat(2,1fr)",
                "-1", "+1", "0fr", "0.0fr", "NaN", "Infinity", "0x10", "1.2.3", "1e9999", "1e-9999", "1e-46",
                "minmax(5,2)", "minmax(0,0fr)", "minmax(auto,2fr)", "minmax(1, 2)", "minmax(1,2,3)",
                "minmax(1,)", "minmax(,2)", "9".repeat(97))) {
            assertThrows(IllegalArgumentException.class, () -> UiGridInline.parse(Map.of("gridtemplatecolumns", bad)), String.valueOf(bad));
            assertThrows(IllegalArgumentException.class, () -> UiGridInline.parse(Map.of("gridtemplaterows", bad)), String.valueOf(bad));
        }
        for (Object bad : List.of(-1, 65536, 1.5, Double.NaN, Double.POSITIVE_INFINITY, "2", "AUTO", true,
                new BigDecimal("1.00000000000000000000001"), new BigInteger("4294967296"))) {
            assertThrows(IllegalArgumentException.class, () -> UiGridInline.parse(Map.of("gridrow", bad)));
        }
        for (Object bad : List.of(0, -1, 65537, .1, "auto", "1", true)) {
            assertThrows(IllegalArgumentException.class, () -> UiGridInline.parse(Map.of("columnspan", bad)));
        }
        assertEquals(65535, apply(UiStyle.DEFAULT, Map.of("gridrow", 65535)).gridPlacement().row());
        assertEquals(65536, apply(UiStyle.DEFAULT, Map.of("rowspan", 65536)).gridPlacement().rowSpan());
    }

    @Test void limitsAndCrossFieldErrorsAreCheckedBeforePublishingStyle() {
        assertEquals(65536, apply(UiStyle.DEFAULT, Map.of("gridtemplatecolumns", "0 ".repeat(65536))).grid().columns().size());
        assertThrows(IllegalArgumentException.class, () -> UiGridInline.parse(Map.of("gridtemplatecolumns", "0 ".repeat(65537))));
        assertThrows(IllegalArgumentException.class, () -> UiGridInline.parse(Map.of("gridtemplatecolumns", " ".repeat(65536 * 97 + 1))));
        assertThrows(IllegalArgumentException.class, () -> UiGridInline.parse(Map.of("gridrow", 65535, "rowspan", 2)));
        assertThrows(IllegalArgumentException.class, () -> UiGridInline.parse(Map.of("gridtemplatecolumns", "none", "gridtemplaterows", "auto")));
        assertThrows(IllegalArgumentException.class, () -> apply(UiStyle.DEFAULT, Map.of("gridtemplaterows", "auto")));
        var base = UiStyle.builder().gridPlacement(new UiGridPlacement(65535,0)).build();
        assertThrows(IllegalArgumentException.class, () -> apply(base, Map.of("rowspan", 2)));
        assertEquals(1, base.gridPlacement().rowSpan());
    }

    @Test void invalidationUsesResolvedValuesNotRawSyntax() {
        var first = apply(UiStyle.DEFAULT, Map.of("gridtemplatecolumns", "20 1fr", "gridcolumn", 0));
        var equivalent = apply(UiStyle.DEFAULT, Map.of("gridtemplatecolumns", "20.0\t1.0fr", "gridcolumn", 0L));
        assertFalse(UiStyleLayoutDependency.requiresLayout(UiNodeType.PANEL, first, equivalent));
        var changed = apply(first, Map.of("columnspan", 2));
        assertTrue(UiStyleLayoutDependency.requiresLayout(UiNodeType.PANEL, first, changed));
        assertTrue(UiStyleLayoutDependency.requiresLayout(UiNodeType.PANEL, first, apply(first, Map.of("gridtemplatecolumns", "none"))));
    }

    @Test void canonicalKeyGateRemainsAuthoritative() {
        for (var entry : EXAMPLE.entrySet()) {
            assertTrue(UiAuthoringContract.isKnownStyleKey(entry.getKey()), entry.getKey());
            assertDoesNotThrow(() -> new UiInlineStyle(Map.of(entry.getKey(), entry.getValue())));
        }
    }

    @Test void inlineIngressParsesOnceAndPreservesUnrelatedFields() {
        var authored = new LinkedHashMap<>(EXAMPLE);
        var inline = new UiInlineStyle(authored);
        authored.put("gridTemplateColumns", "100");
        var base = UiStyle.builder().gap(4).build();
        var resolved = inline.apply(base);
        assertEquals(List.of(fixed(20), AUTO, fr(2)), resolved.grid().columns());
        assertEquals(List.of(minmax(5,20)), resolved.grid().rows());
        assertEquals(new UiGridPlacement(0,-1,1,2), resolved.gridPlacement());
        assertEquals(4f, resolved.gap());
        assertEquals(resolved.grid().columns(), inline.apply(base).grid().columns());
        assertThrows(IllegalArgumentException.class, () -> new UiInlineStyle(Map.of("rowSpan", 1.2)));
        assertThrows(IllegalArgumentException.class, () -> new UiInlineStyle(Map.of("gridTemplateColumns", "none auto")));
    }

    private static Map<String, Object> tree(int column, int span) {
        return Map.of("key", "root", "type", "panel", "style", Map.of("gridTemplateColumns", "20 30", "gap", 2, "align", "stretch"),
                "children", List.of(
                        Map.of("key", "a", "type", "shape", "style", Map.of("gridRow", 0, "gridColumn", column, "columnSpan", span),
                                "props", Map.of("intrinsicWidth", 4, "intrinsicHeight", 10)),
                        Map.of("key", "b", "type", "shape", "props", Map.of("intrinsicWidth", 4, "intrinsicHeight", 6))));
    }

    @Test void scriptConverterThroughRuntimeResolvesPlacementAndRetainsIdentity() {
        var converter = new UiScriptObjectConverter();
        var runtime = new UiRuntime();
        try {
            runtime.setTree(converter.convert(tree(0, 2)));
            runtime.layout(null, 0, 0, 100, 100);
            var a = runtime.root().children().get(0);
            var b = runtime.root().children().get(1);
            assertEquals(52f, a.bounds().width(), .001f);
            assertEquals(12f, b.bounds().y(), .001f);
            long revision = runtime.layoutRevision();
            runtime.setTree(converter.convert(tree(1, 1)));
            runtime.layout(null, 0, 0, 100, 100);
            assertSame(a, runtime.root().children().get(0));
            assertSame(b, runtime.root().children().get(1));
            assertTrue(runtime.layoutRevision() > revision);
            assertEquals(22f, a.bounds().x(), .001f);
            assertEquals(30f, a.bounds().width(), .001f);
            assertEquals(0f, b.bounds().x(), .001f);
            assertEquals(0f, b.bounds().y(), .001f);
        } finally {
            runtime.releaseDocument();
        }
    }
}
