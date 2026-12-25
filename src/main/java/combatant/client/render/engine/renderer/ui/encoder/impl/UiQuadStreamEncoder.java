/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.encoder.impl;

import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.renderer.ui.DrawBatch;
import combatant.client.render.engine.renderer.ui.batch.UiBatchDescriptors;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.primitive.UiQuadStreamComponent;
import combatant.client.render.engine.uniform.MeshBuilder;
import java.util.function.Consumer;

import static combatant.client.render.engine.renderer.ui.draw.impl.UiMeshGeometry.appendFlatGeometryVertex;

public final class UiQuadStreamEncoder {
    private final UiDrawContext context;


    public UiQuadStreamEncoder(UiDrawContext context) {
        this.context = context;
    }

    private double drawOpacity() {
        return context.effectiveOpacity();
    }

    public void quadBatch(Consumer<UiQuadStreamComponent.QuadBatch> consumer) {
        if (consumer == null) return;

        boolean auto = context.beginAutoBatch();
        DrawBatch batch = context.batches().getOrCreate(UiBatchDescriptors.SHAPE, null, null);
        if (batch == null) {
            context.endAutoBatch(auto);
            return;
        }

        MeshBuilder mesh = batch.mesh;
        mesh.alpha = drawOpacity();
        QuadBatch quadBatch = new QuadBatch(mesh);
        try {
            consumer.accept(quadBatch);
        } finally {
            context.endAutoBatch(auto);
        }
    }

    public void texturedQuadBatch(GpuTextureView samplerView, GpuSampler sampler, Consumer<UiQuadStreamComponent.TexturedQuadBatch> consumer) {
        if (consumer == null || samplerView == null || sampler == null) return;

        boolean auto = context.beginAutoBatch();
        DrawBatch batch = context.batches().getOrCreate(UiBatchDescriptors.TEXTURED, samplerView, sampler);
        if (batch == null) {
            context.endAutoBatch(auto);
            return;
        }
        MeshBuilder mesh = batch.mesh;
        mesh.alpha = drawOpacity();
        try {
            consumer.accept(new TexturedQuadBatch(mesh));
        } finally {
            context.endAutoBatch(auto);
        }
    }

    private static final class QuadBatch implements UiQuadStreamComponent.QuadBatch {
        private final MeshBuilder mesh;

        private QuadBatch(MeshBuilder mesh) {
            this.mesh = mesh;
        }

        public void quad(double x, double y, double width, double height, int argb) {
            quad(x, y, width, height, argb, argb, argb, argb);
        }

        public void quad(double x, double y, double width, double height,
                         int cTopLeft, int cTopRight, int cBottomRight, int cBottomLeft) {
            UiSdfMeshWriter.appendGeometryQuad(mesh, x, y, width, height,
                    cTopLeft, cTopRight, cBottomRight, cBottomLeft);
        }

        /** Arbitrary convex quad with per-corner colours, wound either way; for CPU-projected geometry. */
        public void quad(double x1, double y1, int c1, double x2, double y2, int c2,
                         double x3, double y3, int c3, double x4, double y4, int c4) {
            mesh.ensureQuadCapacity();
            int i1 = appendFlatGeometryVertex(mesh, x1, y1, c1);
            int i2 = appendFlatGeometryVertex(mesh, x2, y2, c2);
            int i3 = appendFlatGeometryVertex(mesh, x3, y3, c3);
            int i4 = appendFlatGeometryVertex(mesh, x4, y4, c4);
            double area = (x1 * y2 - x2 * y1) + (x2 * y3 - x3 * y2) + (x3 * y4 - x4 * y3) + (x4 * y1 - x1 * y4);
            // The UI pipeline culls back faces, so keep the winding appendGeometryQuad produces.
            if (area >= 0.0) {
                mesh.quad(i1, i4, i3, i2);
            } else {
                mesh.quad(i1, i2, i3, i4);
            }
        }
    }

    private static final class TexturedQuadBatch implements UiQuadStreamComponent.TexturedQuadBatch {
        private final MeshBuilder mesh;

        private TexturedQuadBatch(MeshBuilder mesh) {
            this.mesh = mesh;
        }

        /** Axis-aligned textured rect with one multiply colour. */
        public void quad(double x, double y, double width, double height,
                         float u0, float v0, float u1, float v1, int argb) {
            quad(x, y, u0, v0, argb, x + width, y, u1, v0, argb,
                    x + width, y + height, u1, v1, argb, x, y + height, u0, v1, argb);
        }

        /** Arbitrary convex quad, wound either way; for CPU-projected geometry. */
        public void quad(double x1, double y1, float u1, float v1, int c1,
                         double x2, double y2, float u2, float v2, int c2,
                         double x3, double y3, float u3, float v3, int c3,
                         double x4, double y4, float u4, float v4, int c4) {
            mesh.ensureQuadCapacity();
            int i1 = mesh.vec2(x1, y1).raw2(u1, v1).color((c1 >>> 16) & 0xFF, (c1 >>> 8) & 0xFF, c1 & 0xFF, (c1 >>> 24) & 0xFF).next();
            int i2 = mesh.vec2(x2, y2).raw2(u2, v2).color((c2 >>> 16) & 0xFF, (c2 >>> 8) & 0xFF, c2 & 0xFF, (c2 >>> 24) & 0xFF).next();
            int i3 = mesh.vec2(x3, y3).raw2(u3, v3).color((c3 >>> 16) & 0xFF, (c3 >>> 8) & 0xFF, c3 & 0xFF, (c3 >>> 24) & 0xFF).next();
            int i4 = mesh.vec2(x4, y4).raw2(u4, v4).color((c4 >>> 16) & 0xFF, (c4 >>> 8) & 0xFF, c4 & 0xFF, (c4 >>> 24) & 0xFF).next();
            double area = (x1 * y2 - x2 * y1) + (x2 * y3 - x3 * y2) + (x3 * y4 - x4 * y3) + (x4 * y1 - x1 * y4);
            // Same winding rule as QuadBatch: the UI pipeline culls back faces.
            if (area >= 0.0) {
                mesh.quad(i1, i4, i3, i2);
            } else {
                mesh.quad(i1, i2, i3, i4);
            }
        }
    }
}
