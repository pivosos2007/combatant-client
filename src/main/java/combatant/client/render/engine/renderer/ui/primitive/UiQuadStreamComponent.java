/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.primitive;

import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.renderer.ui.primitive.impl.UiQuadStreamOperations;
import java.util.function.Consumer;

public final class UiQuadStreamComponent {
    private UiQuadStreamComponent() {}

    public static UiDrawOperation quadBatch(Consumer<QuadBatch> consumer) {
        return new UiQuadStreamOperations.QuadBatchCommand(consumer);
    }

    public static UiDrawOperation texturedQuadBatch(GpuTextureView samplerView, GpuSampler sampler, Consumer<TexturedQuadBatch> consumer) {
        return new UiQuadStreamOperations.TexturedQuadBatchCommand(samplerView, sampler, consumer);
    }

    public interface QuadBatch {
        void quad(double x, double y, double width, double height, int argb);

        void quad(double x, double y, double width, double height,
                         int cTopLeft, int cTopRight, int cBottomRight, int cBottomLeft);

        void quad(double x1, double y1, int c1, double x2, double y2, int c2,
                         double x3, double y3, int c3, double x4, double y4, int c4);
    }

    public interface TexturedQuadBatch {
        void quad(double x, double y, double width, double height,
                         float u0, float v0, float u1, float v1, int argb);

        void quad(double x1, double y1, float u1, float v1, int c1,
                         double x2, double y2, float u2, float v2, int c2,
                         double x3, double y3, float u3, float v3, int c3,
                         double x4, double y4, float u4, float v4, int c4);
    }
}
