/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.player.offhand;

import combatant.client.util.combat.TapRules;
import combatant.client.util.player.inventory.InventoryActionKind;
import combatant.client.util.player.inventory.InventoryMover;
import combatant.client.util.player.inventory.InventorySlotLocks;
import combatant.client.util.player.inventory.InventorySwap;
import combatant.client.util.player.inventory.PacketWindow;
import combatant.client.util.screen.ClientScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

/**
 * Opt-in "human" totem refill: after a pop (or with an empty offhand) open the inventory, wait a random delay, move a
 * totem into the offhand / a hotbar slot and close the inventory again.
 * <p>
 * Phases: IDLE -> (OPENING) -> WAIT_BEFORE -> SWAPPING -> (WAIT_BEFORE again while more is needed) -> WAIT_AFTER ->
 * (CLOSING) -> IDLE. It yields to any swap the offhand policy has in flight, so only one path owns the slot.
 * A session is bound to the screen instance it started with and to a token that invalidates deferred click
 * predicates on reset; aborting therefore cannot drop queued work owned by another Offhand component.
 * Completion means a local click was verified, not that the server accepted it.
 */
public final class OffhandRefillSession {
    private static final int SESSION_TIMEOUT_TICKS = 80;
    private static final int OPEN_WAIT_TICKS = 3;

    private enum Phase { IDLE, OPENING, WAIT_BEFORE, SWAPPING, WAIT_AFTER, CLOSING }

    private final Minecraft mc = Minecraft.getInstance();
    private final Object owner;
    private final OffhandSettings settings;
    private final BooleanSupplier enabled;
    private final OffhandSwapper swapper;
    private final OffhandThreats threats;
    private final OffhandItems items;
    private final BooleanSupplier otherBusy;

    private Phase phase = Phase.IDLE;
    private int wait;
    private int sessionTicks;
    private boolean weOpened;
    private Screen sessionScreen;
    private int sessionToken;
    /** A click or close of this session was handed to the backend and has not reported back yet. */
    private boolean actionPending;
    private boolean hadTotem;
    private boolean popped;

    public OffhandRefillSession(Object owner, OffhandSettings settings, BooleanSupplier enabled,
                                OffhandSwapper swapper, OffhandThreats threats, OffhandItems items,
                                BooleanSupplier otherBusy) {
        this.owner = owner;
        this.settings = settings;
        this.enabled = enabled;
        this.swapper = swapper;
        this.threats = threats;
        this.items = items;
        this.otherBusy = otherBusy;
    }

    public void tick() {
        LocalPlayer player = mc.player;
        if (!settings.inventoryRefill().get()) {
            if (phase != Phase.IDLE) abort();
            hadTotem = false;
            popped = false;
            return;
        }
        if (player == null || mc.level == null || mc.gameMode == null) {
            reset();
            hadTotem = false;
            return;
        }

        boolean hasTotem = player.getOffhandItem().is(Items.TOTEM_OF_UNDYING);
        if (hadTotem && !hasTotem) popped = true;
        hadTotem = hasTotem;

        if (phase == Phase.IDLE) {
            tickIdle(player, hasTotem);
            return;
        }

        if (!player.isAlive() || player.isDeadOrDying() || ++sessionTicks > SESSION_TIMEOUT_TICKS
                || (swapper.isPending() || otherBusy.getAsBoolean()) && !actionPending) {
            abort();
            return;
        }
        if (actionPending && phase == Phase.SWAPPING && !hasQueuedClick()) actionPending = false;

        switch (phase) {
            case OPENING -> {
                if (ClientScreen.current() == sessionScreen) enterWait(Phase.WAIT_BEFORE);
                else if (wait-- <= 0) abort();
            }
            case WAIT_BEFORE -> {
                if (ClientScreen.current() != sessionScreen) {
                    abort();
                } else if (wait > 0) {
                    wait--;
                } else if (PacketWindow.INSTANCE.stationaryForClick()) {
                    phase = Phase.SWAPPING;
                    swap(player);
                }
            }
            case SWAPPING -> {
                if (!actionPending) {
                    if (needsMore(player)) enterWait(Phase.WAIT_BEFORE);
                    else enterWait(Phase.WAIT_AFTER);
                }
            }
            case WAIT_AFTER -> {
                if (ClientScreen.current() != sessionScreen) {
                    finish();
                } else if (wait-- <= 0) {
                    close(player);
                }
            }
            case CLOSING -> {
                if (!actionPending) finish();
            }
            default -> { }
        }
    }

    /** Drops the session and the pop memory without touching the screen (module disabled / world left). */
    public void reset() {
        phase = Phase.IDLE;
        wait = 0;
        sessionTicks = 0;
        weOpened = false;
        sessionScreen = null;
        sessionToken++;
        actionPending = false;
    }

    public void resetAll() {
        reset();
        hadTotem = false;
        popped = false;
    }

    /** True while a refill session owns the inventory screen or has a queued action. */
    public boolean isActive() {
        return phase != Phase.IDLE || actionPending;
    }

    private void tickIdle(LocalPlayer player, boolean hasTotem) {
        if (!player.isAlive() || player.isDeadOrDying()) return;
        if (hasTotem) {
            popped = false;
            return;
        }
        // Offhand's own policy and consumer own the hands until their swaps, restores and uses finish.
        if (!canBegin()) return;
        if (threats.shouldHoldTotem(player) && items.findTotemSlot(player) >= 0) return;
        if (!(popped || player.getOffhandItem().isEmpty()) || findSource(player, -1) < 0) return;
        begin(player);
    }

