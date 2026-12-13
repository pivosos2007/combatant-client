/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui;

import combatant.client.render.engine.rhi.shader.ShaderResourceKind;
import combatant.client.render.engine.ui.material.UiMaterialLightingSpec.Source;
import combatant.client.render.engine.ui.material.UiMaterialRegistry;
import combatant.client.render.engine.ui.material.UiShaderMaterialSpec;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

final class UiShaderSceneMaterialTest {
    private static UiMaterialRegistry.Definition<UiShaderMaterialSpec> definition(Source source) {
        return UiShaderMaterialSpec.definition(Identifier.fromNamespaceAndPath("test", "scene"),
                Identifier.fromNamespaceAndPath("combatant", "shaders/ui/materials/custom/scene_tint.glsl"),
                List.of(new UiShaderMaterialSpec.Scalar("intensity", UiMaterialRegistry.Unit.FRACTION, 0f, 1f, .5f)),
                List.of(), new UiShaderMaterialSpec.Scene("backdrop", source));
    }

    @Test void sceneSourceIsReadOnlyAndConsumesNoParameterWord() {
        var def = definition(Source.CURRENT_TARGET);
        var material = def.instantiate(Map.of("intensity", .2f));
        assertEquals(Source.CURRENT_TARGET, material.value().sceneSource());
        assertEquals(Source.CURRENT_TARGET, material.requiredInputs().lighting());
        assertEquals(1, material.value().wordCount());
        assertEquals(1, material.value().sampledInputCount());
        assertFalse(material.requiredInputs().materialTexture());
        assertThrows(IllegalArgumentException.class, () -> material.with(Map.of("backdrop", Source.CAPTURED_SCENE)));
        assertThrows(IllegalArgumentException.class, () -> definition(Source.NONE));
    }

    @Test void sceneSourceDoesNotChangePipelineLayoutOrIdentity() {
        var current = definition(Source.CURRENT_TARGET).defaults();
        var world = definition(Source.CAPTURED_SCENE).defaults();
        for (int clip = 0; clip < 3; clip++) for (int response = 0; response < 3; response++) {
            for (boolean paint : new boolean[]{false, true}) for (boolean storage : new boolean[]{false, true}) {
                var pipeline = UiNativeTablePaint.descriptor(clip, paint, response, current, true, storage);
                assertEquals(pipeline, UiNativeTablePaint.descriptor(clip, paint, response, world, true, storage));
                assertEquals(ShaderResourceKind.SAMPLED_TEXTURE, pipeline.resources().slot(10).kind());
            }
        }
    }
}
