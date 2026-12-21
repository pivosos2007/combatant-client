/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.rhi.shader;

import com.mojang.renderpearl.api.GpuFormat;
import combatant.client.render.engine.rhi.pipeline.VertexLayoutSpec;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Native tessellated graphics pipeline declaration, separate from Blaze3D RenderPipeline.
 * Construction checks logical arguments but does not allocate or compile the pipeline.
 * A valid logical patch size may still exceed a device's limit.
 *
 * @param label diagnostic label; null or blank selects the vertex shader identifier
 * @param vertexShader non-null vertex shader resource identifier
 * @param tessControlShader non-null tessellation-control resource identifier
 * @param tessEvaluationShader non-null tessellation-evaluation resource identifier
 * @param geometryShader optional geometry shader resource identifier
 * @param fragmentShader non-null fragment shader resource identifier
 * @param vertexLayout vertex input layout with a non-null native format
 * @param controlPoints input control points per patch, from 1 through 32
 * @param resources declared bindings; null selects the empty layout
 * @param blendMode blending policy; null selects premultiplied alpha
 * @param depthMode depth policy; null selects disabled
 * @param cullMode culling policy; null selects none
 * @param colorFormats nonempty ordered attachment formats, copied on construction
 * @param depthFormat depth attachment format; required when depth is enabled
 * @param samples requested sample count: 1, 2, 4, 8 or 16
 */
public record PatchPipelineDescriptor(String label,
                                      Identifier vertexShader,
                                      Identifier tessControlShader,
                                      Identifier tessEvaluationShader,
                                      @Nullable Identifier geometryShader,
                                      Identifier fragmentShader,
                                      VertexLayoutSpec vertexLayout,
                                      int controlPoints,
                                      ShaderResourceLayout resources,
                                      AdvancedBlendMode blendMode,
                                      AdvancedDepthMode depthMode,
                                      AdvancedCullMode cullMode,
                                      List<GpuFormat> colorFormats,
                                      @Nullable GpuFormat depthFormat,
                                      int samples) implements NativeGraphicsDescriptor {
    /**
     * Copies the ordered color formats and normalizes optional state. Does not validate
     * format aspects, hardware sample support or shader compatibility.
     *
     * @throws IllegalArgumentException if a required shader or native vertex layout is
     *         missing, control points are outside [1, 32], color formats are absent or
     *         contain null, the sample count is not allowed, or depth is enabled without a format
     */
    public PatchPipelineDescriptor {
        if (vertexShader == null || tessControlShader == null || tessEvaluationShader == null || fragmentShader == null) {
            throw new IllegalArgumentException("patch pipeline requires vertex/tess-control/tess-evaluation/fragment stages");
        }
        if (vertexLayout == null || vertexLayout.nativeFormat() == null) {
            throw new IllegalArgumentException("patch pipeline requires a native vertex layout");
        }
        if (controlPoints < 1 || controlPoints > 32) {
            throw new IllegalArgumentException("controlPoints must be in [1, 32]");
        }
        if (colorFormats == null || colorFormats.isEmpty() || colorFormats.stream().anyMatch(java.util.Objects::isNull)) {
            throw new IllegalArgumentException("patch pipeline requires at least one color format");
        }
        colorFormats = List.copyOf(colorFormats);
        if (samples != 1 && samples != 2 && samples != 4 && samples != 8 && samples != 16) {
            throw new IllegalArgumentException("unsupported patch sample count: " + samples);
        }
        label = label == null || label.isBlank() ? vertexShader.toString() : label;
        resources = resources == null ? ShaderResourceLayout.EMPTY : resources;
        blendMode = blendMode == null ? AdvancedBlendMode.PREMULTIPLIED_ALPHA : blendMode;
        depthMode = depthMode == null ? AdvancedDepthMode.DISABLED : depthMode;
        cullMode = cullMode == null ? AdvancedCullMode.NONE : cullMode;
        if (depthMode != AdvancedDepthMode.DISABLED && depthFormat == null) {
            throw new IllegalArgumentException("depthFormat is required when depth is enabled");
        }
    }

    /**
     * Creates a single-color-attachment patch declaration. Other arguments follow the
     * canonical constructor's defaults and validation.
     *
     * @param label diagnostic label
     * @param vertexShader vertex shader identifier
     * @param tessControlShader tessellation-control shader identifier
     * @param tessEvaluationShader tessellation-evaluation shader identifier
     * @param geometryShader optional geometry shader identifier
     * @param fragmentShader fragment shader identifier
     * @param vertexLayout native vertex input layout
     * @param controlPoints input control points per patch
     * @param resources declared resource layout
     * @param blendMode requested blending policy
     * @param depthMode requested depth policy
     * @param cullMode requested culling policy
     * @param colorFormat non-null format of the sole color attachment
     * @param depthFormat optional depth format
     * @param samples requested rasterization sample count
     * @throws NullPointerException if colorFormat is null
     * @throws IllegalArgumentException if another canonical constructor constraint is violated
     */
    public PatchPipelineDescriptor(String label,
                                   Identifier vertexShader,
                                   Identifier tessControlShader,
                                   Identifier tessEvaluationShader,
                                   @Nullable Identifier geometryShader,
                                   Identifier fragmentShader,
                                   VertexLayoutSpec vertexLayout,
                                   int controlPoints,
                                   ShaderResourceLayout resources,
                                   AdvancedBlendMode blendMode,
                                   AdvancedDepthMode depthMode,
                                   AdvancedCullMode cullMode,
                                   GpuFormat colorFormat,
                                   @Nullable GpuFormat depthFormat,
                                   int samples) {
        this(label, vertexShader, tessControlShader, tessEvaluationShader, geometryShader, fragmentShader,
                vertexLayout, controlPoints, resources, blendMode, depthMode, cullMode,
                List.of(colorFormat), depthFormat, samples);
    }

    /**
     * @return the sole color attachment format
     * @throws IllegalStateException if the declaration contains multiple color attachments
     */
    public GpuFormat colorFormat() {
        if (colorFormats.size() != 1) {
            throw new IllegalStateException("Patch pipeline has " + colorFormats.size() + " color attachments");
        }
        return colorFormats.get(0);
    }
}
