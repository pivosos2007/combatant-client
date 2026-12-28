/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import combatant.client.render.engine.particle.ParticleLayerStorageCache;
import combatant.client.render.engine.particle.QuadParticleTransform;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;
import java.util.function.Function;

@Mixin(QuadParticleRenderState.class)
public abstract class QuadParticleRenderStateMixin {
    @Unique
    private final ParticleLayerStorageCache<Object, Object> combatant$layerStorageCache =
            new ParticleLayerStorageCache<>();

    @Redirect(method = "add", at = @At(value = "INVOKE",
            target = "Ljava/util/Map;computeIfAbsent(Ljava/lang/Object;Ljava/util/function/Function;)Ljava/lang/Object;"))
    private Object combatant$cacheLayerStorage(Map<Object, Object> map, Object layer,
                                               Function<Object, Object> factory) {
        return combatant$layerStorageCache.get(layer, map, factory);
    }

    @Inject(method = "renderRotatedQuad", at = @At("HEAD"), cancellable = true)
    private void combatant$renderRotatedQuadWithoutScratch(VertexConsumer consumer,
                                                           float x, float y, float z,
                                                           float qx, float qy, float qz, float qw,
                                                           float scale,
                                                           float u0, float u1, float v0, float v1,
                                                           int color, int light,
                                                           CallbackInfo ci) {
        QuadParticleTransform.writeRotatedQuad(consumer, x, y, z, qx, qy, qz, qw,
                scale, u0, u1, v0, v1, color, light);
        ci.cancel();
    }
}
