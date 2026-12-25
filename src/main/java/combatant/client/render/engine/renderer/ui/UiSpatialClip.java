/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui;

import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.core.ViewportContext;
import combatant.client.render.engine.pipeline.ui.UiGeometryPipelines;
import combatant.client.render.engine.renderer.MeshRenderer;
import combatant.client.render.engine.renderer.ui.clip.UiClipSnapshot;
import combatant.client.render.engine.rhi.resource.TransientTargetDescriptor;
import combatant.client.render.engine.rhi.scissor.GlobalScissorState;
import combatant.client.render.engine.uniform.MeshBuilder;
import combatant.client.render.engine.uniform.impl.UIBatchUniforms;
import combatant.client.render.helpers.ClipFunction;
import combatant.client.render.helpers.ScissorFunction;
import org.jetbrains.annotations.Nullable;

/** Execution-local parent boundary. Filter support and producer-local clips are independent of it. */
record UiSpatialClip(UiClipSnapshot shape, @Nullable GlobalScissorState.Snapshot scissor,
                     @Nullable ViewportContext viewport) {
    static final int MASK_PRESENT = 1 << 5;

    static UiSpatialClip capture() {
        var shape = ClipFunction.currentSnapshot();
        var scissor = GlobalScissorState.snapshot();
        if (!UiPassCompiler.matchesScissor(ScissorFunction.currentSnapshot(), scissor)
                || (scissor == null && GlobalScissorState.logicalSnapshot() != null))
            throw new IllegalStateException("Spatial composition requires an applied parent scissor");
        var viewport = shape.active() || scissor != null ? UiNativeClip.compatibleViewport() : null;
        if ((shape.active() || scissor != null) && (viewport == null
                || !Float.isFinite(viewport.width()) || !Float.isFinite(viewport.height())
                || viewport.width() <= 0f || viewport.height() <= 0f))
            throw new IllegalArgumentException("Spatial clipping requires a screen viewport");
        return new UiSpatialClip(shape, scissor, viewport);
    }

    boolean active() { return shape.active() || scissor != null; }

    void requireViewport(ViewportContext current) {
        if (active() && !current.equals(viewport))
            throw new IllegalStateException("Spatial clip viewport changed during isolated recording");
    }

    static TransientTargetDescriptor descriptor(int width, int height) {
        return TransientTargetDescriptor.frame("ui-final-spatial-clip", width, height, false, "UiSpatialClip");
    }

    void withUnclipped(Runnable action) {
        if (active()) unclipped(action);
        else action.run();
    }

    /** Scoped detach, not suspension: new producer-local scissor scopes must remain effective. */
    static void unclipped(Runnable action) {
        ScissorFunction.withReplayScope(() -> {
            if (GlobalScissorState.snapshot() == null && GlobalScissorState.logicalSnapshot() != null)
                throw new IllegalStateException("Cannot detach a suspended scissor");
            while (GlobalScissorState.isSet()) GlobalScissorState.pop();
            ClipFunction.withCapturedSnapshot(UiClipSnapshot.NONE, action);
        });
    }

    static boolean intersects(@Nullable GlobalScissorState.Snapshot rect, int width, int height) {
        return width > 0 && height > 0 && (rect == null || (rect.width() > 0 && rect.height() > 0
                && rect.x() < width && rect.y() < height
                && (long) rect.x() + rect.width() > 0 && (long) rect.y() + rect.height() > 0));
    }

    /** The caller clears the independent mask first. Reuse the canonical analytic clip shader;
     * the RHI scissor supplies the binary intersection in its existing framebuffer convention.
     */
    void render(GpuTextureView mask, ViewportContext current) {
        requireViewport(current);
        if (!active()) throw new IllegalStateException("No final clip");
        if (!intersects(scissor, mask.getWidth(0), mask.getHeight(0))) return;
        if (!UiNativeClip.compatibleTarget(mask, current, null))
            throw new IllegalArgumentException("Incompatible final clip attachment");
        var pipeline = shape.active() ? UiGeometryPipelines.UI_COLORED_ANALYTIC_CLIP : UiGeometryPipelines.UI_COLORED;
        try (var mesh = new MeshBuilder(pipeline)) {
            mesh.reserve(4, 6);
            mesh.beginScreen();
            int a = mesh.raw2(0, 0).colorArgb(-1).next();
            int b = mesh.raw2(0, current.height()).colorArgb(-1).next();
            int c = mesh.raw2(current.width(), current.height()).colorArgb(-1).next();
            int d = mesh.raw2(current.width(), 0).colorArgb(-1).next();
            mesh.quad(a, b, c, d);
            mesh.end();
            if (shape.active()) UIBatchUniforms.update(mask.getWidth(0), mask.getHeight(0));
            var batchUniform = shape.active() ? UIBatchUniforms.get() : null;
            GlobalScissorState.withRestoredState(() -> {
                if (scissor != null) GlobalScissorState.push(scissor.x(), scissor.y(),
                        Math.min(scissor.width(), mask.getWidth(0) - scissor.x()),
                        Math.min(scissor.height(), mask.getHeight(0) - scissor.y()));
                UiPassExecutor.invalidateCapturedWrite(mask);
                var draw = MeshRenderer.begin().attachments(mask, null).pipeline(pipeline).mesh(mesh);
                if (shape.active()) draw.uniform("UIBatch", batchUniform).analyticClip(shape);
                draw.end();
            });
        }
    }
}
