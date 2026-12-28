/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import combatant.client.features.module.Modules;
import combatant.client.features.module.modules.visuals.NoRender;
import combatant.client.mixininterface.IPaintingBackfaceState;
import combatant.client.render.ShaderEspRenderContext;
import combatant.client.render.engine.entity.PaintingBackfaceCulling;
import combatant.client.render.engine.entity.PaintingBackfaceGeometry;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.PaintingRenderer;
import net.minecraft.client.renderer.entity.state.PaintingRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.decoration.painting.Painting;
import net.minecraft.world.entity.decoration.painting.PaintingVariant;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = PaintingRenderer.class, priority = 1200)
public abstract class PaintingRendererMixin {
    @Unique private final BlockPos.MutableBlockPos combatant$paintingProbe = new BlockPos.MutableBlockPos();

    @Inject(
            method = "submit(Lnet/minecraft/client/renderer/entity/state/PaintingRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void combatant$noRenderPainting(
            PaintingRenderState state,
            PoseStack poseStack,
            SubmitNodeCollector collector,
            CameraRenderState cameraState,
            CallbackInfo ci
    ) {
        NoRender noRender = Modules.get(NoRender.class);
        if (noRender != null && noRender.offEntity(NoRender.OPTION_PAINTINGS)) {
            ci.cancel();
        }
    }

    @Inject(
            method = "extractRenderState(Lnet/minecraft/world/entity/decoration/painting/Painting;" +
                    "Lnet/minecraft/client/renderer/entity/state/PaintingRenderState;F)V",
            at = @At("TAIL")
    )
    private void combatant$capturePaintingBackfaces(Painting painting, PaintingRenderState state,
                                                    float partialTick, CallbackInfo ci) {
        if (!(state instanceof IPaintingBackfaceState backface)) return;
        if (painting == null || painting.level() == null || state.direction == null || state.variant == null) {
            backface.combatant$setHiddenBackFaces(null);
            return;
        }
        PaintingVariant variant = state.variant;
        var level = painting.level();
        var probe = combatant$paintingProbe;
        boolean[] existing = backface.combatant$getHiddenBackFaces();
        boolean[] hidden = PaintingBackfaceCulling.computeHiddenBackFaces(
                state.direction, painting.getX(), painting.getY(), painting.getZ(),
                painting.getBlockX(), painting.getBlockZ(), variant.width(), variant.height(),
                (x, y, z) -> level.getBlockState(probe.set(x, y, z)), existing);
        backface.combatant$setHiddenBackFaces(hidden.length == 0 ? null : hidden);
    }

    @WrapOperation(
            method = "submit(Lnet/minecraft/client/renderer/entity/state/PaintingRenderState;" +
                    "Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;" +
                    "Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/entity/PaintingRenderer;" +
                            "renderPainting(Lcom/mojang/blaze3d/vertex/PoseStack;" +
                            "Lnet/minecraft/client/renderer/SubmitNodeCollector;" +
                            "Lnet/minecraft/client/renderer/rendertype/RenderType;[III" +
                            "Lnet/minecraft/client/renderer/texture/TextureAtlasSprite;" +
                            "Lnet/minecraft/client/renderer/texture/TextureAtlasSprite;)V"
            )
    )
    private void combatant$cullPaintingBackFace(PaintingRenderer instance, PoseStack poseStack,
                                                SubmitNodeCollector collector, RenderType renderType,
                                                int[] lightCoords, int width, int height,
                                                TextureAtlasSprite frontSprite, TextureAtlasSprite backSprite,
                                                Operation<Void> original,
                                                @Local(argsOnly = true) PaintingRenderState state) {
        boolean[] hidden = state instanceof IPaintingBackfaceState backface
                ? backface.combatant$getHiddenBackFaces() : null;
        if (ShaderEspRenderContext.isActive() || hidden == null || hidden.length != width * height
                || !PaintingBackfaceCulling.hasHidden(hidden)) {
            original.call(instance, poseStack, collector, renderType, lightCoords, width, height,
                    frontSprite, backSprite);
            return;
        }
        PaintingBackfaceGeometry.submit(poseStack, collector, renderType, lightCoords,
                width, height, frontSprite, backSprite, hidden);
    }
}
