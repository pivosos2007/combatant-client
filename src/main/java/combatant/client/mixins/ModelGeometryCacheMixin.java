/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import combatant.client.render.engine.blockentity.StaticModelGeometryCache;
import net.minecraft.client.model.Model;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Model.class)
public abstract class ModelGeometryCacheMixin {
    @Inject(method = "renderToBuffer", at = @At("HEAD"), cancellable = true)
    private void combatant$replayRetainedGeometry(PoseStack poseStack, VertexConsumer consumer,
                                                  int lightCoords, int overlayCoords, int tintedColor,
                                                  CallbackInfo ci) {
        Model<?> model = (Model<?>) (Object) this;
        if (StaticModelGeometryCache.global().tryRender(
                model, poseStack, consumer, lightCoords, overlayCoords, tintedColor)) {
            ci.cancel();
        }
    }
}
