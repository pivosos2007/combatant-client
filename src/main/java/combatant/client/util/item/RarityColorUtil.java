/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.item;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;

/**
 * Rarity -> RGBA for DropESP. Enchanted items have at least RARE rarity.
 */
public final class RarityColorUtil implements ItemRarityColorProvider {

    public static final RarityColorUtil INSTANCE = new RarityColorUtil();

    private RarityColorUtil() {
    }

    @Override
    public float[] getRarityColor(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return white();
        }

        Rarity rarity = effectiveRarity(stack);

        int argb = RarityColorConfig.INSTANCE.getColor(rarity);
        int rgb = argb & 0x00FFFFFF;
        float r = (rgb >> 16 & 0xFF) / 255f;
        float g = (rgb >> 8 & 0xFF) / 255f;
        float b = (rgb & 0xFF) / 255f;

        return new float[]{r, g, b, 1f};
    }

    public Rarity effectiveRarity(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return Rarity.COMMON;
        Rarity rarity = stack.getOrDefault(DataComponents.RARITY, Rarity.COMMON);
        return stack.isEnchanted() ? forceAtLeastRarity(rarity, Rarity.RARE) : rarity;
    }

    private Rarity forceAtLeastRarity(Rarity current, Rarity min) {
        return current.ordinal() < min.ordinal() ? min : current;
    }

    private float[] white() {
        return new float[]{1f, 1f, 1f, 1f};
    }
}
