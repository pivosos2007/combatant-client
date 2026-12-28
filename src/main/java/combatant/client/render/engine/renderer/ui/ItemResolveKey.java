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

public final class ItemResolveKey {
    final @Nullable LocalPlayer player;
    final ItemStack stack;
    final int seed;
    final int hash;

    ItemResolveKey(@Nullable LocalPlayer player, ItemStack stack, int seed) {
        this.player = player;
        // ItemDrawCommand already owns an immutable-for-the-frame stack copy. Keys live only
        // until the real UI frame boundary, so copying it again here is redundant and costly.
        this.stack = stack;
        this.seed = seed;
        this.hash = hash(player, stack, seed);
    }

    static int hash(@Nullable LocalPlayer player, ItemStack stack, int seed) {
        return 31 * (31 * ItemStack.hashItemAndComponents(stack) + seed) + System.identityHashCode(player);
    }

    boolean matches(ItemResolveKey other) {
        return other != null && seed == other.seed
                && player == other.player
                && ItemStack.isSameItemSameComponents(stack, other.stack);
    }

    boolean matches(ItemResolveProbe probe) {
        return probe != null && seed == probe.seed
                && player == probe.player
                && ItemStack.isSameItemSameComponents(stack, probe.stack);
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) return true;
        if (obj instanceof ItemResolveKey other) return matches(other);
        if (obj instanceof ItemResolveProbe probe) return matches(probe);
        return false;
    }

    @Override
    public int hashCode() {
        return hash;
    }
}
