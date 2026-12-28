/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ItemResolveProbeTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void probeMatchesStoredKeyAndFindsEntriesInFastUtilMap() {
        ItemStack stone = stack(Items.STONE);
        ItemStack iron = stack(Items.IRON_INGOT);
        ItemResolveProbe probe = new ItemResolveProbe();
        ItemResolveKey key = new ItemResolveKey(null, stone, 42);

        probe.set(null, stone, 42);
        assertEquals(key.hashCode(), probe.hashCode());
        assertTrue(probe.equals(key));
        assertTrue(key.equals(probe));

        Object2ObjectOpenHashMap<ItemResolveKey, String> map = new Object2ObjectOpenHashMap<>();
        map.put(key, "stone");
        assertEquals("stone", map.get(probe));

        probe.set(null, iron, 42);
        assertNotEquals(key.hashCode(), probe.hashCode());
        assertFalse(probe.equals(key));
        assertEquals(null, map.get(probe));

        probe.set(null, stone, 43);
        assertNotEquals(key.hashCode(), probe.hashCode());
        assertFalse(key.equals(probe));

        probe.clear();
        assertEquals(0, probe.hashCode());
    }

    private static ItemStack stack(net.minecraft.world.item.Item item) {
        return new ItemStack(Holder.direct(item, DataComponentMap.EMPTY));
    }
}
