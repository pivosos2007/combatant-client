/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui;

import combatant.client.render.engine.pipeline.ui.UiTextPipelines;
import combatant.client.render.engine.rhi.shader.AdvancedBlendMode;
import combatant.client.render.engine.rhi.shader.ShaderResourceKind;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class UiNativeGlassTextTest {
    @Test
    void exactPipelineSelectionAndMaterialOverride() {
        for (var mode : UiNativeGlassText.Mode.values()) {
            if (mode != UiNativeGlassText.Mode.BLEND)
                assertSame(mode, UiNativeGlassText.Mode.resolve(mode.base, false));
            assertSame(UiNativeGlassText.Mode.BLEND, UiNativeGlassText.Mode.resolve(mode.base, true));
        }
        assertNull(UiNativeGlassText.Mode.resolve(UiTextPipelines.UI_TEXT_MSDF_FAST, false));
        assertNull(UiNativeGlassText.Mode.resolve(UiTextPipelines.UI_TEXT_MSDF_GLASS_BLEND_FAST, false));
    }

    @Test
    void allNativeDescriptorsHaveExactResourceSlots() {
        for (var mode : UiNativeGlassText.Mode.values()) {
            for (boolean storage : new boolean[]{true, false}) {
                var descriptor = storage ? mode.storage : mode.sampled;
                var resources = descriptor.resources();
                assertEquals(AdvancedBlendMode.ALPHA, descriptor.blendMode());
                assertEquals(ShaderResourceKind.UNIFORM_BUFFER, resources.slot(0).kind());
                assertEquals(ShaderResourceKind.SAMPLED_TEXTURE, resources.slot(1).kind());
                assertEquals(storage ? ShaderResourceKind.STORAGE_BUFFER : ShaderResourceKind.SAMPLED_TEXTURE,
                        resources.slot(2).kind());
                if (storage) assertNull(resources.slot(3));
                else assertEquals(ShaderResourceKind.UNIFORM_BUFFER, resources.slot(3).kind());
                assertEquals(ShaderResourceKind.UNIFORM_BUFFER, resources.slot(4).kind());
                assertEquals(ShaderResourceKind.SAMPLED_TEXTURE, resources.slot(5).kind());
                if (mode.scene) assertEquals(ShaderResourceKind.SAMPLED_TEXTURE, resources.slot(6).kind());
                else assertNull(resources.slot(6));
                if (mode == UiNativeGlassText.Mode.DEFAULT || mode == UiNativeGlassText.Mode.BLEND)
                    assertEquals(ShaderResourceKind.UNIFORM_BUFFER, resources.slot(7).kind());
                else assertNull(resources.slot(7));
            }
        }
    }

    @Test
    void effectVariantsExtendOnlyTheReadTableAndStateSlots() {
        for (var mode : UiNativeGlassText.Mode.values()) {
            for (boolean storage : new boolean[]{true, false}) {
                var plain = storage ? mode.storage : mode.sampled;
                for (boolean responseStorage : new boolean[]{false, true}) {
                    var effect = mode.effectVariants().descriptor(storage, responseStorage);
                    assertSame(effect, mode.effectVariants().descriptor(storage, responseStorage));
                    assertNull(plain.resources().slot(8));
                    assertNull(plain.resources().slot(9));
                    assertEquals(responseStorage ? ShaderResourceKind.STORAGE_BUFFER : ShaderResourceKind.SAMPLED_TEXTURE,
                            effect.resources().slot(8).kind());
                    assertEquals(ShaderResourceKind.UNIFORM_BUFFER, effect.resources().slot(9).kind());
                    assertEquals(plain.resources().slots().size() + 2, effect.resources().slots().size());
                    for (var slot : plain.resources().slots()) assertEquals(slot, effect.resources().slot(slot.binding()));
                    assertEquals(plain.blendMode(), effect.blendMode());
                    assertEquals(plain.vertexLayout(), effect.vertexLayout());
                }
            }
        }
    }

}
