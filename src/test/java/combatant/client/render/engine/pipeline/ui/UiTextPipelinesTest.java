/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.pipeline.ui;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class UiTextPipelinesTest {
    @Test
    void allUiTextPipelinesDisableBackFaceCullingAndDepthWrite() throws IllegalAccessException {
        int checked = 0;
        for (Field field : UiTextPipelines.class.getDeclaredFields()) {
            if (!Modifier.isStatic(field.getModifiers()) || field.getType() != RenderPipeline.class) {
                continue;
            }
            RenderPipeline pipeline = (RenderPipeline) field.get(null);
            assertFalse(pipeline.isCull(), field.getName() + " must disable face culling for 2D UI/HUD quads");
            if (pipeline.getDepthStencilState() != null) {
                assertFalse(pipeline.getDepthStencilState().writeDepth(),
                        field.getName() + " must disable depth writes");
            }
            checked++;
        }
        assertTrue(checked >= 14, "Expected at least 14 UiTextPipelines constants, found " + checked);
    }
}
