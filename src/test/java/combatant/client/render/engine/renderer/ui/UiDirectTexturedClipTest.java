/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import combatant.client.render.engine.pipeline.ui.MapTilePipelines;
import combatant.client.render.engine.pipeline.ui.UiTexturePipelines;
import combatant.client.render.engine.renderer.ui.clip.UiClipSnapshot;
import combatant.client.render.engine.renderer.ui.clip.UiClipStack;
import combatant.client.render.engine.shader.CombatantShaderSources;
import combatant.client.render.engine.ui.geometry.UiShape;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class UiDirectTexturedClipTest {
    @Test
    void encodedTilesAndStandardTexturesSelectTheirOwnClipVariants() {
        UiClipStack stack = new UiClipStack();
        stack.push(UiShape.roundedRect(4, 8, 160, 90, 8));
        UiClipSnapshot captured = stack.push(UiShape.rect(12, 16, 96, 64));
        stack.clear();
        assertTrue(captured.active());
        assertEquals(2, captured.primitives().size());
        assertVariant(MapTilePipelines.UI_MAP_TILE_LIGHT,
                MapTilePipelines.UI_MAP_TILE_LIGHT_ANALYTIC_CLIP, captured);
        assertVariant(MapTilePipelines.UI_MAP_TILE_OPAQUE,
                MapTilePipelines.UI_MAP_TILE_OPAQUE_ANALYTIC_CLIP, captured);
        assertVariant(UiTexturePipelines.UI_TEXTURED,
                UiTexturePipelines.UI_TEXTURED_ANALYTIC_CLIP, captured);
        assertVariant(UiTexturePipelines.UI_TEXTURED_FAST,
                UiTexturePipelines.UI_TEXTURED_FAST_ANALYTIC_CLIP, captured);
        assertVariant(UiTexturePipelines.UI_TEXTURED_PREMULTIPLIED_ALPHA,
                UiTexturePipelines.UI_TEXTURED_PREMULTIPLIED_ALPHA_ANALYTIC_CLIP, captured);
    }

    @Test
    void unsupportedEncodingCannotSilentlyDrawOutsideActiveClip() {
        RenderPipeline base = UiTexturePipelines.UI_TEXTURED_ADDITIVE_TRANSFORMED;
        assertSame(base, UiDirectTexturedRenderer.pipelineForClip(base, UiClipSnapshot.NONE));
        UiClipSnapshot clip = new UiClipStack().push(UiShape.rect(0, 0, 10, 10));
        var failure = assertThrows(IllegalStateException.class,
                () -> UiDirectTexturedRenderer.pipelineForClip(base, clip));
        assertTrue(failure.getMessage().contains("ANALYTIC_CLIP"));
    }

    private static void assertVariant(RenderPipeline base, RenderPipeline clipped, UiClipSnapshot snapshot) {
        assertSame(base, UiDirectTexturedRenderer.pipelineForClip(base, UiClipSnapshot.NONE));
        assertSame(clipped, UiDirectTexturedRenderer.pipelineForClip(base, snapshot));
        assertSame(clipped, UiDirectTexturedRenderer.pipelineForClip(clipped, snapshot));
        assertSame(base.getVertexFormatBinding(0), clipped.getVertexFormatBinding(0));
        assertEquals(base.getPrimitiveTopology(), clipped.getPrimitiveTopology());
        assertEquals(base.getShaders().get(ShaderType.VERTEX), clipped.getShaders().get(ShaderType.VERTEX));
        assertEquals(base.getColorTargetStates().getFirst().blendFunction(),
                clipped.getColorTargetStates().getFirst().blendFunction());
        assertTrue(CombatantShaderSources.isAnalyticClipVariant(clipped.getShaders().get(ShaderType.FRAGMENT)));
    }
}
