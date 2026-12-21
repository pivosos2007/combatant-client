/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.player;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffectUtil;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Estimates block-breaking progress for a candidate hotbar stack using current client-side
 * player effects and attributes.
 *
 * <p>The estimate uses the supplied stack for base destroy speed and harvest eligibility.
 * Efficiency is derived from a separately supplied enchantment source instead of the player's
 * current mining-efficiency attribute. A caller modeling a server-side temporary equipment swap
 * can supply the stack whose enchantments were previously applied by the server. This is an
 * estimate, not a guarantee of server progress or exact parity with modified mining rules.</p>
 *
 * <p>Read live world and player state on the client thread.</p>
 */
public final class BreakSpeedUtil {

    private BreakSpeedUtil() {
    }

    /**
     * Estimates progress using the candidate stack as its own Efficiency source.
     * @param player local player, or null when unavailable
     * @param level client world, or null when unavailable
     * @param pos block position used for hardness lookup
     * @param state target state, or null when unavailable
     * @param stack non-null candidate stack; use {@link ItemStack#EMPTY} for an empty hand
     * @return estimated fraction per tick; zero for unavailable, air or unbreakable blocks,
     *         at least one for instant breaking
     */
    public static float progressPerTick(LocalPlayer player, ClientLevel level, BlockPos pos, BlockState state,
                                        ItemStack stack) {
        return progressPerTick(player, level, pos, state, stack, stack);
    }

    /**
     * Same as {@link #progressPerTick(LocalPlayer, ClientLevel, BlockPos, BlockState, ItemStack)}, but
     * the Efficiency bonus comes from {@code efficiencySource} while base speed and harvest checks
     * use {@code stack}. Both stacks must be non-null.
     * @param player local player, or null when unavailable
     * @param level client world, or null when unavailable
     * @param pos block position used for hardness lookup
     * @param state target state, or null when unavailable
     * @param stack candidate stack for base speed and harvest checks
     * @param efficiencySource stack supplying the Efficiency enchantment
     * @return estimated fraction per tick; not clamped to one
     */
    public static float progressPerTick(LocalPlayer player, ClientLevel level, BlockPos pos, BlockState state,
                                        ItemStack stack, ItemStack efficiencySource) {
        if (player == null || level == null || state == null || state.isAir()) return 0.0f;
        float hardness = state.getDestroySpeed(level, pos);
        if (hardness < 0.0f) return 0.0f;
        if (hardness == 0.0f) return 1.0f;
        boolean correctTool = !state.requiresCorrectToolForDrops() || stack.isCorrectToolForDrops(state);
        return destroySpeed(player, level, stack, efficiencySource, state) / hardness / (correctTool ? 30.0f : 100.0f);
    }

    /**
     * Calculates effective mining speed before dividing by hardness and the harvest penalty.
     * Applies the current player's dig-speed effects, fatigue, block-breaking and submerged
     * attributes, and airborne penalty. All inputs must be non-null.
     * @param player player supplying effects and attributes
     * @param level world supplying the enchantment registry
     * @param stack candidate for base destroy speed
     * @param efficiencySource stack supplying Efficiency
     * @param state target block state
     * @return estimated destroy speed, without hardness or harvest divisor
     */
    public static float destroySpeed(LocalPlayer player, ClientLevel level, ItemStack stack,
                                     ItemStack efficiencySource, BlockState state) {
        float speed = stack.getDestroySpeed(state);
        if (speed > 1.0f) {
            int efficiency = efficiencyLevel(level, efficiencySource);
            if (efficiency > 0) speed += efficiency * efficiency + 1;
        }

        if (MobEffectUtil.hasDigSpeed(player)) {
            speed *= 1.0f + (MobEffectUtil.getDigSpeedAmplification(player) + 1) * 0.2f;
        }

        MobEffectInstance fatigue = player.getEffect(MobEffects.MINING_FATIGUE);
        if (fatigue != null) {
            speed *= switch (fatigue.getAmplifier()) {
                case 0 -> 0.3f;
                case 1 -> 0.09f;
                case 2 -> 0.0027f;
                default -> 8.1E-4f;
            };
        }

        speed *= (float) player.getAttributeValue(Attributes.BLOCK_BREAK_SPEED);
        if (player.isEyeInFluid(FluidTags.WATER)) {
            AttributeInstance submerged = player.getAttribute(Attributes.SUBMERGED_MINING_SPEED);
            if (submerged != null) speed *= (float) submerged.getValue();
        }
        if (!player.onGround()) speed /= 5.0f;
        return speed;
    }

    /**
     * Selects the first hotbar slot with the greatest positive estimated progress per tick.
     * Empty slots are eligible, and equal scores retain the lower slot index.
     * @param player local player, or null when unavailable
     * @param level client world, or null when unavailable
     * @param pos block position used for hardness lookup
     * @param state target state, or null when unavailable
     * @return slot 0 through 8, or -1 if unavailable or no candidate has positive progress
     */
    public static int bestHotbarSlot(LocalPlayer player, ClientLevel level, BlockPos pos, BlockState state) {
        return bestHotbarSlot(player, level, pos, state, false);
    }

    /**
     * Selects the fastest eligible hotbar slot, with the same ordering as the unrestricted scan.
     * @param player local player, or null when unavailable
     * @param level client world, or null when unavailable
     * @param pos block position used for hardness lookup
     * @param state target state, or null when unavailable
     * @param requireCorrectTool whether to exclude incorrect tools for states that require
     *                           a correct tool for drops
     * @return slot 0 through 8, or -1 if unavailable or no eligible candidate has positive progress
     */
    public static int bestHotbarSlot(LocalPlayer player, ClientLevel level, BlockPos pos, BlockState state,
                                     boolean requireCorrectTool) {
        if (player == null || level == null || state == null || state.isAir()) return -1;
        boolean filter = requireCorrectTool && state.requiresCorrectToolForDrops();
        int best = -1;
        float bestProgress = 0.0f;
        for (int slot = 0; slot < 9; slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (filter && !stack.isCorrectToolForDrops(state)) continue;
            float progress = progressPerTick(player, level, pos, state, stack);
            if (progress > bestProgress) {
                bestProgress = progress;
                best = slot;
            }
        }
        return best;
    }

    /** Resolves Efficiency in the supplied world registry; missing enchantments contribute zero. */
    private static int efficiencyLevel(ClientLevel level, ItemStack stack) {
        if (stack.isEmpty()) return 0;
        Registry<Enchantment> registry = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        Enchantment efficiency = registry.getValue(Enchantments.EFFICIENCY);
        if (efficiency == null) return 0;
        Holder<Enchantment> holder = registry.wrapAsHolder(efficiency);
        return EnchantmentHelper.getItemEnchantmentLevel(holder, stack);
    }
}
