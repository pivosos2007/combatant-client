/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.combat.autobed;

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
 * Synchronous client-thread bed interactions. Inventory selection and local
 * block-use consumption are distinct outcomes; neither confirms a server-side bed transition.
 */
public final class AutoBedActionUtil {
    private AutoBedActionUtil() {
    }

    /** Local result at the block-use boundary. */
    public enum Outcome {
        /** No block use was invoked; inventory selection or item-use release may have occurred. */
        NOT_ATTEMPTED,
        /** Block use was invoked without a consuming result; a packet may still have been sent. */
        NOT_CONSUMED,
        /** Block use returned a consuming result, not a server acknowledgement. */
        CONSUMED;

        /** Classifies an invoked block use. A null result is non-consuming. */
        static Outcome fromResult(InteractionResult result) {
            return result != null && result.consumesAction() ? CONSUMED : NOT_CONSUMED;
        }
    }

    /**
     * Attempts placement using a held or selected bed item.
     * @param mc current client
     * @param owner inventory and interaction owner
     * @param hitResult proposed clicked block and face
     * @param scope inventory search scope, or null for FULL
     * @param visibility swap visibility, or null for SILENT
     * @param restore whether a swapped item should be restored by the inventory owner
     * @param admit final caller-owned admission of the selected hand, run after selection and temporary use release
     * @return the local outcome, independent of inventory transaction success
     */
    public static Outcome placeBed(Minecraft mc, Object owner, BlockHitResult hitResult,
                                   InventorySearchScope scope, InventorySwapVisibility visibility,
                                   boolean restore, Predicate<InteractionHand> admit) {
        if (mc == null || !mc.isSameThread() || mc.player == null) return Outcome.NOT_ATTEMPTED;
        return useHeldOrSwap(mc, owner, AutoBedInteractionUtil.heldBedHand(mc.player),
                AutoBedInteractionUtil::isBed, hitResult, scope, visibility, restore, admit);
    }

    /**
     * Attempts bed interaction using a non-bed hand with the placement method's ownership,
     * admission and result contract. The caller validates the bed and explosive dimension.
     * @see #placeBed
     */
    public static Outcome explodeBed(Minecraft mc, Object owner, BlockHitResult hitResult,
                                     InventorySearchScope scope, InventorySwapVisibility visibility,
                                     boolean restore, Predicate<InteractionHand> admit) {
        if (mc == null || !mc.isSameThread() || mc.player == null) return Outcome.NOT_ATTEMPTED;
        return useHeldOrSwap(mc, owner, AutoBedInteractionUtil.heldDetonatorHand(mc.player),
                AutoBedInteractionUtil::isDetonator, hitResult, scope, visibility, restore, admit);
    }

    /**
     * Captures the block-use outcome inside the synchronous inventory callback.
     * Selection, context and the hand predicate are checked again after temporary use release.
     * Exceptions propagate to the caller; inventory restoration remains owned by InventorySwap.
     */
    private static Outcome useHeldOrSwap(Minecraft mc, Object owner, InteractionHand held,
                                         Predicate<ItemStack> predicate, BlockHitResult hit,
                                         InventorySearchScope scope, InventorySwapVisibility visibility,
                                         boolean restore, Predicate<InteractionHand> admit) {
        if (!mc.isSameThread() || owner == null || hit == null || admit == null
                || mc.player == null || mc.level == null || mc.gameMode == null
                || mc.getConnection() == null) return Outcome.NOT_ATTEMPTED;
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        var gameMode = mc.gameMode;
        var connection = mc.getConnection();
        BooleanSupplier current = () -> mc.isSameThread() && mc.player == player && mc.level == level
                && player.level() == level && mc.gameMode == gameMode && mc.getConnection() == connection;
        InteractionHand hand = held != null ? held : InteractionHand.MAIN_HAND;
        InventorySwap inventory = InventorySwap.INSTANCE;
        Outcome[] outcome = {Outcome.NOT_ATTEMPTED};
        Runnable action = () -> {
            if (!current.getAsBoolean() || !predicate.test(player.getItemInHand(hand))) return;
            int selected = inventory.effectiveSelectedSlot();
            RubberHandUseUtil.runBlockUse(mc, () -> {
                if (!current.getAsBoolean() || !predicate.test(player.getItemInHand(hand))
                        || inventory.effectiveSelectedSlot() != selected
                        || inventory.clientSelectedSlot() != selected) return false;
                // A swap already selected its server slot; a directly held item may require vanilla sync.
                if (held == null ? inventory.serverSelectedSlot() != selected
                        : !inventory.itemUseAvailable() || !inventory.vanillaSlotSyncAllowed()) return false;
                if (!admit.test(hand)) return false;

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
            // Another inventory owner may make the apparent held stack different from the usable one.
            if (!inventory.itemUseAvailable()) return Outcome.NOT_ATTEMPTED;
            action.run();
        } else {
            inventory.execute(InventorySwapRequest.builder(predicate, action)
                    .scope(scope != null ? scope : InventorySearchScope.FULL)
                    .visibility(visibility != null ? visibility : InventorySwapVisibility.SILENT)
                    .restore(restore)
                    .actionKind(InventoryActionKind.BLOCK_INTERACT)
                    .build(), owner);
        }
        return outcome[0];
    }

    /**
     * Checks for a held bed or a matching inventory slot without reserving it.
     * @param mc current client
     * @param scope search scope; null selects FULL
     * @return whether a matching item is currently discoverable
     */
    public static boolean hasBed(Minecraft mc, InventorySearchScope scope) {
        if (mc == null || mc.player == null) return false;
        return CombatBlockUseUtil.hasHeldOrInventoryItem(
                AutoBedInteractionUtil.heldBedHand(mc.player), AutoBedInteractionUtil::isBed, scope);
    }
}
