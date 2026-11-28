/*
 * This file is part of the Combatant Client distribution.
 * Combatant modifications copyright (c) 2026 pivosos2007.
 *
 * Portions of this file are based on, adapted from, or implemented
 * with reference to Meteor Client
 * (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 *
 * Licensed under the GNU General Public License v3.0.
 * See THIRD_PARTY_NOTICES.md for details.
 */

package combatant.client.render.engine.pipeline.postprocess;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.UniformType;
import combatant.client.render.engine.hdr.HdrPipelineVariants;
import combatant.client.render.engine.pipeline.CombatantRenderPipelines;
import combatant.client.render.engine.pipeline.DepthTestFunction;
import combatant.client.render.engine.pipeline.ExtendedRenderPipelineBuilder;
import combatant.client.render.engine.pipeline.PipelineRegister;
import combatant.client.render.engine.vertex.CombatantVertexFormats;
import net.minecraft.resources.Identifier;

public final class ShaderEspPipelines {
    private static final RenderPipeline.Snippet MESH_UNIFORMS = CombatantRenderPipelines.meshUniforms();

    private ShaderEspPipelines() {}

    @PipelineRegister
    public static final RenderPipeline SHADER_ESP_GRADIENT = gradient(false);
    @PipelineRegister
    public static final RenderPipeline SHADER_ESP_GRADIENT_HDR = gradient(true);
    @PipelineRegister
    public static final RenderPipeline SHADER_ESP_SHADOW = shadow(GpuFormat.RGBA8_UNORM, "shader_esp_shadow");
    @PipelineRegister
    public static final RenderPipeline SHADER_ESP_SHADOW_FP16 = shadow(GpuFormat.RGBA16_FLOAT, "shader_esp_shadow_fp16");
    @PipelineRegister
    public static final RenderPipeline SHADER_ESP_SMOKE = smoke(false);
    @PipelineRegister
    public static final RenderPipeline SHADER_ESP_SMOKE_HDR = smoke(true);

    private static RenderPipeline gradient(boolean hdr) {
        return composite("shader_esp_gradient", hdr)
                .withSampler("u_Mask")
                .withUniform("ShaderEspGradient", UniformType.UNIFORM_BUFFER)
                .build();
    }

    private static RenderPipeline smoke(boolean hdr) {
        return composite("shader_esp_smoke", hdr)
                .withUniform("ShaderEspSmoke", UniformType.UNIFORM_BUFFER)
                .build();
    }

    private static ExtendedRenderPipelineBuilder composite(String name, boolean hdr) {
        var builder = base(name + (hdr ? "_hdr" : ""), name)
                .withShaderDefine(HdrPipelineVariants.MANAGED_COLOR)
                .withColorTarget(0, hdr ? GpuFormat.RGBA16_FLOAT : GpuFormat.RGBA8_UNORM,
                        BlendFunction.TRANSLUCENT, ColorTargetState.WRITE_ALL);
        if (hdr) {
            builder.withShaderDefine(HdrPipelineVariants.LINEAR_COLOR)
                    .withShaderDefine(HdrPipelineVariants.DISPLAY_OPACITY);
        }
        return builder;
    }

    private static RenderPipeline shadow(GpuFormat format, String name) {
        return base(name, "shader_esp_shadow")
                .withShaderDefine(HdrPipelineVariants.DATA_OUTPUT)
                .withUniform("ShaderEspBlur", UniformType.UNIFORM_BUFFER)
                .withColorTarget(0, format)
                .build();
    }

    private static ExtendedRenderPipelineBuilder base(String name, String fragment) {
        return new ExtendedRenderPipelineBuilder(MESH_UNIFORMS)
                .withLocation(Identifier.fromNamespaceAndPath("combatant", "pipeline/" + name))
                .withVertexFormat(CombatantVertexFormats.POS2, com.mojang.renderpearl.api.pipeline.PrimitiveTopology.TRIANGLES)
                .withVertexShader(shader("common/fullscreen/fullscreen.vert"))
                .withFragmentShader(shader("features/shader_esp/" + fragment + ".frag"))
                .withSampler("u_Texture")
                .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
                .withDepthWrite(false)
                .withCull(false);
    }

    private static Identifier shader(String path) {
        return Identifier.fromNamespaceAndPath("combatant", "shaders/" + path);
    }
}
