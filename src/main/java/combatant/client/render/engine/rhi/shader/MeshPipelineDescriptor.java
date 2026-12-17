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
 * Native vertex/fragment triangle pipeline declaration for ordinary vertex input or SSBO
 * vertex fetch and indexed indirect draws. It does not declare hardware mesh/task shaders.
 * Construction checks logical arguments but neither queries hardware support nor compiles shaders.
 *
 * @param label diagnostic label; null or blank selects the vertex shader identifier
 * @param vertexShader non-null vertex shader resource identifier
 * @param fragmentShader non-null fragment shader resource identifier
 * @param vertexLayout vertex input layout with a non-null native format
 * @param resources declared bindings; null selects the empty layout
 * @param blendMode blending policy; null selects premultiplied alpha
 * @param depthMode depth policy; null selects disabled
 * @param cullMode culling policy; null selects none
 * @param colorFormats nonempty ordered attachment formats, copied on construction
 * @param depthFormat depth attachment format; required when depth is enabled
 * @param samples requested sample count: 1, 2, 4, 8 or 16
 */
public record MeshPipelineDescriptor(String label, Identifier vertexShader, Identifier fragmentShader,
                                     VertexLayoutSpec vertexLayout, ShaderResourceLayout resources,
                                     AdvancedBlendMode blendMode, AdvancedDepthMode depthMode,
                                     AdvancedCullMode cullMode, List<GpuFormat> colorFormats,
                                     @Nullable GpuFormat depthFormat, int samples) implements NativeGraphicsDescriptor {
    /**
     * Snapshots color formats and normalizes optional state. Does not check format aspects,
     * supported sample counts on a specific device or shader compatibility.
     *
     * @throws IllegalArgumentException if a required shader or native layout is missing,
     *         color formats are absent or contain null, the sample count is not allowed,
     *         or depth is enabled without a depth format
     */
    public MeshPipelineDescriptor {
        if (vertexShader == null || fragmentShader == null || vertexLayout == null || vertexLayout.nativeFormat() == null)
            throw new IllegalArgumentException("Native mesh pipeline requires vertex/fragment and vertex layout");
        if (colorFormats == null || colorFormats.isEmpty() || colorFormats.stream().anyMatch(java.util.Objects::isNull))
            throw new IllegalArgumentException("Native mesh pipeline requires color formats");
        if (samples != 1 && samples != 2 && samples != 4 && samples != 8 && samples != 16)
            throw new IllegalArgumentException("Unsupported MSAA sample count");
        if (depthMode != null && depthMode != AdvancedDepthMode.DISABLED && depthFormat == null)
            throw new IllegalArgumentException("Depth format is required for depth testing");
        label = label == null || label.isBlank() ? vertexShader.toString() : label;
        colorFormats = List.copyOf(colorFormats);
        resources = resources == null ? ShaderResourceLayout.EMPTY : resources;
        blendMode = blendMode == null ? AdvancedBlendMode.PREMULTIPLIED_ALPHA : blendMode;
        depthMode = depthMode == null ? AdvancedDepthMode.DISABLED : depthMode;
        cullMode = cullMode == null ? AdvancedCullMode.NONE : cullMode;
    }
    @Override public Identifier tessControlShader() { return null; }
    @Override public Identifier tessEvaluationShader() { return null; }
    @Override public Identifier geometryShader() { return null; }
    @Override public int controlPoints() { return 0; }
}
