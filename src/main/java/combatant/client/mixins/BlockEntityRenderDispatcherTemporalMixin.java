/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import combatant.client.mixininterface.ITemporalMotionRenderState;
import combatant.client.render.engine.lookup.BlockEntityRenderStateCache;
import combatant.client.render.engine.lookup.RendererLookupCache;
import combatant.client.render.engine.temporal.TemporalMotionRuntime;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.CopperGolemStatueBlockRenderer;
import net.minecraft.client.renderer.blockentity.LecternRenderer;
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
        combatant.client.render.engine.blockentity.StaticModelGeometryCache.global().clear();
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
        if (!combatant$isStaticRenderStateRenderer(renderer)) return;
        BlockEntityRenderState cached = combatant$staticRenderStates.get(
                blockEntity, blockEntity.getLevel(), blockEntity.getBlockState(), renderer);
        if (cached == null) return;
        BlockEntityRenderState.extractBase(blockEntity, cached, crumblingOverlay);
        cir.setReturnValue(cached);
        cir.cancel();
    }

    @Inject(method = "tryExtractRenderState", at = @At("RETURN"))
    private void combatant$rememberStaticRenderState(BlockEntity blockEntity, float tickProgress,
                                                     ModelFeatureRenderer.CrumblingOverlay crumblingOverlay,
                                                     boolean renderBoundingBox,
                                                     CallbackInfoReturnable<BlockEntityRenderState> cir) {
        BlockEntityRenderState state = cir.getReturnValue();
        if (state == null) return;
        BlockEntityRenderer<?, ?> renderer = renderers.get(blockEntity.getType());
        if (!combatant$isStaticRenderStateRenderer(renderer)) return;
        // Lectern and copper-golem statue extraction depends only on block state; base fields
        // are refreshed on reuse. Other/dynamic renderers stay on immediate extraction.
        combatant$staticRenderStates.put(blockEntity, blockEntity.getLevel(),
                blockEntity.getBlockState(), renderer, state);
    }

    @Unique
    private static boolean combatant$isStaticRenderStateRenderer(@org.jetbrains.annotations.Nullable
                                                                 BlockEntityRenderer<?, ?> renderer) {
        return renderer != null
                && (renderer.getClass() == LecternRenderer.class
                || renderer.getClass() == CopperGolemStatueBlockRenderer.class);
    }

    @Inject(method = "tryExtractRenderState(Lnet/minecraft/world/level/block/entity/BlockEntity;FLnet/minecraft/client/renderer/feature/ModelFeatureRenderer$CrumblingOverlay;Z)Lnet/minecraft/client/renderer/blockentity/state/BlockEntityRenderState;", at = @At("RETURN"))
    private void combatant$captureTemporalMotion(BlockEntity blockEntity, float tickProgress,
                                                  ModelFeatureRenderer.CrumblingOverlay crumblingOverlay,
                                                  boolean renderBoundingBox,
                                                  CallbackInfoReturnable<BlockEntityRenderState> cir) {
        BlockEntityRenderState state = cir.getReturnValue();
        if (state instanceof ITemporalMotionRenderState temporalState) {
            temporalState.combatant$setTemporalMotionState(TemporalMotionRuntime.captureBlockEntity(blockEntity, state));
        }
    }
}
