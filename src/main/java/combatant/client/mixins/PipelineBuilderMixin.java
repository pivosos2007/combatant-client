/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import com.mojang.blaze3d.pipeline.ShaderSource;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.PipelineBuilder;
import combatant.client.render.engine.hdr.HdrPipelineVariants;
import combatant.client.render.engine.shader.CombatantShaderSources;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = PipelineBuilder.class, remap = false)
public abstract class PipelineBuilderMixin {
    @ModifyReturnValue(
            method = "compilePipeline(Lcom/mojang/blaze3d/pipeline/RenderPipeline;Lcom/mojang/renderpearl/api/pipeline/RenderPassLayout$Subpass;Lcom/mojang/blaze3d/pipeline/ShaderSource;Ljava/util/concurrent/Executor;)Ljava/util/concurrent/CompletableFuture;",
            at = @At("RETURN"),
            remap = false
    )
    private CompletableFuture<CompiledRenderPipeline.Pending> combatant$rememberPipeline(
            CompletableFuture<CompiledRenderPipeline.Pending> pending, RenderPipeline pipeline,
            com.mojang.renderpearl.api.pipeline.RenderPassLayout.Subpass subpass,
            ShaderSource source, Executor executor) {
        return HdrPipelineVariants.trackCompilation(pipeline, pending);
    }

    @ModifyReturnValue(
            method = "compilePipeline(Lcom/mojang/blaze3d/pipeline/RenderPipeline;Lcom/mojang/renderpearl/api/pipeline/RenderPassLayout$Subpass;Lcom/mojang/blaze3d/pipeline/ShaderSource;)Lcom/mojang/renderpearl/api/pipeline/CompiledRenderPipeline$Pending;",
            at = @At("RETURN"),
            remap = false
    )
    private CompiledRenderPipeline.Pending combatant$rememberSynchronousPipeline(
            CompiledRenderPipeline.Pending pending, RenderPipeline pipeline) {
        return HdrPipelineVariants.trackSynchronousCompilation(pipeline, pending);
    }

    @com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation(
            method = "generateBackendCreateInfo", remap = false,
            at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/pipeline/PipelineBuilder;loadShaderSource(Lnet/minecraft/resources/Identifier;Lcom/mojang/renderpearl/api/pipeline/ShaderType;Lcom/mojang/blaze3d/pipeline/ShaderSource;)Ljava/lang/String;"))
    private String combatant$linearSceneShader(Identifier id, ShaderType type, ShaderSource source,
            com.llamalad7.mixinextras.injector.wrapoperation.Operation<String> original,
            @com.llamalad7.mixinextras.sugar.Local(argsOnly = true) com.mojang.blaze3d.pipeline.RenderPipeline pipeline) {
        String text = original.call(id, type, source);
        if (type != ShaderType.FRAGMENT || !pipeline.getShaderDefines().flags().contains(
                combatant.client.render.engine.hdr.HdrPipelineVariants.LEGACY_COLOR)) return text;
        ResourceManager resources = Minecraft.getInstance().getResourceManager();
        try {
            String expanded = CombatantShaderSources.expandIncludes(resources,
                    CombatantShaderSources.vanillaResourceId(id, type), text, new java.util.HashSet<>());
            String functions = CombatantShaderSources.load(resources,
                    Identifier.fromNamespaceAndPath("combatant", "shaders/include/shared/scene_color.glsl"));
            return combatant.client.render.engine.hdr.HdrShaderSources.linearize(expanded, functions);
        } catch (java.io.IOException failure) {
            throw new IllegalStateException("Unable to linearize scene shader " + id, failure);
        }
    }

    @Inject(
            method = "loadShaderSource(Lnet/minecraft/resources/Identifier;Lcom/mojang/renderpearl/api/pipeline/ShaderType;Lcom/mojang/blaze3d/pipeline/ShaderSource;)Ljava/lang/String;",
            at = @At("HEAD"),
            cancellable = true,
            remap = false
    )
    private static void combatant$loadExtendedShaderSource(Identifier id,
                                                            ShaderType type,
                                                            ShaderSource source,
                                                            CallbackInfoReturnable<String> cir) {
        if (!CombatantShaderSources.isCombatantExtendedSource(id)) return;

        Minecraft minecraft = Minecraft.getInstance();
        ResourceManager resources = minecraft != null ? minecraft.getResourceManager() : null;
        if (resources == null) return;

        cir.setReturnValue(CombatantShaderSources.load(resources, id, type));
    }
}
