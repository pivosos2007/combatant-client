/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins.accessors;

import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(EntityRenderer.class)
public interface EntityRendererAccessor {
    @Invoker("createRenderState")
    EntityRenderState combatant$invokeCreateRenderState();

    @Invoker("extractRenderState")
    void combatant$invokeUpdateRenderState(Entity entity, EntityRenderState state, float tickProgress);

    @Invoker("submitNameDisplay")
    void combatant$invokeSubmitNameDisplay(EntityRenderState state,
                                           com.mojang.blaze3d.vertex.PoseStack poseStack,
                                           net.minecraft.client.renderer.SubmitNodeCollector collector,
                                           net.minecraft.client.renderer.state.level.CameraRenderState cameraState);
}
