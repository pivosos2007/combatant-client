/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.mixins;

import combatant.client.mixininterface.ITemporalMotionRenderState;
import combatant.client.render.engine.temporal.TemporalMotionRuntime;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EntityRenderer.class)
public abstract class EntityRendererTemporalMixin {
    @Inject(method = "createRenderState(Lnet/minecraft/world/entity/Entity;F)Lnet/minecraft/client/renderer/entity/state/EntityRenderState;", at = @At("RETURN"))
    private void combatant$captureTemporalMotion(Entity entity, float tickProgress, CallbackInfoReturnable<EntityRenderState> cir) {
        EntityRenderState state = cir.getReturnValue();
        if (state instanceof ITemporalMotionRenderState temporalState) {
            temporalState.combatant$setTemporalMotionState(TemporalMotionRuntime.captureEntity(entity, state));
        }
        if (state instanceof combatant.client.mixininterface.IVisibilityRenderState visibilityState
                && entity instanceof combatant.client.mixininterface.IVisibilityState visibilityEntity) {
            visibilityState.combatant$setPrimaryViewCulled(visibilityEntity.combatant$isPrimaryViewCulled());
        }
    }
}
