/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import combatant.client.util.world.observation.SectionFactsOwner;
import combatant.client.util.world.observation.WorldSectionFacts;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LevelChunkSection.class)
public abstract class LevelChunkSectionMixin implements SectionFactsOwner {
    @Unique private WorldSectionFacts combatant$facts;

    @Override
    public WorldSectionFacts combatant$sectionFacts() {
        if (combatant$facts == null) combatant$facts = new WorldSectionFacts();
        return combatant$facts;
    }

    @Override
    public WorldSectionFacts combatant$existingSectionFacts() { return combatant$facts; }

    @Inject(method = "setBlockState(IIILnet/minecraft/world/level/block/state/BlockState;Z)Lnet/minecraft/world/level/block/state/BlockState;", at = @At("RETURN"))
    private void combatant$updateFacts(int x, int y, int z, BlockState state, boolean lock,
                                       CallbackInfoReturnable<BlockState> cir) {
        if (combatant$facts != null) combatant$facts.changed(x, y, z, cir.getReturnValue(), state);
        combatant.client.render.visibility.WorldVisibilityService.invalidateWorldContent();
    }

    @Inject(method = "recalcBlockCounts", at = @At("RETURN"))
    private void combatant$recountFacts(CallbackInfo ci) {
        if (combatant$facts != null) combatant$facts.replaced();
        combatant.client.render.visibility.WorldVisibilityService.invalidateWorldContent();
    }

    @Inject(method = "read", at = @At("HEAD"))
    private void combatant$replaceFacts(FriendlyByteBuf buffer, CallbackInfo ci) {
        if (combatant$facts != null) combatant$facts.replaced();
        combatant.client.render.visibility.WorldVisibilityService.invalidateWorldContent();
    }
}
