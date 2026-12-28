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
import combatant.client.mixininterface.ITemporalMotionRenderState;
import combatant.client.render.engine.blockentity.BlockEntityHybridRenderStates;
import combatant.client.render.engine.blockentity.BlockEntityStaticRenderStates;
import combatant.client.render.engine.lookup.BlockEntityRenderStateCache;
import combatant.client.render.engine.lookup.RendererLookupCache;
import combatant.client.render.engine.temporal.TemporalMotionRuntime;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;

@Mixin(BlockEntityRenderDispatcher.class)
public abstract class BlockEntityRenderDispatcherTemporalMixin {
    @Shadow private Map<BlockEntityType<?>, BlockEntityRenderer<?, ?>> renderers;
    @Unique private final RendererLookupCache<BlockEntityType<?>, BlockEntityRenderer<?, ?>> combatant$rendererLookup =
            new RendererLookupCache<>();
    @Unique private final BlockEntityRenderStateCache<BlockEntityRenderState> combatant$staticRenderStates =
            new BlockEntityRenderStateCache<>();
    @Unique private final BlockEntityRenderStateCache<BlockEntityRenderState> combatant$hybridRenderStates =
            new BlockEntityRenderStateCache<>();

    @Inject(
            method = "getRenderer(Lnet/minecraft/world/level/block/entity/BlockEntity;)Lnet/minecraft/client/renderer/blockentity/BlockEntityRenderer;",
            at = @At("HEAD"),
            cancellable = true
    )
    private void combatant$cachedBlockEntityRenderer(BlockEntity entity,
                                                      CallbackInfoReturnable<BlockEntityRenderer<?, ?>> cir) {
        if (entity == null) return;
        cir.setReturnValue(combatant$rendererLookup.get(entity.getType(), renderers));
    }

    @Inject(
            method = "getRenderer(Lnet/minecraft/client/renderer/blockentity/state/BlockEntityRenderState;)Lnet/minecraft/client/renderer/blockentity/BlockEntityRenderer;",
            at = @At("HEAD"),
            cancellable = true
    )
    private void combatant$cachedStateRenderer(BlockEntityRenderState state,
                                                CallbackInfoReturnable<BlockEntityRenderer<?, ?>> cir) {
        if (state == null) return;
        cir.setReturnValue(combatant$rendererLookup.get(state.blockEntityType, renderers));
    }

    @Inject(method = "onResourceManagerReload", at = @At("RETURN"))
    private void combatant$clearRendererLookupOnReload(CallbackInfo ci) {
        combatant$rendererLookup.clear();
        combatant$staticRenderStates.clear();
        combatant$hybridRenderStates.clear();
        combatant.client.render.engine.blockentity.StaticModelGeometryCache.global().clear();
        combatant.client.render.engine.blockentity.ModelPartGeometryCache.global().clear();
    }

    @Inject(
            method = "tryExtractRenderState(Lnet/minecraft/world/level/block/entity/BlockEntity;FLnet/minecraft/client/renderer/feature/ModelFeatureRenderer$CrumblingOverlay;Z)Lnet/minecraft/client/renderer/blockentity/state/BlockEntityRenderState;",
            at = @At("HEAD"),
            cancellable = true
    )
    private void combatant$cullOccludedBlockEntity(BlockEntity blockEntity,
                                                   float tickProgress,
                                                   ModelFeatureRenderer.CrumblingOverlay crumblingOverlay,
                                                   boolean renderBoundingBox,
                                                   CallbackInfoReturnable<BlockEntityRenderState> cir) {
        if (combatant.client.render.visibility.WorldVisibilityService.get()
                .shouldSkipBlockEntity(blockEntity, renderBoundingBox)) {
            cir.setReturnValue(null);
        }
    }

