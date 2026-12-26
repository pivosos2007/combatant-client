/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Portions adapted from AppleSkin 3.0.10 by squeek502 (Unlicense).
 * See THIRD_PARTY_NOTICES.md and THIRD_PARTY_LICENSES/AppleSkin-Unlicense.txt.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.food;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.Consumable;
import net.minecraft.world.item.component.Consumables;
import net.minecraft.world.item.consume_effects.ApplyStatusEffectsConsumeEffect;
import net.minecraft.world.item.consume_effects.ConsumeEffect;

public final class FoodHelper {
    public static final FoodProperties EMPTY_FOOD_COMPONENT = new FoodProperties(0, 0f, false);
    public static final Consumable DEFAULT_CONSUMABLE_COMPONENT = Consumables.DEFAULT_FOOD;
    public static final float REGEN_EXHAUSTION_INCREMENT = 6.0f;
    public static final float MAX_EXHAUSTION = 4.0f;

    private FoodHelper() { }

    public record QueriedFoodResult(
            FoodProperties defaultFoodComponent,
            FoodProperties modifiedFoodComponent,
            Consumable consumableComponent,
            ItemStack itemStack
    ) { }

    public static boolean isFood(ItemStack itemStack) {
        return itemStack != null && itemStack.has(DataComponents.FOOD) && itemStack.has(DataComponents.CONSUMABLE);
    }

    public static boolean canConsume(Player player, FoodProperties foodComponent) {
        return player.canEat(foodComponent.canAlwaysEat());
    }

    public static ConsumableFood getDefaultFoodValues(ItemStack itemStack) {
        return new ConsumableFood(
                itemStack.getOrDefault(DataComponents.FOOD, EMPTY_FOOD_COMPONENT),
                itemStack.getOrDefault(DataComponents.CONSUMABLE, DEFAULT_CONSUMABLE_COMPONENT)
        );
    }

    public static QueriedFoodResult query(ItemStack itemStack, Player player) {
        if (!isFood(itemStack)) return null;
        ConsumableFood defaultFood = getDefaultFoodValues(itemStack);
        return new QueriedFoodResult(
                defaultFood.food(), defaultFood.food(), defaultFood.consumable(), itemStack);
    }

    public static boolean isRotten(Consumable consumableComponent) {
        if (consumableComponent == null) return false;
        for (ConsumeEffect effect : consumableComponent.onConsumeEffects()) {
            if (effect instanceof ApplyStatusEffectsConsumeEffect applyEffect) {
                for (MobEffectInstance statusEffect : applyEffect.effects()) {
                    if (statusEffect.getEffect().value().getCategory() == MobEffectCategory.HARMFUL) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    public static float getEstimatedHealthIncrement(Player player, ConsumableFood consumableFood) {
        if (player.hurtTime <= 0) return 0.0f;
        FoodData stats = player.getFoodData();
        int foodLevel = Math.min(stats.getFoodLevel() + consumableFood.food().nutrition(), 20);
        float healthIncrement = 0.0f;
        if (foodLevel >= 18.0f && FoodSyncClient.naturalRegeneration()) {
            float saturationLevel = Math.min(stats.getSaturationLevel() + consumableFood.food().saturation(), (float) foodLevel);
            float exhaustionLevel = FoodExhaustion.get(player);
            healthIncrement = getEstimatedHealthIncrement(foodLevel, saturationLevel, exhaustionLevel);
        }
        for (ConsumeEffect effect : consumableFood.consumable().onConsumeEffects()) {
            if (effect instanceof ApplyStatusEffectsConsumeEffect applyEffect) {
                for (MobEffectInstance statusEffect : applyEffect.effects()) {
                    if (statusEffect.getEffect() == MobEffects.REGENERATION) {
                        int amplifier = statusEffect.getAmplifier();
                        int duration = statusEffect.getDuration();
                        healthIncrement += (float) Math.floor(duration / Math.max(50 >> amplifier, 1));
                        break;
                    }
                }
            }
        }
        return healthIncrement;
    }

    public static float getEstimatedHealthIncrement(int foodLevel, float saturationLevel, float exhaustionLevel) {
        float health = 0.0f;
        if (!Float.isFinite(exhaustionLevel) || !Float.isFinite(saturationLevel)) return 0.0f;
        while (foodLevel >= 18) {
            while (exhaustionLevel > MAX_EXHAUSTION) {
                exhaustionLevel -= MAX_EXHAUSTION;
                if (saturationLevel > 0.0f) {
                    saturationLevel = Math.max(saturationLevel - 1.0f, 0.0f);
                } else {
                    foodLevel--;
                }
            }
            if (foodLevel >= 20 && Float.compare(saturationLevel, Float.MIN_NORMAL) > 0) {
                float limitedSaturationLevel = Math.min(saturationLevel, REGEN_EXHAUSTION_INCREMENT);
                float exhaustionUntilAboveMax = Math.nextUp(MAX_EXHAUSTION) - exhaustionLevel;
                int numIterationsUntilAboveMax = Math.max(1, (int) Math.ceil(exhaustionUntilAboveMax / limitedSaturationLevel));
                health += limitedSaturationLevel / REGEN_EXHAUSTION_INCREMENT * numIterationsUntilAboveMax;
                exhaustionLevel += limitedSaturationLevel * numIterationsUntilAboveMax;
            } else if (foodLevel >= 18) {
                health++;
                exhaustionLevel += REGEN_EXHAUSTION_INCREMENT;
            }
        }
        return health;
    }
}
