/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.input;

import combatant.client.config.values.ColorValue;
import combatant.client.config.values.NumberValue;
import combatant.client.render.engine.renderer.ui.runtime.action.UiSettingBinding;
import combatant.client.render.engine.renderer.ui.runtime.action.UiSettingEditCommand;
import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static combatant.client.render.engine.renderer.ui.runtime.input.UiControlCoordinates.Axis.*;
import static combatant.client.render.engine.renderer.ui.runtime.input.UiColorControlMapping.Channel.*;
import static org.junit.jupiter.api.Assertions.*;

class UiControlMappingTest {
    private static final UiBounds BOX = new UiBounds(10, 20, 100, 50);

    @Test void coordinateMappingClampsAndRejectsDegenerateGeometry() {
        assertEquals(0.5, UiControlCoordinates.fraction(BOX, HORIZONTAL, false, 60, 25));
        assertEquals(0.0, UiControlCoordinates.fraction(BOX, HORIZONTAL, false, -100, 25));
        assertEquals(1.0, UiControlCoordinates.fraction(BOX, VERTICAL, true, 10, 0));
        assertEquals(0.0, UiControlCoordinates.fraction(BOX, VERTICAL, true, 10, 100));
        assertTrue(Double.isNaN(UiControlCoordinates.fraction(UiBounds.ZERO, HORIZONTAL, false, 0, 0)));
        assertTrue(Double.isNaN(UiControlCoordinates.fraction(BOX, VERTICAL, false, Float.NaN, 0)));
    }

    @Test void longRangeNeverRoundsLimitsThroughDouble() {
        var range = new UiNumericControlMapping<>(9007199254740993L, 9007199254740997L, null);
        assertEquals(new UiSettingEditCommand.Int64(9007199254740993L), range.operand(0));
        assertEquals(new UiSettingEditCommand.Int64(9007199254740995L), range.operand(.5));
        assertEquals(new UiSettingEditCommand.Int64(9007199254740997L), range.operand(1));
        assertEquals(.5, range.fraction(9007199254740995L));
    }

    @Test void fullLongSpanAndUnalignedEndpoints() {
        var full = new UiNumericControlMapping<>(Long.MIN_VALUE, Long.MAX_VALUE, null);
        assertEquals(new UiSettingEditCommand.Int64(0), full.operand(.5));
        assertEquals(new UiSettingEditCommand.Int64(Long.MIN_VALUE), full.operand(-1));
        assertEquals(new UiSettingEditCommand.Int64(Long.MAX_VALUE), full.operand(2));
        var stepped = new UiNumericControlMapping<>(-7, 8, BigDecimal.valueOf(4));
        assertEquals(new UiSettingEditCommand.Int32(-3), stepped.operand(.2));
        assertEquals(new UiSettingEditCommand.Int32(8), stepped.operand(1));
    }

    @Test void quantizationUsesDecimalStepAndExactWireType() {
        var range = new UiNumericControlMapping<>(-1.0f, 1.0f, new BigDecimal("0.1"));
        assertEquals(new UiSettingEditCommand.Float32(.3f), range.operand(.65));
        assertNull(range.operand(Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> new UiNumericControlMapping<>(0, 2, new BigDecimal("0.5")));
        assertThrows(IllegalArgumentException.class, () -> new UiNumericControlMapping<>(0d, Double.POSITIVE_INFINITY, null));
    }

    @Test void continuousFloatingRangeDoesNotOverflow() {
        var range = new UiNumericControlMapping<>(-Double.MAX_VALUE, Double.MAX_VALUE, null);
        assertEquals(new UiSettingEditCommand.Float64(0), range.operand(.5));
        var value = (UiSettingEditCommand.Float64) range.operand(.75);
        assertTrue(Double.isFinite(value.value()));
        assertTrue(value.value() > 0);
    }

    @Test void numericProposalUsesCurrentBoundsAndNeverWritesModel() {
        var model = new NumberValue<>("size", 5, 0, 10);
        var mapping = UiNumericControlMapping.of(model, null);
        var view = new UiSettingBinding.View<>(0, 5, 5, false, true);
        var proposal = mapping.proposal(HORIZONTAL, true);
        assertEquals(new UiSettingEditCommand.Int32(7), proposal.at(view, new UiControlledDrag.Frame(BOX, new UiBounds(0, 0, 200, 30), 0, 0, 60, 5)));
        assertEquals(5, model.get().intValue());
        assertEquals(0, model.revision());
    }

    @Test void achromaticHueHintSurvivesGrayAndBlack() {
        var gray = UiColorControlMapping.at("#808080", false, .2, HUE, BOX, 60, 30);
        assertNotNull(gray);
        assertEquals(new UiSettingEditCommand.Color(0xFF808080, false), gray.operand());
        assertEquals(.5, gray.hueHint());
        var cyan = UiColorControlMapping.at("#000000", false, gray.hueHint(), SATURATION_VALUE, BOX, 110, 20);
        assertEquals(new UiSettingEditCommand.Color(0xFF00FFFF, false), cyan.operand());
        assertEquals(.5, cyan.hueHint());
    }

    @Test void hueAndAlphaPreserveRainbowFallbackAndUneditedChannels() {
        var alpha = UiColorControlMapping.at("RNB#80123456", true, 0, ALPHA, BOX, 60, 30);
        assertEquals(new UiSettingEditCommand.Color(0x80123456, true), alpha.operand());
        var hue = UiColorControlMapping.at("RNB#4000FF00", true, 0, HUE, BOX, 10, 30);
        assertEquals(new UiSettingEditCommand.Color(0x40FF0000, true), hue.operand());
        assertNull(UiColorControlMapping.at("#123456", false, 0, ALPHA, BOX, 60, 30));
        assertThrows(IllegalArgumentException.class, () -> UiColorControlMapping.proposal(false, ALPHA, () -> 0));
    }

    @Test void colorProposalRejectsInvalidLiteralAndGeometry() {
        assertNull(UiColorControlMapping.at("invalid", true, 0, HUE, BOX, 60, 30));
        assertNull(UiColorControlMapping.at("#FF0000", false, 0, SATURATION_VALUE,
                new UiBounds(0, 0, 100, 0), 50, 0));
        var proposal = UiColorControlMapping.proposal(true, ALPHA, () -> 0);
        var view = new UiSettingBinding.View<>(0, "#FF112233", "#FF112233", false, true);
        assertEquals(new UiSettingEditCommand.Color(0x00112233, false), proposal.at(view, new UiControlledDrag.Frame(BOX, BOX, 0, 0, 10, 30)));
        var chromatic = UiColorControlMapping.decode(new ColorValue.Semantic(0xFF00FF00, false), .8);
        assertEquals(1.0 / 3, chromatic.hue(), 1e-12);
    }
}
