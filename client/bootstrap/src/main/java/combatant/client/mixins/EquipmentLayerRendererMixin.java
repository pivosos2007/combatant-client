/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import combatant.client.features.playeranimator.PlayerRigInstance;
import combatant.client.features.playeranimator.PlayerRigRenderContext;
import combatant.client.features.playeranimator.render.PlayerRigCpuRenderer;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.EquipmentLayerRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.UvMapping;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import combatant.client.render.ViewObstructionFadeContext;
import combatant.client.render.effects.collapse.ModelCollapseCapture;
import combatant.client.render.iris.IrisRuntime;

@Mixin(EquipmentLayerRenderer.class)
public abstract class EquipmentLayerRendererMixin {
    @WrapOperation(
            method = "renderLayers(Lnet/minecraft/client/resources/model/EquipmentClientInfo$LayerType;Lnet/minecraft/resources/ResourceKey;Lnet/minecraft/client/model/Model;Ljava/lang/Object;Lnet/minecraft/world/item/ItemStack;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/resources/Identifier;II)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/OrderedSubmitNodeCollector;submitModel(Lnet/minecraft/client/model/Model;Ljava/lang/Object;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/rendertype/RenderType;IIILnet/minecraft/client/renderer/texture/UvMapping;I)V"
            )
    )
    private void combatant$submitRiggedArmor(
            OrderedSubmitNodeCollector collector,
            Model<?> model,
            Object modelState,
            PoseStack matrices,
            RenderType renderType,
            int light,
            int overlay,
            int tint,
            UvMapping uvMapping,
            int outlineColor,
            Operation<Void> original
    ) {
        PlayerRigInstance rig = PlayerRigRenderContext.current();
        var collapse = ModelCollapseCapture.current();
        if (collapse != null && collapse.builder != null) {
            Identifier texture = collapse.takeArmorTexture(renderType);
            if (texture != null && uvMapping == null && !renderType.isOutline()) {
                try {
                    if (rig != null && model instanceof HumanoidModel<?> humanoid) {
                        PlayerRigCpuRenderer.captureArmor(collapse.builder, humanoid, rig, matrices.last().pose(), texture, tint);
                    } else {
                        collapse.builder.vanilla(model, modelState, texture, tint, collapse.builder.frameForPose(matrices.last().pose()));
                    }
                } catch (RuntimeException failure) {
                    collapse.fail(failure);
                }
            }
        }
        if (rig != null && model instanceof HumanoidModel<?> humanoid
                && PlayerRigCpuRenderer.submitArmor(
                        collector, humanoid, rig, matrices, renderType, light, overlay, tint, uvMapping,
                        outlineColor, null
                )) {
            return;
        }
        original.call(collector, model, modelState, matrices, renderType, light, overlay, tint,
                uvMapping, outlineColor);
    }

    @Redirect(
            method = "renderLayers(Lnet/minecraft/client/resources/model/EquipmentClientInfo$LayerType;Lnet/minecraft/resources/ResourceKey;Lnet/minecraft/client/model/Model;Ljava/lang/Object;Lnet/minecraft/world/item/ItemStack;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/resources/Identifier;II)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/rendertype/RenderTypes;armorCutoutNoCull(Lnet/minecraft/resources/Identifier;)Lnet/minecraft/client/renderer/rendertype/RenderType;")
    )
    private RenderType combatant$useTranslucentArmorWhenViewFaded(Identifier texture) {
        RenderType result;
        if (combatant.client.render.engine.depth.SeeInvisiblesVisualDepth.isCapturing() || IrisRuntime.isRenderingShadowPass()) {
            result = RenderTypes.armorCutoutNoCull(texture);
        } else if (ViewObstructionFadeContext.isActive() && ViewObstructionFadeContext.alpha() < 0.99f) {
            result = RenderTypes.entityTranslucent(texture);
        } else {
            result = RenderTypes.armorCutoutNoCull(texture);
        }
        var collapse = ModelCollapseCapture.current();
        if (collapse != null) collapse.armorTexture(result, texture);
        return result;
    }
}
