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
import java.util.List;

/**
 * Logical native graphics pipeline declaration shared by triangle and tessellated patch draws.
 * It describes shader resources and attachment compatibility, not allocated GPU objects.
 * A positive control-point count selects patch topology; zero selects triangle topology.
 * Backend creation and draw submission remain responsible for device limits and compatibility.
 */
public interface NativeGraphicsDescriptor {
    /** @return the diagnostic label, not a unique pipeline identity */
    String label();
    /** @return the vertex-stage resource identifier */
    Identifier vertexShader();
    /** @return the tessellation-control resource identifier, or null for a triangle pipeline */
    Identifier tessControlShader();
    /** @return the tessellation-evaluation resource identifier, or null for a triangle pipeline */
    Identifier tessEvaluationShader();
    /** @return the optional geometry-stage resource identifier, or null if absent */
    Identifier geometryShader();
    /** @return the fragment-stage resource identifier */
    Identifier fragmentShader();
    /** @return the vertex input layout including its native vertex format */
    VertexLayoutSpec vertexLayout();
    /** @return input control points per patch, or zero for triangle topology */
    int controlPoints();
    /** @return the declared shader binding layout */
    ShaderResourceLayout resources();
    /** @return the requested color blending policy */
    AdvancedBlendMode blendMode();
    /** @return the requested depth test and write policy */
    AdvancedDepthMode depthMode();
    /** @return the requested face-culling policy */
    AdvancedCullMode cullMode();
    /** @return the ordered color attachment formats */
    List<GpuFormat> colorFormats();
    /** @return the depth attachment format, or null when no depth format is declared */
    GpuFormat depthFormat();
    /** @return the requested rasterization sample count per pixel */
    int samples();
}
