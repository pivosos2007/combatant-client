/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.item;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.Level;

/** Registry-backed enchantment level queries using the supplied world's registry. */
public enum EnchantUtil {
    ;

    /**
     * Compares a positive level against the definition held by {@code enchant}.
     * This does not validate item compatibility or other enchantment rules.
     *
     * @return true only when the holder is non-null and the level exceeds its maximum
     * @throws IllegalStateException if a reference holder is unbound
     */
    public static boolean isInvalidLevel(Holder<Enchantment> enchant, int level) {
        if (enchant == null || level <= 0) return false;
        Enchantment value = enchant.value();
        int max = value.getMaxLevel();
        return level > max;
    }

    /**
     * Looks up a holder in the supplied world's registry, without caching across worlds.
     *
     * @return the holder, or null if either argument or the entry is absent
     * @throws IllegalStateException if the enchantment registry is unavailable
     */
    public static Holder<Enchantment> holder(Level level, ResourceKey<Enchantment> key) {
        if (level == null || key == null) return null;
        return level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).get(key).orElse(null);
    }

    /**
     * Queries the stack through Minecraft's item enchantment helper. The registry
     * lookup precedes the null-stack check; an unavailable registry still fails.
     *
     * @return the level, or zero when the holder, stack or enchantment is absent
     */
    public static int level(Level level, ResourceKey<Enchantment> key, ItemStack stack) {
        Holder<Enchantment> holder = holder(level, key);
        return holder == null || stack == null ? 0 : EnchantmentHelper.getItemEnchantmentLevel(holder, stack);
    }
}
