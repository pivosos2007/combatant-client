/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import net.minecraft.world.level.entity.LevelEntityGetter;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import combatant.client.features.module.Modules;
import combatant.client.features.module.modules.visuals.NoRender;
import combatant.client.util.block.BlockObservationHub;
import combatant.client.util.world.observation.ClientWorldView;
import combatant.client.util.world.observation.WorldViewOwner;
import net.minecraft.world.entity.Entity;
import combatant.client.render.engine.light.BlockLightChangeTracker;
import org.spongepowered.asm.mixin.Unique;

@Mixin(ClientLevel.class)
public abstract class ClientLevelMixin implements WorldViewOwner {

    @Shadow protected abstract LevelEntityGetter<Entity> getEntities();

    @Override
    public Iterable<Entity> combatant$observedEntities() { return getEntities().getAll(); }

    @Unique
    private ClientWorldView combatant$worldView;

    @Override
    public ClientWorldView combatant$worldView() {
        return combatant$worldView;
    }

    @Inject(method = "tickNonPassenger", at = @At("HEAD"), cancellable = true)
    private void combatant$skipCulledEntityTick(Entity entity, CallbackInfo ci) {
        combatant.client.render.visibility.WorldVisibilityService visibility =
                combatant.client.render.visibility.WorldVisibilityService.get();
        if (visibility.shouldSkipEntityTick(entity)) {
            visibility.minimalEntityTick(entity);
            ci.cancel();
        }
    }

    @Inject(method = "<init>", at = @At("RETURN"))
    private void combatant$initializeWorldView(ClientPacketListener connection,
                                               ClientLevel.ClientLevelData levelData,
                                               ResourceKey<Level> dimension,
                                               Holder<DimensionType> dimensionType,
                                               int viewDistance,
                                               int simulationDistance,
                                               LevelExtractor extractor,
                                               int seaLevel,
                                               CallbackInfo ci) {
        combatant$worldView = new ClientWorldView((ClientLevel) (Object) this);
    }

    @Inject(method = "setServerVerifiedBlockState", at = @At("TAIL"))
    private void combatant$recordBlockUpdate(BlockPos pos, BlockState state, @Block.UpdateFlags int flags, CallbackInfo ci) {
        BlockObservationHub.observeWorldUpdate(pos, state);
        if (combatant$worldView != null) combatant$worldView.observeWorldChange();
    }

    @Inject(method = "onChunkLoaded", at = @At("TAIL"))
    private void combatant$invalidateBlockLightOnChunkLoad(ChunkPos pos, CallbackInfo ci) {
        BlockLightChangeTracker.markChanged();
        combatant.client.render.visibility.WorldVisibilityService.invalidateWorldContent();
        if (combatant$worldView != null) combatant$worldView.observeChunkChange(pos.x(), pos.z());
    }

    @Inject(method = "unload", at = @At("TAIL"))
    private void combatant$invalidateBlockLightOnChunkUnload(LevelChunk chunk, CallbackInfo ci) {
        BlockLightChangeTracker.markChanged();
        combatant.client.render.visibility.WorldVisibilityService.invalidateWorldContent();
        if (combatant$worldView != null) combatant$worldView.observeChunkChange(chunk.getPos().x(), chunk.getPos().z());
    }

    @Inject(method = "setBlock", at = @At("RETURN"))
    private void combatant$observeLocalBlockChange(BlockPos pos, BlockState state, int flags,
                                                   int recursionLeft, CallbackInfoReturnable<Boolean> cir) {
        if (combatant$worldView != null && Boolean.TRUE.equals(cir.getReturnValue())) combatant$worldView.observeWorldChange();
    }

    @Inject(method = "tickEntities", at = @At("HEAD"))
    private void combatant$beginVisibilityTick(CallbackInfo ci) {
        combatant.client.render.visibility.WorldVisibilityService.get().beginEntityTick();
    }

    @Inject(method = "tickEntities", at = @At("RETURN"))
    private void combatant$observeEntityTick(CallbackInfo ci) {
        if (combatant$worldView != null) combatant$worldView.observeEntityTick();
    }

    @Inject(method = "removeEntity", at = @At("RETURN"))
    private void combatant$observeEntityRemoval(int id, Entity.RemovalReason reason, CallbackInfo ci) {
        if (combatant$worldView != null) combatant$worldView.observeEntityRemoval(id);
    }

    @Inject(
            method = "doAddParticle(Lnet/minecraft/core/particles/ParticleOptions;ZZDDDDDD)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void combatant$noRenderEatParticles(
            ParticleOptions effect,
            boolean force,
            boolean canSpawnOnMinimal,
            double x, double y, double z,
            double vx, double vy, double vz,
            CallbackInfo ci
    ) {
        NoRender nr = Modules.get(NoRender.class);
        if (nr == null || !nr.isEnabled()) return;

        if (nr.off(NoRender.OPTION_EAT_PARTICLES)
                && effect instanceof ItemParticleOption) {
            ci.cancel();
        }

        if (nr.off(NoRender.OPTION_HIT_PARTICLES)) {
            var type = effect.getType();
            if (type == ParticleTypes.DAMAGE_INDICATOR
                    || type == ParticleTypes.CRIT
                    || type == ParticleTypes.ENCHANTED_HIT) {
                ci.cancel();
            }
        }

        if (nr.off(NoRender.OPTION_SWEEP_PARTICLES)) {
            var type = effect.getType();
            if (type == ParticleTypes.SWEEP_ATTACK) {
                ci.cancel();
            }
        }
    }

@Inject(method = "addDestroyBlockEffect", at = @At("HEAD"), cancellable = true)
    private void combatant$noRenderBlockBreakParticles(BlockPos pos, BlockState state, CallbackInfo ci) {
        NoRender noRender = Modules.get(NoRender.class);
        if (noRender != null
                && (noRender.offParticle(NoRender.OPTION_ALL_PARTICLES) || noRender.offParticle(NoRender.OPTION_BLOCK_BREAK_PARTICLES))) {
            ci.cancel();
        }
    }

    @Inject(method = "addBreakingBlockEffects", at = @At("HEAD"), cancellable = true)
    private void combatant$noRenderBlockBreakingParticles(BlockPos pos, Direction direction, boolean playSound, CallbackInfo ci) {
        NoRender noRender = Modules.get(NoRender.class);
        if (noRender != null
                && (noRender.offParticle(NoRender.OPTION_ALL_PARTICLES) || noRender.offParticle(NoRender.OPTION_BLOCK_BREAKING_PARTICLES))) {
            ci.cancel();
        }
    }

    @org.spongepowered.asm.mixin.injection.Redirect(
            method = "tickWeatherEffects",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/multiplayer/ClientLevel;addParticle(Lnet/minecraft/core/particles/ParticleOptions;DDDDDD)V"
            )
    )
    private void combatant$noRenderRainSplash(
            ClientLevel level,
            ParticleOptions effect,
            double x, double y, double z,
            double vx, double vy, double vz
    ) {
        NoRender noRender = Modules.get(NoRender.class);
        if (noRender != null
                && (noRender.offParticle(NoRender.OPTION_ALL_PARTICLES) || noRender.offParticle(NoRender.OPTION_RAIN_SPLASH_PARTICLES))) {
            return;
        }
        level.addParticle(effect, x, y, z, vx, vy, vz);
    }
}
