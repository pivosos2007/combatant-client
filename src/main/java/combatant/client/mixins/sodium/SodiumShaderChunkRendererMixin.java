/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins.sodium;

import net.minecraft.resources.Identifier;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import combatant.client.render.sodium.terrain.VegetationWindUniforms;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import combatant.client.render.engine.core.CombatantRenderSystem;

/**
 * Sodium 26.3 builds terrain shaders as Mojang RenderPipeline objects.
 * The old ShaderLoader/DefaultShaderInterface/GlUniform path no longer exists,
 * so Combatant overrides the pipeline shader ids and keeps the shader resources
 * in vanilla .vsh/.fsh form.
 */
@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.chunk.ShaderChunkRenderer", remap = false)
public abstract class SodiumShaderChunkRendererMixin {
    @WrapOperation(
            method = {"createShader", "createOITShader"},
            at = @At(value = "INVOKE", target = "Lcom/mojang/renderpearl/api/pipeline/RenderPipeline$Builder;withVertexShader(Lnet/minecraft/resources/Identifier;)Lcom/mojang/renderpearl/api/pipeline/RenderPipeline$Builder;")
    )
    private RenderPipeline.Builder combatant$useCombatantSodiumVertexShader(RenderPipeline.Builder builder,
            Identifier original, Operation<RenderPipeline.Builder> operation) {
        Identifier shader = CombatantRenderSystem.sodium().shaderWorkarounds().overrideShaderIdentifier(original);
        if (!shader.equals(original)) builder.withBindGroupLayout(VegetationWindUniforms.LAYOUT);
        return operation.call(builder, shader);
    }

    @ModifyArg(
            method = {"createShader", "createOITShader"},
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/renderpearl/api/pipeline/RenderPipeline$Builder;withFragmentShader(Lnet/minecraft/resources/Identifier;)Lcom/mojang/renderpearl/api/pipeline/RenderPipeline$Builder;"
            ),
            index = 0
    )
    private Identifier combatant$useCombatantSodiumFragmentShader(Identifier original) {
        return CombatantRenderSystem.sodium().shaderWorkarounds().overrideShaderIdentifier(original);
    }
}
