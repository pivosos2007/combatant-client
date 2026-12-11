/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.style;

import combatant.client.render.engine.renderer.ui.runtime.core.UiAuthoringContract;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.debug.UiRuntimeValidation;
import combatant.client.render.engine.renderer.ui.runtime.layout.UiLayoutEngine;
import combatant.client.render.engine.renderer.ui.runtime.layout.UiLayoutProposal;
import combatant.client.render.engine.renderer.ui.runtime.reconcile.UiReconciler;
import combatant.client.render.engine.renderer.ui.runtime.render.UiTextRenderer;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class UiInlineFlexBasisTest {
    private static UiFlexBasis parse(Object value) { return UiFlexBasis.parseInline(value); }

    private static boolean inlineAvailable() {
        return !UiRuntimeValidation.enabled() || UiAuthoringContract.isKnownStyleKey("flexBasis");
    }

    @Test void sparseNullAutoAndZeroAreDistinct() {
        assertNull(parse(null));
        assertSame(UiFlexBasis.AUTO, parse("auto"));
        assertEquals(UiFlexBasis.logical(0), parse(0));
        assertEquals(UiFlexBasis.fraction(0), parse("0%"));
        assertEquals(0, Float.floatToRawIntBits(parse(-0.0).value()));
        assertEquals(UiFlexBasis.logical(12.5f), parse(12.5));
        assertEquals(UiFlexBasis.logical(Float.MAX_VALUE), parse((double) Float.MAX_VALUE));
    }

    @Test void percentUsesDoubleDivisionBeforeFloatConversion() {
        assertEquals(UiFlexBasis.fraction(.5f), parse("50%"));
        assertEquals(UiFlexBasis.fraction(1.5f), parse("150%"));
        assertEquals(UiFlexBasis.fraction(.125f), parse("012.50%"));
        // The percentage magnitude itself can exceed Float.MAX_VALUE; its fraction cannot.
        assertEquals(UiFlexBasis.fraction(1.0e38f), parse("10000000000000000000000000000000000000000%"));
    }

    @Test void malformedAndOverflowValuesFailBeforeUse() {
        for (Object value : List.of(-1, -Double.MIN_VALUE, Double.NaN, Double.POSITIVE_INFINITY,
                Double.NEGATIVE_INFINITY, Double.MAX_VALUE, true, Map.of(), List.of(), "", "AUTO", " auto",
                "auto ", "12", "50 %", " 50%", "50% ", "+50%", "-0%", "1e2%", "0x10%", "1.%", ".5%",
                "5.0.0%", "50%%", "%", "12px", "NaN%", "Infinity%", "５０%", "9".repeat(400) + "%",
                "40000000000000000000000000000000000000000%")) {
            assertThrows(IllegalArgumentException.class, () -> parse(value));
        }
    }

    @Test void decimalParsingMatchesBinary64ThenBinary32Reference() {
        Random random = new Random(0x4241);
        for (int i = 0; i < 2000; i++) {
            String decimal = random.nextInt(1_000_000) + "." + random.nextInt(1_000_000);
            float reference = (float) (Double.parseDouble(decimal) / 100.0);
            assertEquals(Float.floatToIntBits(reference), Float.floatToIntBits(parse(decimal + "%").value()));
        }
    }

    @Test void inlineIngressRespectsGeneratedKeyGateAndSparseInheritance() {
        UiStyle base = UiStyle.builder().flexBasis(UiFlexBasis.logical(27)).gap(6).build();
        assertSame(base, UiInlineStyle.EMPTY.apply(base));
        assertEquals(base.flexBasis(), new UiInlineStyle(Map.of("gap", 3)).apply(base).flexBasis());
        if (!inlineAvailable()) {
            // Until the coordinated A2 schema is regenerated, strict authoring rejects the unknown key.
            assertThrows(IllegalArgumentException.class, () -> new UiInlineStyle(Map.of("flexBasis", "50%")));
            return;
        }
        Map<String, Object> absent = new LinkedHashMap<>();
        absent.put("flexBasis", null);
        assertEquals(base.flexBasis(), new UiInlineStyle(absent).apply(base).flexBasis());
        assertSame(UiFlexBasis.AUTO, new UiInlineStyle(Map.of("flexBasis", "auto")).apply(base).flexBasis());
        assertEquals(UiFlexBasis.logical(0), new UiInlineStyle(Map.of("flexBasis", 0)).apply(base).flexBasis());
        var inline = new UiInlineStyle(Map.of("flexBasis", "50%"));
        assertEquals("50%", inline.values().get("flexbasis"));
        assertThrows(UnsupportedOperationException.class, () -> inline.values().clear());
        UiStyle resolved = inline.apply(base);
        assertEquals(UiFlexBasis.fraction(.5f), resolved.flexBasis());
        assertSame(resolved.flexBasis(), inline.apply(UiStyle.DEFAULT).flexBasis());
        assertEquals(6f, resolved.gap());
        assertEquals(UiFlexBasis.logical(27), base.flexBasis());
        assertEquals(UiFlexBasis.fraction(1.5f), new UiInlineStyle(Map.of("flexBasis", "150%")).apply(base).flexBasis());
    }

    @Test void inlineMalformedValueFailsAtConstructionInEveryValidationMode() {
        for (Object value : List.of(-1, Double.NaN, Double.MAX_VALUE, "-2%", "1e2%", "3px", true)) {
            assertThrows(IllegalArgumentException.class, () -> new UiInlineStyle(Map.of("flexBasis", value)));
        }
    }

    private static UiNodeSpec leaf(String key, UiStyle style) {
        return UiNodeSpec.fromDetachedSnapshot(key, UiNodeType.SHAPE,
                UiProps.fromDetachedSnapshot(Map.of("intrinsicWidth", 20f, "intrinsicHeight", 10f)),
                style, "", null, Map.of(), Map.of(), List.of());
    }

    private static UiNodeSpec row(UiNodeSpec... children) {
        return UiNodeSpec.fromDetachedSnapshot("root", UiNodeType.ROW, UiProps.EMPTY,
                UiStyle.builder().padding(10).gap(4).build(), "", null, Map.of(), Map.of(), List.of(children));
    }

    private static UiStyle authored(Object value) {
        // Exercise the same native parser before A2's schema is published; exercise the
        // actual inline declaration once authoring validation permits the field.
        return inlineAvailable() ? new UiInlineStyle(Map.of("flexBasis", value)).apply(UiStyle.DEFAULT)
                : UiStyle.builder().flexBasis(parse(value)).build();
    }

    @Test void parsedPercentFollowsDefiniteViewportAndIntrinsicFallback() {
        var root = new UiReconciler().reconcile(null, row(leaf("a", authored("50%")), leaf("b", UiStyle.DEFAULT)));
        var engine = new UiLayoutEngine(new UiTextRenderer());
        engine.layout(root, null, 0, 0, 100, 50);
        assertEquals(40f, root.children().get(0).bounds().width(), .001f);
        assertEquals(54f, root.children().get(1).bounds().x(), .001f);
        engine.layout(root, null, 0, 0, UiLayoutProposal.INTRINSIC);
        assertEquals(20f, root.children().get(0).bounds().width(), .001f);
        assertEquals(34f, root.children().get(1).bounds().x(), .001f);
    }

    @Test void parsedZeroOverflowAndFixedSizePrecedenceReachLayout() {
        var root = new UiReconciler().reconcile(null, row(leaf("zero", authored(0)),
                leaf("overflow", authored("150%")), leaf("fixed", UiStyle.builder(authored("50%")).width(13).build())));
        new UiLayoutEngine(new UiTextRenderer()).layout(root, null, 0, 0, 100, 50);
        assertEquals(0f, root.children().get(0).bounds().width(), .001f);
        assertEquals(120f, root.children().get(1).bounds().width(), .001f);
        assertEquals(13f, root.children().get(2).bounds().width(), .001f);
    }

    @Test void parsedBasisChangesInvalidateRetainedLayout() {
        var reconciler = new UiReconciler();
        var root = reconciler.reconcile(null, row(leaf("a", authored("50%"))));
        var engine = new UiLayoutEngine(new UiTextRenderer());
        engine.layout(root, null, 0, 0, 100, 50);
        UiNode retained = root.children().get(0);
        assertEquals(40f, retained.bounds().width(), .001f);
        root = reconciler.reconcile(root, row(leaf("a", authored(15))));
        assertSame(retained, root.children().get(0));
        engine.layout(root, null, 0, 0, 100, 50);
        assertEquals(15f, retained.bounds().width(), .001f);
        root = reconciler.reconcile(root, row(leaf("a", authored("auto"))));
        assertSame(retained, root.children().get(0));
        engine.layout(root, null, 0, 0, 100, 50);
        assertEquals(20f, retained.bounds().width(), .001f);
    }
}
