/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import combatant.client.render.engine.blockentity.ModelPartGeometryCache;
import combatant.client.render.engine.blockentity.StaticModelGeometryCache;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Mixin(ModelPart.class)
public abstract class ModelPartGeometryCacheMixin {
    @Shadow @Final private List<ModelPart.Cube> cubes;

    @Inject(
            method = "compile(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void combatant$replayCachedPartGeometry(PoseStack.Pose pose, VertexConsumer consumer,
                                                    int lightCoords, int overlayCoords, int tintedColor,
                                                    CallbackInfo ci) {
        if (StaticModelGeometryCache.isCapturingTemplate()) return;
        if (ModelPartGeometryCache.global().tryEmit(
                (ModelPart) (Object) this, cubes, pose, consumer,
                lightCoords, overlayCoords, tintedColor)) {
            ci.cancel();
        }
    }
}
