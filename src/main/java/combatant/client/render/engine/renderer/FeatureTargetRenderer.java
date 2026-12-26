/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.commands.RenderPassDescriptor;
import com.mojang.renderpearl.api.pipeline.RenderPassLayout;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import org.jspecify.annotations.Nullable;

/** Dispatches a vanilla prepared feature frame into explicit Combatant-owned attachments. */
public final class FeatureTargetRenderer {
    private FeatureTargetRenderer() { }

    public enum Selection { ALL, OUTLINE, DEPTH }

    /** Draw one prepared player silhouette against both scene depth policies.
     * Preparing once avoids double-consuming the submit storage or extracting animations again.
     */
    public static void renderDepthPair(String mainLabel, String preLabel,
                                       FeatureRenderDispatcher dispatcher, SubmitNodeStorage storage,
                                       GpuTextureView mainColor, GpuTextureView mainDepth,
                                       GpuTextureView preColor, GpuTextureView preDepth) {
        try (FeatureRenderDispatcher.PreparedFrame prepared = dispatcher.prepareFrame(storage)) {
            renderPreparedDepth(mainLabel, prepared, mainColor, mainDepth);
            renderPreparedDepth(preLabel, prepared, preColor, preDepth);
        }
    }

    private static RenderPass createPass(String label, GpuTextureView color, @Nullable GpuTextureView depth) {
        RenderPassLayout layout = depth == null
                ? RenderPassLayout.simple(label, color.texture().getFormat())
                : RenderPassLayout.simple(label, color.texture().getFormat(), depth.texture().getFormat());
        RenderPassDescriptor.Builder builder = RenderPassDescriptor.builder(() -> label, layout);
        builder.withAttachment(color);
        if (depth != null) builder.withAttachment(depth);
        return RenderSystem.getDevice().createCommandEncoder().createRenderPass(builder.build());
    }

    private static void renderPreparedDepth(String label, FeatureRenderDispatcher.PreparedFrame prepared,
                                            GpuTextureView color, GpuTextureView depth) {
        try (RenderPass pass = createPass(label, color, depth)) {
            RenderSystem.bindDefaultUniforms(pass);
            prepared.executeSolid(pass);
            prepared.executeTranslucent(pass);
            prepared.executeTranslucentAfterTerrain(pass);
        }
    }

    public static boolean render(String label, FeatureRenderDispatcher dispatcher, SubmitNodeStorage storage,
                              GpuTextureView color, @Nullable GpuTextureView depth, Selection selection) {
        if (color == null) throw new IllegalArgumentException("Color attachment required: " + label);
        try (FeatureRenderDispatcher.PreparedFrame prepared = dispatcher.prepareFrame(storage);
             RenderPass pass = createPass(label, color, depth)) {
            RenderSystem.bindDefaultUniforms(pass);
            switch (selection) {
                case ALL -> FeatureRenderDispatcher.renderAllFeatures(pass, prepared);
                case OUTLINE -> {
                    if (!prepared.hasAnyOutline()) return false;
                    prepared.executeOutline(pass);
                }
                case DEPTH -> {
                    prepared.executeSolid(pass);
                    prepared.executeTranslucent(pass);
                    prepared.executeTranslucentAfterTerrain(pass);
                }
            }
            return true;
        }
    }
}
