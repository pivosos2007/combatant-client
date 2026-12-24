/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.input;

import combatant.client.render.engine.renderer.ui.runtime.action.UiSettingEditCommand;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class UiTextDraftCodecTest {
    @Test void integersAreExactAndOverflowIsRejected() {
        assertEquals(new UiSettingEditCommand.Int32(Integer.MIN_VALUE), UiTextDraftCodec.INT32.decode("-2147483648"));
        assertNull(UiTextDraftCodec.INT32.decode("2147483648"));
        assertEquals(new UiSettingEditCommand.Int64(9007199254740993L), UiTextDraftCodec.INT64.decode("9007199254740993"));
        assertEquals(new UiSettingEditCommand.Int64(Long.MIN_VALUE), UiTextDraftCodec.INT64.decode("-9223372036854775808"));
        assertNull(UiTextDraftCodec.INT64.decode("9223372036854775808"));
        assertNull(UiTextDraftCodec.INT64.decode("1.0"));
        assertNull(UiTextDraftCodec.INT64.decode("1e2"));
    }

    @Test void incompleteAndNonDecimalDraftsNeverProduceOperands() {
        for (String invalid : new String[]{"", "-", "+", ".", "-.", "1e", "1e-", "NaN", "Infinity", "0x1p0",
                "2f", "1,2", " 1", "1 ", "1_0", "１", "0".repeat(257)}) {
            assertNull(UiTextDraftCodec.FLOAT32.decode(invalid));
            assertNull(UiTextDraftCodec.FLOAT64.decode(invalid));
        }
        assertEquals(new UiSettingEditCommand.Float64(0.5), UiTextDraftCodec.FLOAT64.decode("+.5"));
        assertEquals(new UiSettingEditCommand.Float32(125f), UiTextDraftCodec.FLOAT32.decode("1.25e2"));
    }

    @Test void finiteFloatTypesRoundTripAndPreserveSignedZero() {
        for (float value : new float[]{-0f, Float.MIN_VALUE, Float.MAX_VALUE, -0.1234567f}) {
            var operand = (UiSettingEditCommand.Float32) UiTextDraftCodec.FLOAT32.decode(UiTextDraftCodec.FLOAT32.format(value));
            assertEquals(Float.floatToRawIntBits(value), Float.floatToRawIntBits(operand.value()));
        }
        for (double value : new double[]{-0d, Double.MIN_VALUE, Double.MAX_VALUE, -0.12345678901234567d}) {
            var operand = (UiSettingEditCommand.Float64) UiTextDraftCodec.FLOAT64.decode(UiTextDraftCodec.FLOAT64.format(value));
            assertEquals(Double.doubleToRawLongBits(value), Double.doubleToRawLongBits(operand.value()));
        }
        assertNull(UiTextDraftCodec.FLOAT32.decode("1e100"));
        assertNull(UiTextDraftCodec.FLOAT64.decode("1e1000"));
        assertNull(UiTextDraftCodec.FLOAT32.decode("1e-100"));
        assertNull(UiTextDraftCodec.FLOAT64.decode("1e-1000"));
        assertEquals(new UiSettingEditCommand.Float64(-0d), UiTextDraftCodec.FLOAT64.decode("-0e-1000"));
    }
}