    @Inject(
            method = "tryExtractRenderState",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/blockentity/BlockEntityRenderer;createRenderState()Lnet/minecraft/client/renderer/blockentity/state/BlockEntityRenderState;"
            ),
            cancellable = true
    )
    private void combatant$reuseStaticRenderState(BlockEntity blockEntity, float tickProgress,
                                                  ModelFeatureRenderer.CrumblingOverlay crumblingOverlay,
                                                  boolean renderBoundingBox,
                                                  CallbackInfoReturnable<BlockEntityRenderState> cir) {
        BlockEntityRenderer<?, ?> renderer = renderers.get(blockEntity.getType());
        if (!BlockEntityStaticRenderStates.isStaticRenderer(renderer)) return;
        BlockEntityRenderState cached = combatant$staticRenderStates.get(
                blockEntity, blockEntity.getLevel(), blockEntity.getBlockState(), renderer);
        if (cached == null) return;
        BlockEntityRenderState.extractBase(blockEntity, cached, crumblingOverlay);
        cir.setReturnValue(cached);
        cir.cancel();
    }

    @WrapOperation(
            method = "tryExtractRenderState(Lnet/minecraft/world/level/block/entity/BlockEntity;FLnet/minecraft/client/renderer/feature/ModelFeatureRenderer$CrumblingOverlay;Z)Lnet/minecraft/client/renderer/blockentity/state/BlockEntityRenderState;",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/blockentity/BlockEntityRenderer;createRenderState()Lnet/minecraft/client/renderer/blockentity/state/BlockEntityRenderState;"
            )
    )
    private BlockEntityRenderState combatant$reuseHybridRenderState(
            BlockEntityRenderer<?, ?> renderer,
            Operation<BlockEntityRenderState> original,
            @Local(argsOnly = true) BlockEntity blockEntity) {
        if (blockEntity == null || renderer == null
                || !BlockEntityHybridRenderStates.isReusableRenderer(renderer)) {
            return original.call(renderer);
        }
        BlockEntityRenderState cached = combatant$hybridRenderStates.get(
                blockEntity, blockEntity.getLevel(), blockEntity.getBlockState(), renderer);
        if (cached != null) return cached;
        BlockEntityRenderState created = original.call(renderer);
        combatant$hybridRenderStates.put(blockEntity, blockEntity.getLevel(),
                blockEntity.getBlockState(), renderer, created);
        return created;
    }

    @Inject(method = "tryExtractRenderState", at = @At("RETURN"))
    private void combatant$rememberStaticRenderState(BlockEntity blockEntity, float tickProgress,
                                                     ModelFeatureRenderer.CrumblingOverlay crumblingOverlay,
                                                     boolean renderBoundingBox,
                                                     CallbackInfoReturnable<BlockEntityRenderState> cir) {
        BlockEntityRenderState state = cir.getReturnValue();
        if (state == null) return;
        BlockEntityRenderer<?, ?> renderer = renderers.get(blockEntity.getType());
        if (!BlockEntityStaticRenderStates.isStaticRenderer(renderer)) return;
        // Static renderers depend only on block state; base fields are refreshed on reuse.
        combatant$staticRenderStates.put(blockEntity, blockEntity.getLevel(),
                blockEntity.getBlockState(), renderer, state);
    }

    @Inject(method = "tryExtractRenderState(Lnet/minecraft/world/level/block/entity/BlockEntity;FLnet/minecraft/client/renderer/feature/ModelFeatureRenderer$CrumblingOverlay;Z)Lnet/minecraft/client/renderer/blockentity/state/BlockEntityRenderState;", at = @At("RETURN"))
    private void combatant$captureTemporalMotion(BlockEntity blockEntity, float tickProgress,
                                                  ModelFeatureRenderer.CrumblingOverlay crumblingOverlay,
                                                  boolean renderBoundingBox,
                                                  CallbackInfoReturnable<BlockEntityRenderState> cir) {
        BlockEntityRenderState state = cir.getReturnValue();
        if (state != null) {
            combatant.client.render.visibility.WorldVisibilityService.get().countBlockEntityStateExtracted();
        }
        if (state instanceof ITemporalMotionRenderState temporalState) {
            temporalState.combatant$setTemporalMotionState(TemporalMotionRuntime.captureBlockEntity(blockEntity, state));
        }
    }
}
