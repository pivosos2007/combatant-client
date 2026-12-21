/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.pipeline.ui;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import combatant.client.render.engine.pipeline.CombatantRenderPipelines;
import combatant.client.render.engine.pipeline.DepthTestFunction;
import combatant.client.render.engine.pipeline.ExtendedRenderPipelineBuilder;
import combatant.client.render.engine.pipeline.PipelineRegister;
import combatant.client.render.engine.pipeline.RenderPipelineContract;
import combatant.client.render.engine.rhi.pipeline.PipelineDomain;
import combatant.client.render.engine.rhi.pipeline.TransformPolicy;
import combatant.client.render.engine.vertex.CombatantVertexFormatElements;
import combatant.client.render.engine.vertex.CombatantVertexFormats;
import net.minecraft.resources.Identifier;

public final class LogoPipelines {
    private LogoPipelines() {}
    private static final VertexFormat FORMAT = VertexFormat.builder(0)
            .addAttribute("Position", CombatantVertexFormatElements.POS3)
            .addAttribute("NormalMaterial", CombatantVertexFormatElements.PARAMS).build();
    @PipelineRegister public static final RenderPipeline MESH_HDR = mesh(true);
    @PipelineRegister public static final RenderPipeline MESH_SDR = mesh(false);
    @PipelineRegister public static final RenderPipeline COMPOSITE_HDR = composite(true);
    @PipelineRegister public static final RenderPipeline COMPOSITE_SDR = composite(false);

    @PipelineRegister public static final RenderPipeline BLUR_X_HDR = blur(true, false);
    @PipelineRegister public static final RenderPipeline BLUR_Y_HDR = blur(true, true);
    @PipelineRegister public static final RenderPipeline BLUR_X_SDR = blur(false, false);
    @PipelineRegister public static final RenderPipeline BLUR_Y_SDR = blur(false, true);

    @PipelineRegister public static final RenderPipeline REDUCE_HDR = filter(true, false, true);
    @PipelineRegister public static final RenderPipeline REDUCE_SDR = filter(false, false, true);

    private static RenderPipeline blur(boolean hdr, boolean vertical) {
        return filter(hdr, vertical, false);
    }

    private static RenderPipeline filter(boolean hdr, boolean vertical, boolean reduce) {
        var b=new ExtendedRenderPipelineBuilder(CombatantRenderPipelines.meshUniforms())
                .withLocation(id("pipeline/logo_"+(reduce?"reduce_":vertical?"blur_y_":"blur_x_")+(hdr?"hdr":"sdr")))
                .withDomain(PipelineDomain.POSTPROCESS).withTransformPolicy(TransformPolicy.NONE)
                .withVertexFormat(CombatantVertexFormats.POS2,PrimitiveTopology.TRIANGLES)
                .withVertexShader(id("shaders/common/fullscreen/fullscreen.vert")).withFragmentShader(shader("logo_blur.frag"))
                .withSampler("u_Emission")
                .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST).withDepthWrite(false).withCull(false)
                .withColorTarget(0,hdr?GpuFormat.RGBA16_FLOAT:GpuFormat.RGBA8_UNORM);
        if (reduce) b.withShaderDefine("LOGO_REDUCE");
        if (vertical) b.withShaderDefine("LOGO_BLUR_VERTICAL");
        return b.build();
    }
    private static RenderPipeline mesh(boolean hdr) {
        var format=hdr?GpuFormat.RGBA16_FLOAT:GpuFormat.RGBA8_UNORM;
        var b=new ExtendedRenderPipelineBuilder()
                .withLocation(id("pipeline/logo_mesh_"+(hdr?"hdr":"sdr")))
                .withContract(RenderPipelineContract.LOCAL)
                .withDomain(PipelineDomain.POSTPROCESS).withTransformPolicy(TransformPolicy.NONE)
                .withVertexFormat(FORMAT,PrimitiveTopology.TRIANGLES)
                .withVertexShader(shader("logo_mesh.vert")).withFragmentShader(shader("logo_mesh.frag"))
                .withUniform("LogoFrame",UniformType.UNIFORM_BUFFER)
                .withDepthTestFunction(DepthTestFunction.GEQUAL_DEPTH_TEST).withDepthWrite(true).withCull(false)
                .withColorTarget(0,format).withColorTarget(1,format);
        if (!hdr) b.withShaderDefine("LOGO_SDR_STORAGE");
        return b.build();
    }
    private static RenderPipeline composite(boolean hdr) {
        var b=new ExtendedRenderPipelineBuilder(CombatantRenderPipelines.meshUniforms())
                .withLocation(id("pipeline/logo_composite_"+(hdr?"hdr":"sdr")))
                .withDomain(PipelineDomain.POSTPROCESS).withTransformPolicy(TransformPolicy.NONE)
                .withVertexFormat(CombatantVertexFormats.POS2,PrimitiveTopology.TRIANGLES)
                .withVertexShader(id("shaders/common/fullscreen/fullscreen.vert")).withFragmentShader(shader("logo_composite.frag"))
                .withUniform("LogoFrame",UniformType.UNIFORM_BUFFER)
                .withSampler("u_Surface").withSampler("u_Emission").withSampler("u_Halo")
                .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST).withDepthWrite(false).withCull(false).withoutBlend();
        if (!hdr) b.withShaderDefine("LOGO_SDR_STORAGE");
        return b.build();
    }
    private static Identifier shader(String name) { return id("shaders/ui/logo/"+name); }
    private static Identifier id(String path) { return Identifier.fromNamespaceAndPath("combatant",path); }
}
