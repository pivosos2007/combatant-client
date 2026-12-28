/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class UiPassCompilerReasonTest {
    @Test
    void cachedReasonAndLabelTablesMatchAll64FlagCombinations() {
        for (int mask = 0; mask < 64; mask++) {
            StringBuilder expected = new StringBuilder();
            if ((mask & 1) != 0) append(expected, "mixed_items");
            if ((mask & (1 << 1)) != 0) append(expected, "blur_capture");
            if ((mask & (1 << 2)) != 0) append(expected, "prepared_glass");
            if ((mask & (1 << 3)) != 0) append(expected, "climate_refraction_capture");
            if ((mask & (1 << 4)) != 0) append(expected, "shader_material_scene_capture");
            if ((mask & (1 << 5)) != 0) append(expected, "unknown_entry");
            String reason = expected.isEmpty() ? "unsupported_order" : expected.toString();

            assertEquals(reason, UiPassCompiler.captureAwareReasonForMask(mask));
            assertEquals("Ui.CaptureAwareSequence[" + reason + "]", UiPassCompiler.captureAwareLabelForMask(mask));
            assertSame(UiPassCompiler.captureAwareReasonForMask(mask), UiPassCompiler.captureAwareReasonForMask(mask));
            assertSame(UiPassCompiler.captureAwareLabelForMask(mask), UiPassCompiler.captureAwareLabelForMask(mask));
            assertTrue(UiPassCompiler.captureAwareLabelForMask(mask).startsWith("Ui.CaptureAwareSequence["));
        }
    }

    private static void append(StringBuilder target, String reason) {
        if (!target.isEmpty()) target.append('+');
        target.append(reason);
    }
}
