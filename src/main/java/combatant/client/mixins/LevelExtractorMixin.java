/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import combatant.client.util.block.BlockOutlineShapeResolver;
import combatant.client.render.sky.SkyRenderPolicy;
import combatant.client.mixins.accessors.LevelExtractorAccessor;
import combatant.client.mixins.accessors.LevelRendererAccessor;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SkyRenderer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import combatant.client.features.module.Modules;
import combatant.client.features.module.modules.visuals.Freecam;

@Mixin(LevelExtractor.class)
public abstract class LevelExtractorMixin {
    @Shadow
    @Final
    private LevelRenderer levelRenderer;

    @Shadow
    private boolean shouldResetSkyRenderer;

    @Inject(method = "extract", at = @At("HEAD"))
    private void combatant$prepareVisibility(DeltaTracker tickCounter, Camera camera, float tickDelta,
                                            CallbackInfo ci) {
        combatant.client.render.visibility.WorldVisibilityService visibility =
                combatant.client.render.visibility.WorldVisibilityService.get();
        visibility.beginRenderFrame();
        visibility.prepare(Minecraft.getInstance(), camera, tickDelta);
    }

    @Inject(method = "extract", at = @At("HEAD"))
    private void combatant$ensureSkyRenderer(DeltaTracker tickCounter, Camera camera, float tickDelta,
                                             CallbackInfo ci) {
        LevelRendererAccessor renderer = (LevelRendererAccessor) levelRenderer;
        SkyRenderer current = renderer.combatant$getSkyRendering();
        if (shouldResetSkyRenderer) {
            if (current != null) current.close();
            renderer.combatant$setSkyRendering(null);
            current = null;
            shouldResetSkyRenderer = false;
        }
        if (!SkyRenderPolicy.shouldProvideSkyRenderer(current != null)) return;
        renderer.combatant$setSkyRendering(new SkyRenderer(
                renderer.combatant$getTextureManager(), renderer.combatant$getAtlasManager()));
    }

    @WrapOperation(
            method = "extractBlockOutline",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/level/block/state/BlockState;getShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/shapes/CollisionContext;)Lnet/minecraft/world/phys/shapes/VoxelShape;")
    )
    private VoxelShape combatant$outlineShape(BlockState state, BlockGetter world, BlockPos pos,
                                              CollisionContext context, Operation<VoxelShape> original) {
        VoxelShape vanillaShape = original.call(state, world, pos, context);
        return BlockOutlineShapeResolver.resolve(state, world, pos, context, vanillaShape);
    }

    @Inject(method = "isEntityVisible", at = @At("HEAD"))
    private void combatant$observeEntityVisibility(net.minecraft.world.entity.Entity entity,
                                                   Frustum frustum,
                                                   double camX, double camY, double camZ,
                                                   float tickDelta, long tickMillis,
                                                   org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Boolean> cir) {
        combatant.client.render.visibility.WorldVisibilityService.get()
                .observeVanillaEntity(entity, frustum, tickDelta);
    }

    @Inject(method = "extractVisibleEntities", at = @At("TAIL"))
    private void freecam$addLocalPlayer(
            Camera camera,
            Frustum frustum,
            DeltaTracker tickCounter,
            LevelRenderState renderStates,
            CallbackInfo ci
    ) {
        Freecam fc = Modules.get(Freecam.class);
        Minecraft mc = Minecraft.getInstance();

        if (fc == null || !fc.isCameraActive()) return;
        if (mc.player == null) return;

        for (EntityRenderState state : renderStates.entityRenderStates) {
            if (state instanceof AvatarRenderState prs && prs.id == mc.player.getId()) {
                return;
            }
        }

        EntityRenderState state = ((LevelExtractorAccessor) this).combatant$invokeExtractEntity(
                mc.player,
                tickCounter.getGameTimeDeltaPartialTick(false)
        );

        if (state instanceof AvatarRenderState prs) {
            renderStates.entityRenderStates.add(prs);
        }
    }
}
