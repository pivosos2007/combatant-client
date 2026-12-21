/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.combat.autoanchor;

import combatant.client.util.block.interaction.BlockInteractionPipeline;
import combatant.client.util.combat.CombatBlockUseUtil;
import combatant.client.util.combat.RubberHandUseUtil;
import combatant.client.util.player.inventory.InventoryActionKind;
import combatant.client.util.player.inventory.InventorySearchScope;
import combatant.client.util.player.inventory.InventorySwap;
import combatant.client.util.player.inventory.InventorySwapRequest;
import combatant.client.util.player.inventory.InventorySwapVisibility;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;

import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

/**
 * Executes synchronous, client-thread anchor interactions through the inventory and block-use owners.
 * An inventory transaction completing is not evidence that the underlying interaction consumed an
 * action. No outcome represents server acknowledgement or a confirmed block-state transition.
 */
public final class AutoAnchorActionUtil {
    private AutoAnchorActionUtil() {
    }

    /** Local result of one requested interaction, independent of inventory transaction success. */
    public enum Outcome {
        /** The block-use boundary was not reached, including denied admission or unavailable inventory. */
        NOT_ATTEMPTED,
        /** Block use was invoked but did not return a consuming result; a packet may still have been sent. */
        NOT_CONSUMED,
        /** Block use returned a consuming result, without proving any server-side effect. */
        CONSUMED;

        /** Classifies a result from an already invoked block use; null is non-consuming. */
        static Outcome fromResult(InteractionResult result) {
            return result != null && result.consumesAction() ? CONSUMED : NOT_CONSUMED;
        }
    }

    /**
     * Attempts placement using an anchor item. The admission callback runs immediately before block use.
     * @param mc current client
     * @param owner inventory and interaction owner
     * @param hitResult proposed clicked block and face
     * @param scope inventory search scope, or null for FULL
     * @param visibility swap visibility, or null for SILENT
     * @param restore whether a selected inventory item should be restored after use
     * @param admit final caller-owned admission, including reservation of its interaction cadence
     * @return the local outcome, not the result of the inventory swap alone
     */
    public static Outcome placeAnchor(Minecraft mc, Object owner, BlockHitResult hitResult,
                                      InventorySearchScope scope, InventorySwapVisibility visibility,
                                      boolean restore, BooleanSupplier admit) {
        if (mc == null || !mc.isSameThread() || mc.player == null) return Outcome.NOT_ATTEMPTED;
        return useHeldOrSwap(mc, owner, AutoAnchorInteractionUtil.heldAnchorHand(mc.player),
                AutoAnchorInteractionUtil::isAnchor, hitResult, scope, visibility, restore, admit);
    }

    /**
     * Attempts charging using glowstone, with the same ownership, admission and result contract as placement.
     * @see #placeAnchor
     */
    public static Outcome chargeAnchor(Minecraft mc, Object owner, BlockHitResult hitResult,
                                       InventorySearchScope scope, InventorySwapVisibility visibility,
                                       boolean restore, BooleanSupplier admit) {
        if (mc == null || !mc.isSameThread() || mc.player == null) return Outcome.NOT_ATTEMPTED;
        return useHeldOrSwap(mc, owner, AutoAnchorInteractionUtil.heldGlowstoneHand(mc.player),
                AutoAnchorInteractionUtil::isGlowstone, hitResult, scope, visibility, restore, admit);
    }

    /**
     * Attempts interaction using a non-glowstone hand. The caller must validate the anchor phase and dimension.
     * @see #placeAnchor
     */
    public static Outcome detonateAnchor(Minecraft mc, Object owner, BlockHitResult hitResult,
                                         InventorySearchScope scope, InventorySwapVisibility visibility,
                                         boolean restore, BooleanSupplier admit) {
        if (mc == null || !mc.isSameThread() || mc.player == null) return Outcome.NOT_ATTEMPTED;
        return useHeldOrSwap(mc, owner, AutoAnchorInteractionUtil.heldDetonatorHand(mc.player),
                AutoAnchorInteractionUtil::isDetonator, hitResult, scope, visibility, restore, admit);
    }

    /**
     * Preserves the actual block-use result across the synchronous Runnable-based inventory API.
     * The selected hand and context are checked again after selection and temporary item-use release.
     * The callback must not be queued, and exceptions are propagated rather than converted into a result.
     */
    private static Outcome useHeldOrSwap(Minecraft mc, Object owner, InteractionHand held,
                                         Predicate<ItemStack> predicate, BlockHitResult hit,
                                         InventorySearchScope scope, InventorySwapVisibility visibility,
                                         boolean restore, BooleanSupplier admit) {
        if (!mc.isSameThread() || owner == null || hit == null || admit == null
                || mc.player == null || mc.level == null || mc.gameMode == null) return Outcome.NOT_ATTEMPTED;
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        var gameMode = mc.gameMode;
        BooleanSupplier current = () -> mc.isSameThread() && mc.player == player && mc.level == level
                && player.level() == level && mc.gameMode == gameMode;
        InteractionHand hand = held != null ? held : InteractionHand.MAIN_HAND;
        Outcome[] outcome = {Outcome.NOT_ATTEMPTED};
        Runnable action = () -> {
            if (!current.getAsBoolean() || !predicate.test(player.getItemInHand(hand))) return;
            RubberHandUseUtil.runBlockUse(mc, () -> {
                if (!current.getAsBoolean() || !predicate.test(player.getItemInHand(hand))
                        || !admit.getAsBoolean()) return false;
                InteractionResult result = BlockInteractionPipeline.INSTANCE.useOnBlock(
                        owner, player, hand, -1, 0, hit, false);
                outcome[0] = Outcome.fromResult(result);
                if (outcome[0] == Outcome.CONSUMED && current.getAsBoolean()) {
                    player.swing(hand, player.getItemInHand(hand).getInteractAnimation(), false);
                }
                return outcome[0] == Outcome.CONSUMED;
            });
        };
        if (held != null) {
            InventorySwap swap = InventorySwap.INSTANCE;
            // Bind the checked hand to the live selection before admitting the phase.
            swap.withOneShotHotbar(owner, swap.clientSelectedSlot(), InventoryActionKind.BLOCK_INTERACT,
                    false, false, action);
        } else {
            InventorySwap.INSTANCE.execute(InventorySwapRequest.builder(predicate, action)
                    .scope(scope != null ? scope : InventorySearchScope.FULL)
                    .visibility(visibility != null ? visibility : InventorySwapVisibility.SILENT)
                    .restore(restore)
                    .actionKind(InventoryActionKind.BLOCK_INTERACT)
                    .build(), owner);
        }
        return outcome[0];
    }

    /** Checks whether an anchor is held or discoverable within the supplied inventory search scope. */
    public static boolean hasAnchor(Minecraft mc, InventorySearchScope scope) {
        if (mc == null || mc.player == null) return false;
        return CombatBlockUseUtil.hasHeldOrInventoryItem(
                AutoAnchorInteractionUtil.heldAnchorHand(mc.player), AutoAnchorInteractionUtil::isAnchor, scope);
    }

    /** Checks whether glowstone is held or discoverable within the supplied inventory search scope. */
    public static boolean hasGlowstone(Minecraft mc, InventorySearchScope scope) {
        if (mc == null || mc.player == null) return false;
        return CombatBlockUseUtil.hasHeldOrInventoryItem(
                AutoAnchorInteractionUtil.heldGlowstoneHand(mc.player), AutoAnchorInteractionUtil::isGlowstone, scope);
    }
}
