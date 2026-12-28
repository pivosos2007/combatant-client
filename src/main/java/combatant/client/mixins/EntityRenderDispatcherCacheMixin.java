/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import combatant.client.features.module.modules.visuals.PlayerHider;
import combatant.client.render.engine.lookup.RendererLookupCache;
import combatant.client.render.visibility.WorldVisibilityService;
import combatant.client.mixins.accessors.EntityRendererAccessor;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.client.entity.ClientMannequin;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;

@Mixin(EntityRenderDispatcher.class)
public abstract class EntityRenderDispatcherCacheMixin {
    @Shadow private Map<EntityType<?>, EntityRenderer<?, ?>> renderers;
    @Unique private final RendererLookupCache<EntityType<?>, EntityRenderer<?, ?>> combatant$rendererLookup =
            new RendererLookupCache<>();

    @Inject(
            method = "getRenderer(Lnet/minecraft/world/entity/Entity;)Lnet/minecraft/client/renderer/entity/EntityRenderer;",
            at = @At("HEAD"),
            cancellable = true
    )
    private void combatant$cachedEntityRenderer(Entity entity,
                                                CallbackInfoReturnable<EntityRenderer<?, ?>> cir) {
        if (entity == null || entity instanceof AbstractClientPlayer || entity instanceof ClientMannequin) return;
        EntityType<?> type = entity.getType();
        if (type == null) return;
        cir.setReturnValue(combatant$rendererLookup.get(type, renderers));
    }

    @Inject(
            method = "getRenderer(Lnet/minecraft/client/renderer/entity/state/EntityRenderState;)Lnet/minecraft/client/renderer/entity/EntityRenderer;",
            at = @At("HEAD"),
            cancellable = true
    )
    private void combatant$cachedStateRenderer(EntityRenderState state,
                                                CallbackInfoReturnable<EntityRenderer<?, ?>> cir) {
        if (state == null || state instanceof AvatarRenderState) return;
        EntityType<?> type = state.entityType;
        if (type == null) return;
        cir.setReturnValue(combatant$rendererLookup.get(type, renderers));
    }

    @Inject(method = "onResourceManagerReload", at = @At("RETURN"))
    private void combatant$clearRendererLookupOnReload(CallbackInfo ci) {
        combatant$rendererLookup.clear();
        combatant.client.render.engine.blockentity.ModelPartGeometryCache.global().clear();
    }

    @Inject(
            method = "submit(Lnet/minecraft/client/renderer/entity/state/EntityRenderState;Lnet/minecraft/client/renderer/state/level/CameraRenderState;DDDLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void combatant$cullOccludedEntity(EntityRenderState state,
                                              CameraRenderState cameraState,
                                              double offsetX, double offsetY, double offsetZ,
                                              PoseStack poseStack, SubmitNodeCollector collector,
                                              CallbackInfo ci) {
        if (!WorldVisibilityService.get().shouldCullRenderState(state)) return;
        if (state != null && (state.nameTag != null || state.scoreText != null)) {
            EntityRenderer<?, ?> renderer =
                    ((combatant.client.mixins.accessors.EntityRenderManagerAccessor) this)
                            .combatant$invokeGetStateRenderer(state);
            if (renderer != null) {
                Vec3 renderOffset = ((EntityRenderer) renderer).getRenderOffset(state);
                double x = offsetX + (renderOffset != null ? renderOffset.x : 0.0);
                double y = offsetY + (renderOffset != null ? renderOffset.y : 0.0);
                double z = offsetZ + (renderOffset != null ? renderOffset.z : 0.0);
                poseStack.pushPose();
                try {
                    poseStack.translate(x, y, z);
                    ((EntityRendererAccessor) renderer).combatant$invokeSubmitNameDisplay(
                            state, poseStack, collector, cameraState);
                } finally {
                    poseStack.popPose();
                }
            }
        }
        ci.cancel();
    }

    @Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
    private void combatant$hideNearbyPlayers(Entity entity, Frustum frustum, double x, double y, double z,
                                            float tickDelta, CallbackInfoReturnable<Boolean> cir) {
        if (entity instanceof Player player && PlayerHider.shouldHide(player)) cir.setReturnValue(false);
    }
}
