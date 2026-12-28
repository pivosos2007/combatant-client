/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import combatant.client.mixininterface.IVisibilityState;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(BlockEntity.class)
public abstract class BlockEntityVisibilityMixin implements IVisibilityState {
    @Unique private boolean combatant$primaryViewCulled;
    @Unique private boolean combatant$primaryViewOutOfCamera;
    @Unique private long combatant$forceVisibleUntilMillis;
    @Unique private long combatant$cullRevision = -1L;

    @Override
    public boolean combatant$isPrimaryViewCulled() {
        return combatant$primaryViewCulled;
    }

    @Override
    public void combatant$setPrimaryViewCulled(boolean culled) {
        combatant$primaryViewCulled = culled;
    }

    @Override
    public boolean combatant$isPrimaryViewOutOfCamera() {
        return combatant$primaryViewOutOfCamera;
    }

    @Override
    public void combatant$setPrimaryViewOutOfCamera(boolean outOfCamera) {
        combatant$primaryViewOutOfCamera = outOfCamera;
    }

    @Override
    public void combatant$forceVisibleFor(long durationMillis) {
        long now = System.currentTimeMillis();
        long until = now + Math.max(0L, durationMillis);
        if (until > combatant$forceVisibleUntilMillis) combatant$forceVisibleUntilMillis = until;
    }

    @Override
    public boolean combatant$isForcedVisible() {
        return combatant$forceVisibleUntilMillis > 0L
                && System.currentTimeMillis() < combatant$forceVisibleUntilMillis;
    }

    @Override
    public long combatant$getCullRevision() {
        return combatant$cullRevision;
    }

    @Override
    public void combatant$setCullRevision(long revision) {
        combatant$cullRevision = revision;
    }
}
