/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * Reusable lookup key for UI item render-state resolution. It is only used as a hash-map
 * probe and never stored; stored keys keep the immutable {@link ItemResolveKey} snapshot.
 */
final class ItemResolveProbe {
    @Nullable LocalPlayer player;
    ItemStack stack;
    int seed;
    int hash;

    void set(@Nullable LocalPlayer player, ItemStack stack, int seed) {
        this.player = player;
        this.stack = stack;
        this.seed = seed;
        this.hash = ItemResolveKey.hash(player, stack, seed);
    }

    void clear() {
        player = null;
        stack = null;
        seed = 0;
        hash = 0;
    }

    @Override
    public int hashCode() {
        return hash;
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) return true;
        if (obj instanceof ItemResolveKey key) return key.matches(this);
        if (obj instanceof ItemResolveProbe other) {
            return seed == other.seed && player == other.player
                    && ItemStack.isSameItemSameComponents(stack, other.stack);
        }
        return false;
    }
}
