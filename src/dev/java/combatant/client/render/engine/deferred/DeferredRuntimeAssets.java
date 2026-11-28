/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.deferred;

import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.blaze3d.systems.RenderSystem;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.pipeline.CombatantRenderPipelines;
import combatant.client.render.engine.pipeline.DepthTestFunction;
import combatant.client.render.engine.pipeline.ExtendedRenderPipelineBuilder;
import combatant.client.render.engine.rhi.pipeline.PipelineDomain;
import combatant.client.render.engine.hdr.SceneColor;
import combatant.client.render.engine.shader.CombatantShaderSources;
import combatant.client.render.engine.shader.ShaderCostRegistry;
import combatant.client.render.engine.vertex.CombatantVertexFormats;
import combatant.client.render.engine.light.BlockLightEmitterRegistry;
import combatant.client.util.logging.DebugLog;
import combatant.client.util.resources.asset.AssetAutoLoader;
import combatant.client.util.resources.asset.AssetLoad;
import combatant.client.util.resources.asset.AssetLoadPhase;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;

import java.util.List;

public enum DeferredRuntimeAssets {
    ;

    public static final String SCOPE = "render.deferred";
    private static final String SHADER_DIRECTORY = "shaders/world/environment/";

    private static RenderPipeline terrainLighting;
    private static RenderPipeline terrainPublish;
    private static RenderPipeline opaquePublish;
    private static long preparedResourceGeneration = Long.MIN_VALUE;

    public static boolean active() { return AssetAutoLoader.isScopeActive(SCOPE); }

    public static boolean shouldPublishExtendedShader(Identifier resourceId) {
        if (resourceId == null || !"combatant".equals(resourceId.getNamespace())) return true;
        String path = resourceId.getPath();
        boolean serviceOwned = path.startsWith("shaders/deferred/")
                || path.equals(SHADER_DIRECTORY + "deferred_terrain_lighting.frag")
                || path.equals(SHADER_DIRECTORY + "deferred_terrain_publish.frag")
                || path.equals(SHADER_DIRECTORY + "deferred_opaque_publish.frag");
        return !serviceOwned || active();
    }

    public static RenderPipeline terrainLighting() { return requireActive(terrainLighting); }

    public static RenderPipeline terrainPublish() { return requireActive(terrainPublish); }

    public static RenderPipeline opaquePublish() { return requireActive(opaquePublish); }

    private static RenderPipeline requireActive(RenderPipeline pipeline) {
        if (!active() || pipeline == null) {
            throw new IllegalStateException("Deferred runtime assets are not active");
        }
        return pipeline;
    }

    private static RenderPipeline buildLightingPipeline(String name, String... samplers) {
        var builder = new ExtendedRenderPipelineBuilder(CombatantRenderPipelines.meshUniforms())
                .withLocation(Identifier.fromNamespaceAndPath("combatant", "pipeline/" + name))
                .withDomain(PipelineDomain.FULLSCREEN)
                .withVertexFormat(CombatantVertexFormats.POS2, PrimitiveTopology.TRIANGLES)
                .withVertexShader(Identifier.fromNamespaceAndPath("combatant", "shaders/common/fullscreen/fullscreen.vert"))
                .withFragmentShader(Identifier.fromNamespaceAndPath("combatant", SHADER_DIRECTORY + name + ".frag"))
                .withUniform("DeferredLighting", UniformType.UNIFORM_BUFFER)
                .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
                .withDepthWrite(false)
                .withColorTarget(0, SceneColor.FORMAT)
                .withCull(false);
        for (String sampler : samplers) builder.withSampler(sampler);
        return builder.build();
    }

    @AssetLoad(value = AssetLoadPhase.ACTIVATE, scope = SCOPE, order = 100)
    public static void activate(ResourceManager resources) { prepare(resources, false); }

    @AssetLoad(value = AssetLoadPhase.POST_RELOAD, scope = SCOPE, order = 100)
    public static void reload(ResourceManager resources) {
        prepare(resources, true);
        DevDeferredRuntime.world().requestHistoryReset(DeferredHistoryResetReason.RESOURCE_RELOAD);
    }

    public static void reprepareAfterBackendSwitch(ResourceManager resources) { prepare(resources, false); }

    private static void prepare(ResourceManager resources, boolean rebuildNativePrograms) {
        if (resources == null) throw new IllegalArgumentException("resources");
        RenderSystem.assertOnRenderThread();
        BlockLightEmitterRegistry.global().reload(resources);
        if (terrainLighting == null) {
            terrainLighting = buildLightingPipeline("deferred_terrain_lighting",
                    "u_GbufferSurface", "u_GbufferGeometry", "u_GbufferMaterial",
                    "u_GbufferDepth", "u_ResolvedDepth", "u_EnvironmentIrradiance",
                    "u_ShadowVisibility", "u_CloudShadowVisibility", "u_AmbientVisibility");
        }
        if (terrainPublish == null) {
            terrainPublish = buildLightingPipeline("deferred_terrain_publish",
                    "u_Source", "u_GbufferAuxiliary", "u_GbufferDepth");
        }
        if (opaquePublish == null) {
            opaquePublish = buildLightingPipeline("deferred_opaque_publish",
                    "u_Source", "u_GbufferAuxiliary", "u_GbufferDepth", "u_CurrentDepth");
        }
        for (RenderPipeline pipeline : List.of(terrainLighting, terrainPublish, opaquePublish)) {
            pipeline.getShaders().forEach((shaderType, identifier) -> {
                String source = CombatantShaderSources.load(resources, identifier, shaderType);
                ShaderCostRegistry.analyze(identifier, shaderType, source);
            });
            if (RenderSystem.getCompiledPipelineNullable(pipeline) == null) {
                throw new IllegalStateException("Failed to compile pipeline " + pipeline.getLocation());
            }
        }
        if (rebuildNativePrograms) DevDeferredRuntime.graph().releaseBackendResources(CombatantRenderSystem.rhi());
        DevDeferredRuntime.graph().prepareBackendResources();
        preparedResourceGeneration = combatant.client.util.resources.RenderResourceReadiness.generation();
        DebugLog.renderThreadOnChange("combatant.renderer.services.assets", "ready|" + preparedResourceGeneration,
                "[RendererServices] runtime assets prepared (resource generation=%d)", preparedResourceGeneration);
    }

    @AssetLoad(value = AssetLoadPhase.DEACTIVATE, scope = SCOPE, order = 100)
    public static void release(ResourceManager resources) {
        RenderSystem.assertOnRenderThread();
        DevDeferredRuntime.graph().releaseBackendResources(CombatantRenderSystem.rhi());
        preparedResourceGeneration = Long.MIN_VALUE;
    }
}
