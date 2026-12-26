/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.combat;

import combatant.client.util.block.interaction.BlockInteractionPipeline;
import combatant.client.util.player.inventory.InventoryActionKind;
import combatant.client.util.player.inventory.InventorySearchScope;
import combatant.client.util.player.inventory.InventorySwap;
import combatant.client.util.player.inventory.InventorySwapRequest;
import combatant.client.util.player.inventory.InventorySwapVisibility;
import combatant.client.util.player.inventory.PacketWindow;
import combatant.client.util.screen.ClientScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;

import java.lang.ref.WeakReference;
import java.util.function.Predicate;

/** Shared inventory and block-use mechanics for explosive combat modules. */
public final class CombatBlockUseUtil {
    /**
     * Client-thread serialization of combat block interactions. The identity and tick check
     * makes a stale reference harmless after a player, level or tick change.
     */
    private static WeakReference<Object> lastInteractionPlayer = new WeakReference<>(null);
    private static WeakReference<Object> lastInteractionLevel = new WeakReference<>(null);
    private static int lastInteractionTick = Integer.MIN_VALUE;

    private CombatBlockUseUtil() {
    }

    /**
     * True when the open screen or player menu makes a block interaction a GrimAC multi-action:
     * a container screen, a foreign menu or a stack carried on the cursor.
     */
    public static boolean containerBusy(Minecraft mc) {
        if (mc == null || mc.player == null) return true;
        if (ClientScreen.current(mc) instanceof AbstractContainerScreen<?>) return true;
        LocalPlayer player = mc.player;
        if (player.containerMenu != null && player.inventoryMenu != null
                && player.containerMenu != player.inventoryMenu) return true;
        return player.containerMenu != null && !player.containerMenu.getCarried().isEmpty();
    }

    /**
     * Shared final admission for one combat block interaction in the current client tick.
     * Serializes AutoAnchor, AutoBed, AutoCrystal and AutoHitCrystal so two modules never send
     * block interactions in the same tick (GrimAC MultiPlace), no interaction follows an entity
     * action in the same window (GrimAC MultiActionsF / PacketOrderE), none is sent after the
     * movement packet (GrimAC Post), and none is sent while a container screen, foreign menu or
     * carried stack makes it a multi-action. Callers invoke this immediately before the block-use
     * call, after their own checks; a successful claim also advances the shared aim variation so
     * the next placement cannot repeat this one's rotation delta (GrimAC DuplicateRotPlace).
     * Client-thread only.
     *
     * @param mc current client, with the acting player and level
     * @return true once per player tick; the caller then owns this tick's block interaction
     */
    public static boolean admitBlockInteraction(Minecraft mc) {
        if (!canAdmitBlockInteraction(mc)) return false;
        if (!claimBlockInteractionSlot(mc.player, mc.level, mc.player.tickCount)) return false;
        CombatRotationModeUtil.noteBlockInteractionAdmitted();
        return true;
    }

    /**
     * Non-consuming preflight for {@link #admitBlockInteraction(Minecraft)}: true when a block
     * interaction would be admitted if claimed right now. Callers that lease a hotbar slot or
     * consume a cooldown before the block use can check this first.
     */
    public static boolean canAdmitBlockInteraction(Minecraft mc) {
        if (mc == null || mc.player == null || mc.level == null) return false;
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (player.level() != level) return false;
        if (containerBusy(mc)) return false;
        if (!PacketWindow.INSTANCE.actionAllowed(InventoryActionKind.BLOCK_INTERACT)
                || PacketWindow.INSTANCE.isPostMovement()) return false;
        return !(lastInteractionPlayer.get() == player && lastInteractionLevel.get() == level
                && lastInteractionTick == player.tickCount);
    }

    /** Pure tick-claim core of {@link #admitBlockInteraction(Minecraft)}; client-thread only. */
    static boolean claimBlockInteractionSlot(Object player, Object level, int tickCount) {
        if (player == null || level == null) return false;
        if (lastInteractionPlayer.get() == player && lastInteractionLevel.get() == level
                && lastInteractionTick == tickCount) {
            return false;
        }
        lastInteractionPlayer = new WeakReference<>(player);
        lastInteractionLevel = new WeakReference<>(level);
        lastInteractionTick = tickCount;
        return true;
    }

    /** Clears the per-tick claim between tests. */
    static void resetBlockInteractionSerializationForTest() {
        lastInteractionPlayer = new WeakReference<>(null);
        lastInteractionLevel = new WeakReference<>(null);
        lastInteractionTick = Integer.MIN_VALUE;
    }

    public static boolean useHeldOrSwap(Minecraft mc,
                                        InteractionHand heldHand,
                                        Predicate<ItemStack> predicate,
                                        BlockHitResult hitResult,
                                        InventorySearchScope scope,
                                        InventorySwapVisibility visibility,
                                        boolean restore) {
        if (!canUse(mc, hitResult) || predicate == null) return false;
        if (heldHand != null) {
            return useOnWithRubberHand(mc, heldHand, hitResult);
        }

        return InventorySwap.INSTANCE.execute(InventorySwapRequest.builder(
                        predicate,
                        () -> useOnWithRubberHand(mc, InteractionHand.MAIN_HAND, hitResult)
                )
                .scope(scope != null ? scope : InventorySearchScope.FULL)
                .visibility(visibility != null ? visibility : InventorySwapVisibility.SILENT)
                .restore(restore)
                .actionKind(InventoryActionKind.BLOCK_INTERACT)
                .build());
    }

    public static boolean hasHeldOrInventoryItem(InteractionHand heldHand,
                                                  Predicate<ItemStack> predicate,
                                                  InventorySearchScope scope) {
        if (heldHand != null) return true;
        if (predicate == null) return false;
        return InventorySwap.INSTANCE.find(predicate, scope).found();
    }

    public static boolean useOn(Minecraft mc, InteractionHand hand, BlockHitResult hitResult) {
        if (!canUse(mc, hitResult) || hand == null) return false;
        if (!admitBlockInteraction(mc)) return false;
        InteractionResult result = BlockInteractionPipeline.INSTANCE.useOnBlock(
                CombatBlockUseUtil.class, mc.player, hand, -1, 0, hitResult, false
        );
        boolean consumed = result != null && result.consumesAction();
        if (consumed) {
            mc.player.swing(hand, mc.player.getItemInHand(hand).getInteractAnimation(), false);
        }
        return consumed;
    }

    public static boolean useOnWithRubberHand(Minecraft mc, InteractionHand hand, BlockHitResult hitResult) {
        if (!canUse(mc, hitResult) || hand == null) return false;
        return RubberHandUseUtil.runBlockUse(mc, () -> useOn(mc, hand, hitResult));
    }

    private static boolean canUse(Minecraft mc, BlockHitResult hitResult) {
        return mc != null && mc.player != null && mc.gameMode != null && hitResult != null;
    }
}
