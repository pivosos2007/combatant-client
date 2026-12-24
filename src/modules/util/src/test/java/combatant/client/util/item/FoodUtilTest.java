/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.item;

import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.Consumable;
import net.minecraft.world.item.consume_effects.ApplyStatusEffectsConsumeEffect;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class FoodUtilTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void readsTypedFoodPropertiesAndPreservesAbsentSentinels() {
        ItemStack stack = new ItemStack(Holder.direct(Items.APPLE, DataComponentMap.EMPTY));
        stack.set(DataComponents.FOOD, new FoodProperties(4, 2f, true));
        assertTrue(FoodUtil.isFood(stack));
        assertEquals(4, FoodUtil.getNutrition(stack));
        assertEquals(2f, FoodUtil.getSaturation(stack));
        assertTrue(FoodUtil.canAlwaysEat(stack));
        assertFalse(FoodUtil.isFood(null));
        assertEquals(0, FoodUtil.getNutrition(ItemStack.EMPTY));
        assertFalse(FoodUtil.canAlwaysEat(ItemStack.EMPTY));
        assertEquals(Float.NEGATIVE_INFINITY, FoodUtil.scoreFood(ItemStack.EMPTY));
    }

    @Test
    void scoresDeclaredEffectCategoriesWithTheirActualProbability() {
        ItemStack stack = new ItemStack(Holder.direct(Items.APPLE, DataComponentMap.EMPTY));
        stack.set(DataComponents.FOOD, new FoodProperties(4, 2f, false));
        stack.set(DataComponents.CONSUMABLE, Consumable.builder().build());
        assertEquals(80f, FoodUtil.scoreFood(stack));
        stack.set(DataComponents.CONSUMABLE, Consumable.builder()
                .onConsume(new ApplyStatusEffectsConsumeEffect(new MobEffectInstance(MobEffects.REGENERATION, 20), 1f))
                .onConsume(new ApplyStatusEffectsConsumeEffect(new MobEffectInstance(MobEffects.POISON, 20), 0.5f))
                .onConsume(new ApplyStatusEffectsConsumeEffect(new MobEffectInstance(MobEffects.HUNGER, 20), 0f))
                .build());
        assertEquals(83f, FoodUtil.scoreFood(stack));
    }

    @Test
    void effectEnumerationStillReturnsCopiesWithoutProbabilityFiltering() {
        ItemStack stack = new ItemStack(Holder.direct(Items.APPLE, DataComponentMap.EMPTY));
        MobEffectInstance original = new MobEffectInstance(MobEffects.POISON, 40);
        stack.set(DataComponents.CONSUMABLE, Consumable.builder()
                .onConsume(new ApplyStatusEffectsConsumeEffect(original, 0f)).build());
        var effects = FoodUtil.getFoodEffects(stack);
        assertEquals(1, effects.size());
        assertEquals(original, effects.getFirst());
        assertNotSame(original, effects.getFirst());
    }
}
