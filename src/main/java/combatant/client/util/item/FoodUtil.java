/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.item;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.Consumable;
import net.minecraft.world.item.consume_effects.ApplyStatusEffectsConsumeEffect;
import net.minecraft.world.item.consume_effects.ConsumeEffect;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Queries food and consumable components and ranks food for item selection.
 * Reads live player or stack state; callers must use the owning game thread or
 * otherwise ensure that the inputs are not concurrently mutated.
 */
public enum FoodUtil {
    ;

    /** Returns whether a nonempty stack has a food component, independently of whether it can be consumed now. */
    public static boolean isFood(ItemStack stack) {
        return getFoodComponent(stack) != null;
    }

    /** Returns current hunger points, or zero when the player or its food data is unavailable. */
    public static int getFoodLevel(Player player) {
        if (player == null) return 0;
        FoodData hungerManager = player.getFoodData();
        if (hungerManager == null) return 0;
        return hungerManager.getFoodLevel();
    }

    /** Returns current player saturation points, or zero when food data is unavailable. */
    public static float getSaturationLevel(Player player) {
        if (player == null) return 0f;
        FoodData hungerManager = player.getFoodData();
        if (hungerManager == null) return 0f;
        return hungerManager.getSaturationLevel();
    }

    /** Returns the food component nutrition in hunger points, or zero for an absent component. */
    public static int getNutrition(ItemStack stack) {
        FoodProperties food = getFoodComponent(stack);
        return food == null ? 0 : food.nutrition();
    }

    /** Returns the food component saturation value, or zero for an absent component. */
    public static float getSaturation(ItemStack stack) {
        FoodProperties food = getFoodComponent(stack);
        return food == null ? 0f : food.saturation();
    }

    /** Returns whether the food component allows eating despite a full hunger bar; not a complete usability check. */
    public static boolean canAlwaysEat(ItemStack stack) {
        FoodProperties food = getFoodComponent(stack);
        return food != null && food.canAlwaysEat();
    }

    /**
     * Ranks food using ten times nutrition plus twenty times saturation and a
     * status-effect adjustment. Returns negative infinity for non-food stacks.
     * Each declared status effect contributes its category weight multiplied by
     * the probability of its consume action. Duration and amplifier are not
     * considered; other consume-action types do not contribute.
     */
    public static float scoreFood(ItemStack stack) {
        FoodProperties food = getFoodComponent(stack);
        if (food == null) return Float.NEGATIVE_INFINITY;
        return food.nutrition() * 10.0f + food.saturation() * 20.0f
                + scoreEffects(stack.get(DataComponents.CONSUMABLE));
    }

    /**
     * Copies the status-effect instances declared by apply-status-effects consume actions.
     * Does not require a food component and does not model probability, removal,
     * or the actual outcome of consuming the stack. The returned instances are
     * new copies; the empty list may be immutable.
     */
    public static List<MobEffectInstance> getFoodEffects(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return Collections.emptyList();
        Consumable consumable = stack.get(DataComponents.CONSUMABLE);
        if (consumable == null) return Collections.emptyList();
        List<MobEffectInstance> out = new ArrayList<>();
        for (ConsumeEffect effect : consumable.onConsumeEffects()) {
            if (effect instanceof ApplyStatusEffectsConsumeEffect apply) {
                for (MobEffectInstance inst : apply.effects()) {
                    out.add(new MobEffectInstance(inst));
                }
            }
        }
        return out;
    }

    /** Returns the probability-weighted category adjustment from declared apply-status-effects actions. */
    private static float scoreEffects(Consumable consumable) {
        if (consumable == null) return 0f;
        float score = 0f;
        for (ConsumeEffect effect : consumable.onConsumeEffects()) {
            if (!(effect instanceof ApplyStatusEffectsConsumeEffect apply)) continue;
            float chance = apply.probability();
            if (chance == 0f) continue;
            for (MobEffectInstance instance : apply.effects()) {
                float weight = switch (instance.getEffect().value().getCategory()) {
                    case BENEFICIAL -> 6.0f;
                    case HARMFUL -> -6.0f;
                    default -> 2.0f;
                };
                score += weight * chance;
            }
        }
        return score;
    }

    /** Returns the food component of a nonempty stack, or null. */
    private static FoodProperties getFoodComponent(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return null;
        return stack.get(DataComponents.FOOD);
    }
}
