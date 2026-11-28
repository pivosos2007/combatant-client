/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals.brewviewer;

import net.minecraft.core.BlockPos;
import net.minecraft.world.inventory.BrewingStandMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BiPredicate;

/** Client-thread snapshots, keyed by position and block-entity identity. */
final class BrewStandCache {
    private static final int LIMIT = 128;
    private final Map<BlockPos, Entry> entries = new LinkedHashMap<>(16, 0.75f, true);

    Entry get(BlockPos pos, BlockEntity owner) {
        Entry entry = entries.get(pos);
        return entry != null && entry.owner == owner ? entry : null;
    }

    Entry observe(BlockPos pos, BlockEntity owner, BrewingStandMenu menu, long tick) {
        Entry entry = get(pos, owner);
        if (entry == null) {
            entry = new Entry(owner);
            entries.put(pos.immutable(), entry);
            if (entries.size() > LIMIT) entries.remove(entries.keySet().iterator().next());
        }
        entry.capture(menu, tick);
        return entry;
    }

    void prune(long tick, BiPredicate<BlockPos, Entry> validEntry) {
        entries.entrySet().removeIf(e -> !BrewTiming.fresh(e.getValue().observedTick, tick)
                || !validEntry.test(e.getKey(), e.getValue()));
    }

    void invalidatePreviews() {
        entries.values().forEach(Entry::invalidatePreview);
    }

    void clear() {
        entries.clear();
    }

    static final class Entry {
        final BlockEntity owner;
        final ItemStack[] slots = {ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY};
        ItemStack[] preview;
        boolean previewRequested;
        long previewRevision;
        long observedTick;
        int remaining;
        int total;
        int fuel;
        int totalFuel;

        Entry(BlockEntity owner) {
            this.owner = owner;
        }

        void capture(BrewingStandMenu menu, long tick) {
            boolean inputChanged = false;
            for (int i = 0; i < slots.length; i++) {
                ItemStack stack = menu.getSlot(i).getItem();
                if (!ItemStack.matches(slots[i], stack)) {
                    slots[i] = stack.copy();
                    if (i < 4) inputChanged = true;
                }
            }
            if (inputChanged) invalidatePreview();
            observedTick = tick;
            remaining = menu.getBrewingTicks();
            total = menu.getTotalBrewingTicks();
            fuel = menu.getFuel();
            totalFuel = menu.getTotalFuel();
        }

        void invalidatePreview() {
            preview = null;
            previewRequested = false;
            previewRevision++;
        }
    }
}
