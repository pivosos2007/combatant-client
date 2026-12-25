/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.primitive.impl;

import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.primitive.UiDrawOperation;
import combatant.client.render.engine.renderer.ui.primitive.UiQuadStreamComponent.QuadBatch;
import combatant.client.render.engine.renderer.ui.primitive.UiQuadStreamComponent.TexturedQuadBatch;
import java.util.function.Consumer;

public final class UiQuadStreamOperations {
    private UiQuadStreamOperations() {}

    public record QuadBatchCommand(Consumer<QuadBatch> consumer) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.quadStream().quadBatch(consumer);
        }
    }

    public record TexturedQuadBatchCommand(GpuTextureView samplerView, GpuSampler sampler, Consumer<TexturedQuadBatch> consumer) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.quadStream().texturedQuadBatch(samplerView, sampler, consumer);
        }
    }
}
