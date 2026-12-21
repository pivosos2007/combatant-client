/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.compat.appleskin;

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
import net.minecraft.world.item.component.Consumables;
import net.minecraft.world.item.consume_effects.ApplyStatusEffectsConsumeEffect;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class FoodHelperTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void healthIncrementMatchesAppleSkinReferenceValues() {
        // Reference values taken from AppleSkin 3.0.10 getEstimatedHealthIncrement(int, float, float).
        assertEquals(1.0f, FoodHelper.getEstimatedHealthIncrement(18, 0f, 0f), 1e-6f);
        assertEquals(5.0f, FoodHelper.getEstimatedHealthIncrement(18, 5f, 0f), 1e-6f);
        assertEquals(8.833334f, FoodHelper.getEstimatedHealthIncrement(20, 10f, 0f), 1e-5f);
        assertEquals(15.500001f, FoodHelper.getEstimatedHealthIncrement(20, 20f, 0f), 1e-5f);
        assertEquals(3.0f, FoodHelper.getEstimatedHealthIncrement(20, 0f, 0f), 1e-6f);
        assertEquals(4.833333f, FoodHelper.getEstimatedHealthIncrement(20, 5f, 3.5f), 1e-5f);
        assertEquals(4.0f, FoodHelper.getEstimatedHealthIncrement(19, 4f, 1f), 1e-6f);
        assertEquals(14.0f, FoodHelper.getEstimatedHealthIncrement(18, 20f, 3.5f), 1e-5f);
        assertEquals(0.0f, FoodHelper.getEstimatedHealthIncrement(17, 20f, 0f), 1e-6f);
        assertEquals(0.0f, FoodHelper.getEstimatedHealthIncrement(20, 5f, Float.NaN), 1e-6f);
        assertEquals(0.0f, FoodHelper.getEstimatedHealthIncrement(20, 5f, Float.POSITIVE_INFINITY), 1e-6f);
        assertEquals(2.0f, FoodHelper.getEstimatedHealthIncrement(19, 0.5f, 3.99f), 1e-6f);
        assertEquals(3.5f, FoodHelper.getEstimatedHealthIncrement(20, 2f, 0f), 1e-6f);
        assertEquals(6.166667f, FoodHelper.getEstimatedHealthIncrement(20, 6f, 0f), 1e-5f);
        assertEquals(14.833333f, FoodHelper.getEstimatedHealthIncrement(20, 20f, 4f), 1e-5f);
    }

    @Test
    void foodQueriesKeepDefaultAndModifiedComponentsForPlainFood() {
        FoodProperties food = new FoodProperties(4, 2.4f, false);
        ItemStack stack = new ItemStack(Holder.direct(Items.APPLE,
                DataComponentMap.builder().set(DataComponents.FOOD, food)
                        .set(DataComponents.CONSUMABLE, Consumables.DEFAULT_FOOD).build()));
        assertTrue(FoodHelper.isFood(stack));
        assertFalse(FoodHelper.isFood(ItemStack.EMPTY));
        ConsumableFood values = FoodHelper.getDefaultFoodValues(stack);
        assertEquals(food, values.food());
        assertEquals(Consumables.DEFAULT_FOOD, values.consumable());
        FoodHelper.QueriedFoodResult result = FoodHelper.query(stack, null);
        assertNotNull(result);
        assertEquals(food, result.defaultFoodComponent());
        assertEquals(food, result.modifiedFoodComponent());
        assertEquals(Consumables.DEFAULT_FOOD, result.consumableComponent());
        assertNull(FoodHelper.query(new ItemStack(Holder.direct(Items.STICK, DataComponentMap.EMPTY)), null));
    }

    @Test
    void rottenFoodDetectionTreatsHarmfulEffectsAsRotten() {
        assertFalse(FoodHelper.isRotten(null));
        assertFalse(FoodHelper.isRotten(Consumables.DEFAULT_FOOD));
        Consumable rotten = new Consumable(
                Consumables.DEFAULT_FOOD.consumeSeconds(),
                Consumables.DEFAULT_FOOD.animation(),
                Consumables.DEFAULT_FOOD.sound(),
                Consumables.DEFAULT_FOOD.hasConsumeParticles(),
                List.of(new ApplyStatusEffectsConsumeEffect(new MobEffectInstance(MobEffects.POISON, 100, 0))));
        assertTrue(FoodHelper.isRotten(rotten));
    }
}
