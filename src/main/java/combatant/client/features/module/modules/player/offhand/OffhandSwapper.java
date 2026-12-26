/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.player.offhand;

import combatant.client.util.player.inventory.InventoryActionKind;
import combatant.client.util.player.inventory.InventoryMover;
import combatant.client.util.player.inventory.InventorySwap;
import combatant.client.util.player.inventory.PacketWindow;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

/**
 * Tracks the single in-flight "move inventory slot into the offhand" request.
 * <p>
 * Lifecycle: {@link #request} (waiting for the click) -> the click is sent ({@code issuedTick} set) -> the offhand is
 * seen holding the item for {@link #CONFIRM_TICKS} (done) or {@link #TIMEOUT_TICKS} pass (abandoned). Clicks go
 * through {@link InventoryMover}, so the backend serializes them and enforces the Grim stationary rules. Queued
 * predicates and callbacks are bound to the exact requesting player, level and tick domain; confirmation is a
 * client-side stack observation, never a server acknowledgement.
 */
public final class OffhandSwapper {
    public static final int CONFIRM_TICKS = 2;
    public static final int TIMEOUT_TICKS = 10;
    private static final int LEASE_TICKS = 24;

    private final Minecraft mc = Minecraft.getInstance();
    private final Object owner;
    private final BooleanSupplier enabled;
    private final OffhandItems items;
    private final InventoryLeaseKeeper lease;
    private final Runnable onTimeout;
    private final Predicate<LocalPlayer> dangerCheck;
    private final OffhandSwapState state = new OffhandSwapState(CONFIRM_TICKS, TIMEOUT_TICKS);

    private ItemStack expected = ItemStack.EMPTY;
    private int quietUntilTick = -1;

    public OffhandSwapper(Object owner, BooleanSupplier enabled, OffhandThreats threats, OffhandItems items,
                          InventoryLeaseKeeper lease, Runnable onTimeout) {
        this(owner, enabled, threats::shouldHoldTotem, items, lease, onTimeout);
    }

    public OffhandSwapper(Object owner, BooleanSupplier enabled, Predicate<LocalPlayer> dangerCheck,
                          OffhandItems items, InventoryLeaseKeeper lease, Runnable onTimeout) {
        this.owner = owner;
        this.enabled = enabled;
        this.dangerCheck = dangerCheck;
        this.items = items;
        this.lease = lease;
        this.onTimeout = onTimeout;
    }

    public boolean isPending() {
        return state.pending();
    }

    /** True while the request waits for its click (not sent yet). */
    public boolean isAwaitingClick() {
        return state.awaitingClick();
    }

    public boolean isQuiet(LocalPlayer player) {
        return player.tickCount <= quietUntilTick;
    }

    /**
     * Asks for the item in inventory slot {@code slot} (0-35) to be moved into the offhand. An urgent request (a
     * totem needed now) may pause movement until the server sees a stationary player; a passive one is only made
     * while that already holds, so it never freezes the player. {@code false}: nothing was requested, retry later.
     */
    public boolean request(int slot, boolean urgent) {
        LocalPlayer player = mc.player;
        if (state.pending() || slot < 0 || slot >= 36 || player == null || mc.level == null) return false;
        if (mc.isPaused() || !player.isAlive() || player.isDeadOrDying()) return false;
        if (!urgent && !PacketWindow.INSTANCE.stationaryForClick()) return false;
        ItemStack wanted = player.getInventory().getItem(slot);
        if (wanted.isEmpty() || !lease.acquire(LEASE_TICKS)) return false;

        int token = state.begin(player, mc.level, player.getUUID(), player.tickCount);
        expected = wanted.copy();
        boolean accepted = InventoryMover.toOffhand(owner, slot,
                stack -> stillWanted(token, stack, urgent),
                () -> onClickSent(token));
        if (!accepted) {
            reset();
            lease.releaseIfIdle();
        }
        return accepted;
    }

    /** A queued passive swap must never keep an emergency totem from being requested. */
    public void yieldToEmergency(LocalPlayer player) {
        if (!state.awaitingClick() || expected.is(Items.TOTEM_OF_UNDYING)) return;
        if (items.findTotemSlot(player) < 0 || !dangerCheck.test(player)) return;
        InventorySwap.INSTANCE.cancelQueuedInventoryActions(owner, InventoryActionKind.INVENTORY_CLICK);
        reset();
        lease.releaseIfIdle();
        onTimeout.run();
    }

    /**
     * Advances the request. Returns {@code true} while it still owns the offhand slot (the caller must not decide
     * anything else about the offhand this tick).
     */
    public boolean update(LocalPlayer player) {
        if (!state.pending()) return false;
        if (player == null) {
            reset();
            return false;
        }

        boolean contextMatches = state.matchesContext(player, mc.level, player.getUUID());
        boolean queued = InventorySwap.INSTANCE.hasQueuedInventoryAction(owner, InventoryActionKind.INVENTORY_CLICK);
        OffhandSwapState.Step step = state.update(contextMatches, player.tickCount, queued,
                matchesExpected(player.getOffhandItem(), expected));
        if (step == OffhandSwapState.Step.WAIT) return true;
        if (step == OffhandSwapState.Step.IDLE) return false;

        reset();
        if (step == OffhandSwapState.Step.CONFIRMED) {
            quietUntilTick = player.tickCount + CONFIRM_TICKS;
            lease.scheduleRelease(player, 1);
            return false;
        }
        // LOST/CANCELLED requests never issued a click: the requester still owns the turn
        // until notified, exactly like an issued click that times out.
        onTimeout.run();
        quietUntilTick = player.tickCount;
        lease.releaseIfIdle();
        return false;
    }

    public void reset() {
        state.reset();
        expected = ItemStack.EMPTY;
        quietUntilTick = -1;
    }

    private boolean stillWanted(int token, ItemStack source, boolean urgent) {
        LocalPlayer player = mc.player;
        if (player == null || !state.owns(token, player, mc.level, player.getUUID())) return false;
        return swapStillWanted(enabled.getAsBoolean(), ItemStack.isSameItemSameComponents(source, expected),
                items.isItemUsable(player, source), urgent, dangerCheck.test(player));
    }

    /** Revalidates a queued swap at execution: the source must still match, remain usable and keep its urgency. */
    static boolean swapStillWanted(boolean enabled, boolean sourceMatches, boolean usable,
                                   boolean urgent, boolean danger) {
        return enabled && sourceMatches && usable && urgent == danger;
    }

    private void onClickSent(int token) {
        LocalPlayer player = mc.player;
        if (player == null || !state.matchesContext(player, mc.level, player.getUUID())) return;
        state.markIssued(token, player.tickCount);
    }

    /** Same-components comparison with a non-empty expected stack; an absent item never matches. */
    static boolean matchesExpected(ItemStack current, ItemStack expected) {
        return current != null && expected != null && !expected.isEmpty()
                && ItemStack.isSameItemSameComponents(current, expected);
    }
}
