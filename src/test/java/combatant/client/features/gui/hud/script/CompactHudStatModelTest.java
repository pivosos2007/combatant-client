/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.hud.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class CompactHudStatModelTest {
    @Test
    void templateProjectsTheSameMeasuredWidthsAsRetainedBounds() {
        for (float scale : new float[]{0.5f, 1.0f, 1.5f, 2.0f}) {
            for (float measured : new float[]{10.0f, 48.0f}) {
                float width = (48.0f + measured) * scale;
                float height = 20.0f * scale;
                var model = new CompactHudStatModel("fps").setVisible(true)
                        .setRoot(100.0f, 50.0f, width, height, 5.0f * scale, scale);
                model.value().set("9", "Onest", scale, 26.0f * scale, 4.0f * scale,
                        measured * scale, 0xFFFFFFFF);
                model.unit().set("FPS", "Onest-medium", scale, (28.0f + measured) * scale,
                        5.0f * scale, 15.0f * scale, 0xFFFFFFFF);
                for (boolean animated : new boolean[]{false, true}) {
                    model.animation().setDigitAnimation(animated, "8", 0.25f, 8.0f);
                    var props = model.toTemplateProps();
                    var bounds = model.runtimeBoundsPatches();
                    assertEquals(width, props.get("width"));
                    assertEquals(measured * scale, props.get("valueW"));
                    assertEquals(15.0f * scale, props.get("unitW"));
                    assertFalse(props.containsKey("reservedValueWidth"));
                    assertEquals(new UiBounds(100.0f, 50.0f, width, height), bounds.get("fill"));
                    assertEquals(props.get("valueW"), bounds.get(animated ? "digit:clip" : "value").width());
                    assertEquals(props.get("unitW"), bounds.get("unit").width());
                }
            }
        }
    }
}