    private boolean canBegin() {
        return canBeginSession(swapper.isPending(), otherBusy.getAsBoolean(),
                InventorySwap.INSTANCE.isInventoryLeased() && !InventorySwap.INSTANCE.isInventoryLeasedBy(owner),
                InventorySwap.INSTANCE.hasQueuedInventoryAction(owner, InventoryActionKind.INVENTORY_CLOSE));
    }

    static boolean canBeginSession(boolean swapping, boolean otherBusy, boolean leaseBlocked, boolean pendingClose) {
        return !swapping && !otherBusy && !leaseBlocked && !pendingClose;
    }

    private void begin(LocalPlayer player) {
        sessionTicks = 0;
        weOpened = false;
        sessionToken++;
        Screen current = ClientScreen.current();
        if (current instanceof InventoryScreen) {
            sessionScreen = current;
            enterWait(Phase.WAIT_BEFORE);
            return;
        }
        sessionScreen = null;
        if (!settings.refillOpenInventory().get() || current != null) return;
        InventoryScreen screen = new InventoryScreen(player);
        ClientScreen.show(screen);
        sessionScreen = screen;
        weOpened = true;
        phase = Phase.OPENING;
        wait = OPEN_WAIT_TICKS;
    }

    private void enterWait(Phase next) {
        phase = next;
        wait = TapRules.pickTicks(settings.refillMinDelay().get(), settings.refillMaxDelay().get(),
                ThreadLocalRandom.current().nextDouble());
    }

    private boolean needsMore(LocalPlayer player) {
        return offhandNeeded(player) || hotbarNeeded(player);
    }

    private boolean offhandNeeded(LocalPlayer player) {
        return !player.getOffhandItem().is(Items.TOTEM_OF_UNDYING)
                && !swapper.isPending()
                && !InventorySlotLocks.blocks(InventorySlotLocks.OFFHAND, owner)
                && findSource(player, hotbarIndex()) >= 0;
    }

    private boolean hotbarNeeded(LocalPlayer player) {
        int slot = hotbarIndex();
        return slot >= 0 && !player.getInventory().getItem(slot).is(Items.TOTEM_OF_UNDYING)
                && findSource(player, slot) >= 0;
    }

    private int hotbarIndex() {
        return settings.refillHotbarSlot().get() - 1;
    }

    private int findSource(LocalPlayer player, int excludedSlot) {
        return InventoryMover.pickTotemSlot(player, settings.refillSaveEnchanted().get(),
                settings.refillPreferHotbar().get(), excludedSlot);
    }

    /** Sends one move: offhand first, then the hotbar slot. */
    private void swap(LocalPlayer player) {
        boolean toOffhand = offhandNeeded(player);
        int hotbar = hotbarIndex();
        int source = toOffhand || hotbarNeeded(player) ? findSource(player, hotbar) : -1;
        if (source < 0) {
            enterWait(Phase.WAIT_AFTER);
            return;
        }
        int token = sessionToken;
        Screen screen = sessionScreen;
        Predicate<ItemStack> stillValid = stack -> token == sessionToken && enabled.getAsBoolean()
                && settings.inventoryRefill().get()
                && !(toOffhand && swapper.isPending())
                && screen != null && ClientScreen.current() == screen
                && InventoryMover.isTotem(stack)
                && mc.player != null && items.isItemUsable(mc.player, stack);
        Runnable done = () -> actionPending = false;
        actionPending = true;
        boolean accepted = toOffhand
                ? InventoryMover.toOffhand(owner, source, stillValid, done)
                : InventoryMover.toHotbarSlot(owner, source, hotbar, false, stillValid, done);
        if (!accepted) {
            actionPending = false;
            abort();
        }
    }

    private void close(LocalPlayer player) {
        if (!weOpened || !settings.refillCloseAfter().get()) {
            finish();
            return;
        }
        if (sessionScreen == null || ClientScreen.current() != sessionScreen) {
            finish();
            return;
        }
        phase = Phase.CLOSING;
        actionPending = true;
        if (!closeInventory(true)) {
            actionPending = false;
            finish();
        }
    }

    private void finish() {
        popped = false;
        reset();
    }

    /** Gives up the session; closes the screen if the refill opened it. */
    private void abort() {
        // A queued refill click is invalidated by the session token; canceling by shared owner
        // would also drop the policy swap, main-hand restore or queued use owned by this module.
        if (weOpened && sessionScreen != null && ClientScreen.current() == sessionScreen) closeInventory(false);
        popped = false;
        reset();
    }

    /** Closes the inventory screen through the serialized window queue. */
    private boolean closeInventory(boolean tracked) {
        Screen target = sessionScreen;
        return InventorySwap.INSTANCE.command(owner, InventoryActionKind.INVENTORY_CLOSE, () -> {
            try {
                LocalPlayer current = mc.player;
                if (current != null && target != null && ClientScreen.current() == target) current.closeContainer();
            } finally {
                if (tracked) actionPending = false;
            }
        });
    }

    private boolean hasQueuedClick() {
        return InventorySwap.INSTANCE.hasQueuedInventoryAction(owner, InventoryActionKind.INVENTORY_CLICK);
    }
}
