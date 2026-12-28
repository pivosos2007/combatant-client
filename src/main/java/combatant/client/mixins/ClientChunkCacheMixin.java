/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import combatant.client.util.world.observation.ChunkRegion;
import combatant.client.util.world.observation.ChunkWindowOwner;
import combatant.client.util.world.observation.WorldViewOwner;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientChunkCache.class)
public abstract class ClientChunkCacheMixin implements ChunkWindowOwner {
    @Shadow @Final private ClientLevel level;

    @Shadow
    private static int calculateStorageRange(int distance) { throw new AssertionError(); }

    @Unique private int combatant$radius;
    @Unique private int combatant$centerX;
    @Unique private int combatant$centerZ;
    @Unique private ChunkRegion combatant$window;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void combatant$initializeWindow(ClientLevel level, int distance, CallbackInfo ci) {
        combatant$radius = calculateStorageRange(distance);
        combatant$updateWindow();
    }

    @Inject(method = "updateViewRadius", at = @At("RETURN"))
    private void combatant$resizeWindow(int distance, CallbackInfo ci) {
        combatant$radius = calculateStorageRange(distance);
        combatant$updateWindow();
    }

    @Inject(method = "updateViewCenter", at = @At("RETURN"))
    private void combatant$moveWindow(int x, int z, CallbackInfo ci) {
        combatant$centerX = x;
        combatant$centerZ = z;
        combatant$updateWindow();
    }

    @Unique
    private void combatant$updateWindow() {
        ChunkRegion next = new ChunkRegion(combatant$centerX - combatant$radius,
                combatant$centerZ - combatant$radius, combatant$centerX + combatant$radius,
                combatant$centerZ + combatant$radius);
        if (next.equals(combatant$window)) return;
        combatant$window = next;
        combatant.client.render.visibility.WorldVisibilityService.invalidateWorldContent();
        var view = ((WorldViewOwner) level).combatant$worldView();
        if (view != null) view.observeChunkWindowChange();
    }

    @Override
    public ChunkRegion combatant$chunkWindow() { return combatant$window; }
}
